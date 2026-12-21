package org.commitmentblocker.usage

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.time.Duration
import java.time.LocalDateTime
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.enforcement.PackagePolicyController
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * AccessibilityService providing real no-ADB enforcement on standard Android installs:
 * 1. Immediately blocks tracked apps that reached their daily limit, are inside an active Lockdown Window,
 *    or during active Focus Mode — both on app launch AND mid-session when ForegroundMonitorService detects limit hit.
 * 2. Launches the 10-second Mindful Friction pause screen when enabled (with a 5-minute cooldown)
 * 3. Blocks configured websites across Chrome, Brave, Edge, Firefox, Samsung Internet, and Opera
 */
@AndroidEntryPoint
class CommitmentAccessibilityService : AccessibilityService() {

    @Inject lateinit var usageStatsTracker: UsageStatsTracker
    @Inject lateinit var policyController: PackagePolicyController
    @Inject lateinit var repository: CommitmentRepository
    @Inject lateinit var focusAndTodoDao: FocusAndTodoDao
    @Inject lateinit var preferences: AppPreferencesDataStore
    @Inject lateinit var enforcementCoordinator: EnforcementCoordinator
    @Inject lateinit var dailyResetEvaluator: DailyResetEvaluator

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frictionCooldownMs = ConcurrentHashMap<String, Long>()
    private val blockCooldownMs = ConcurrentHashMap<String, Long>()
    private var activeOverlayView: View? = null
    private var overlayTitleView: TextView? = null
    private var overlaySubtitleView: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        hydrateBlockedCache(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = event.packageName?.toString() ?: return
        val isWindowStateChanged = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isFullScreenEvent = event.isFullScreen

        // Track foreground package transitions BEFORE early-returning on Nerd or system packages
        // (e.g., Home launcher / Recents), so leaving a tracked app immediately clears it as foreground.
        var isEnteringApp = false
        if (isWindowStateChanged && isFullScreenEvent) {
            val previousPkg = currentForegroundPackage
            isEnteringApp = previousPkg != pkg
            currentForegroundPackage = pkg
        } else if (isWindowStateChanged && currentForegroundPackage == null) {
            isEnteringApp = true
            currentForegroundPackage = pkg
        }

        if (pkg == packageName || pkg in SAFE_SYSTEM_PACKAGES) return

        // Fast-path: if ForegroundMonitorService already flagged this app as blocked/limit-reached,
        // kick the user out immediately even on content/scroll events while still inside the app.
        val cachedBlock = blockedPackagesReason[pkg]
        if (cachedBlock != null) {
            val appName = resolveAppName(pkg)
            enforceBlock(
                key = "app:$pkg",
                title = cachedBlock.first,
                target = appName,
                subtitle = cachedBlock.second,
                expectedForegroundPackage = pkg
            )
            return
        }

        val isBrowser = pkg in BROWSER_URL_BAR_IDS.keys
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && !isBrowser) return

        // Capture browser URL synchronously on the Accessibility callback thread
        val detectedUrl = if (isBrowser) extractBrowserUrl(pkg) else null

        scope.launch {
            if (policyController.isPackageSuspended(pkg)) {
                usageStatsTracker.recordSuspendedLaunchAttempt(pkg)
                return@launch
            }

            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                usageStatsTracker.reconcileUsageAndEnforce()
            }

            val load = repository.loadVerifiedActiveCommitment()
            if (load !is CommitmentLoadResult.Valid) return@launch
            val commitment = load.commitment
            val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()

            // 1. Check Blocked Websites across browsers
            if (isBrowser && !detectedUrl.isNullOrBlank()) {
                val blockedDomains = focusAndTodoDao.getBlockedDomains(commitment.id)
                val matchedDomain = blockedDomains.firstOrNull { d ->
                    detectedUrl.contains(d.domain, ignoreCase = true)
                }
                if (matchedDomain != null) {
                    enforceBlock(
                        key = "web:${matchedDomain.domain}",
                        title = "Website blocked",
                        target = matchedDomain.domain,
                        subtitle = "${matchedDomain.domain} is blocked by your active Nerd commitment."
                    )
                    return@launch
                }
            }

            if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return@launch

            val activeRule = commitment.apps.firstOrNull {
                it.packageName == pkg && !it.isExpiredAt(trustedNow, commitment.expiresAtEpochMs)
            }
            if (activeRule == null) {
                clearBlockedPackage(pkg)
                return@launch
            }

            val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
            val todayUsage = repository.getAllDailyUsage(commitment.id)
                .firstOrNull { it.localDateIso == todayIso && it.packageName == pkg }

            val schedules = focusAndTodoDao.getShieldSchedules(commitment.id).map {
                ShieldTimeWindow(it.label, it.startHour, it.startMinute, it.endHour, it.endMinute)
            }
            val inLockdown = ScheduleEvaluator.isAnyWindowActive(schedules, trustedNow, commitment.timezoneId)

            val appName = resolveAppName(pkg)
            val focusLocked = preferences.isFocusLockActiveNow()

            // 2. Enforce Daily Limit, Lockdown Window, or Focus Mode Lock (works on normal Android phones without ADB)
            if (inLockdown || focusLocked || todayUsage?.isLimitReached == true) {
                usageStatsTracker.recordSuspendedLaunchAttempt(pkg)
                val (blockTitle, blockSubtitle) = when {
                    focusLocked -> "Focus mode active" to "$appName is locked while your Focus session is running."
                    inLockdown -> "Lockdown active" to "$appName is locked during your scheduled lockdown window."
                    else -> "Daily limit reached" to "You reached your ${todayUsage?.limitMinutes ?: 30}m daily limit for $appName."
                }
                blockedPackagesReason[pkg] = blockTitle to blockSubtitle
                enforceBlock(
                    key = "app:$pkg",
                    title = blockTitle,
                    target = appName,
                    subtitle = blockSubtitle,
                    expectedForegroundPackage = pkg
                )
                return@launch
            }

            // 3. Optional 10-second Mindful Friction pause ONLY when entering a tracked full-screen app
            // from another app/Home — never on in-app popups, exit transitions, or stale async events.
            if (isFullScreenEvent && isEnteringApp && preferences.isMindfulFrictionEnabledNow()) {
                mainHandler.post {
                    // Re-verify on the main thread that the tracked app is STILL the live foreground app
                    // (guards against the user having already switched to another app like Snapchat).
                    if (!isPackageCurrentlyInForeground(pkg, strictFullScreen = true)) return@post

                    val now = System.currentTimeMillis()
                    val lastShown = frictionCooldownMs[pkg] ?: 0L
                    if (now - lastShown < FRICTION_COOLDOWN_MS) return@post

                    frictionCooldownMs[pkg] = now
                    val intent = Intent().apply {
                        component = ComponentName(packageName, MINDFUL_FRICTION_ACTIVITY)
                        putExtra("extra_app_name", appName)
                        putExtra("extra_target_package", pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    try {
                        startActivity(intent)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun isPackageCurrentlyInForeground(pkg: String, strictFullScreen: Boolean = false): Boolean {
        val liveRootPkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
        return if (strictFullScreen) {
            currentForegroundPackage == pkg && (liveRootPkg == null || liveRootPkg == pkg)
        } else {
            if (liveRootPkg != null) liveRootPkg == pkg else currentForegroundPackage == pkg
        }
    }

    private fun enforceBlock(
        key: String,
        title: String,
        target: String,
        subtitle: String,
        expectedForegroundPackage: String? = null
    ) {
        mainHandler.post {
            if (expectedForegroundPackage != null && !isPackageCurrentlyInForeground(expectedForegroundPackage)) {
                return@post
            }
            val now = System.currentTimeMillis()
            val last = blockCooldownMs[key] ?: 0L
            if (activeOverlayView == null && now - last < 250L) return@post
            blockCooldownMs[key] = now

            if (expectedForegroundPackage != null) {
                BlockedAppNotificationListenerService.cancelActiveForPackage(expectedForegroundPackage)
            }

            // 1. Instant (~2ms) full-screen edge-to-edge X Lights-Out TYPE_ACCESSIBILITY_OVERLAY
            // covers the blocked app BEFORE it can finish rendering a single frame.
            val overlayShown = showInstantBlockOverlay(
                title = title,
                subtitle = subtitle,
                blockedPackage = expectedForegroundPackage
            )

            // 2. Immediately send the blocked app to Home underneath the curtain.
            try {
                performGlobalAction(GLOBAL_ACTION_HOME)
            } catch (_: Exception) {
            }

            // 3. Fallback to Activity only if the OEM blocked TYPE_ACCESSIBILITY_OVERLAY.
            if (!overlayShown) {
                try {
                    val intent = Intent().apply {
                        component = ComponentName(packageName, APP_BLOCK_OVERLAY_ACTIVITY)
                        putExtra("extra_title", title)
                        putExtra("extra_target", target)
                        putExtra("extra_subtitle", subtitle)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun formatTimeUntilMidnight(): String {
        val now = LocalDateTime.now()
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
        val dur = Duration.between(now, nextMidnight)
        val hours = dur.toHours().coerceAtLeast(0)
        val mins = (dur.toMinutes() % 60L).coerceAtLeast(0)
        return when {
            hours > 0L -> "Unlocks at 00:00 · ${hours}h ${mins}m left"
            else -> "Unlocks at 00:00 · ${mins}m left"
        }
    }

    private fun triggerSubtleBlockHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(24L, 150))
        } catch (_: Exception) {
        }
    }

    private fun showInstantBlockOverlay(
        title: String,
        subtitle: String,
        blockedPackage: String?
    ): Boolean {
        if (activeOverlayView != null) {
            overlayTitleView?.text = title
            overlaySubtitleView?.text = subtitle
            return true
        }
        return try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val density = resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).toInt()

            triggerSubtleBlockHaptic()

            val root = FrameLayout(this).apply {
                setBackgroundColor(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0xE2000000.toInt() else 0xFA000000.toInt())
                setPadding(dp(24), dp(24), dp(24), dp(24))
                clipChildren = false
                clipToPadding = false
                isClickable = true
                isFocusable = true
            }

            val cardBg = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE416181C.toInt(), 0xEE0D0F12.toInt())
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), 0xFF2F3336.toInt())
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = cardBg
                clipChildren = false
                clipToPadding = false
                setPadding(dp(24), dp(24), dp(24), dp(22))
            }

            // Subtle NERD SHIELD kicker
            val kickerTv = TextView(this).apply {
                text = "NERD SHIELD"
                setTextColor(0xFF71767B.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                letterSpacing = 0.14f
                gravity = Gravity.CENTER
            }
            card.addView(kickerTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) })

            // Blocked App's Real Icon inside a crisp X-dark medallion + corner X-Blue lock dot
            val appDrawable = blockedPackage?.let {
                try {
                    packageManager.getApplicationIcon(it)
                } catch (_: Exception) {
                    null
                }
            }
            val iconHolder = FrameLayout(this)
            val medallionBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(0xFF202327.toInt())
                setStroke(dp(1), 0xFF2F3336.toInt())
            }
            val medallion = FrameLayout(this).apply {
                background = medallionBg
                if (appDrawable != null) {
                    val iv = ImageView(this@CommitmentAccessibilityService).apply {
                        setImageDrawable(appDrawable)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    addView(iv, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
                } else {
                    val dot = View(this@CommitmentAccessibilityService).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(0xFF1D9BF0.toInt())
                        }
                    }
                    addView(dot, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
                }
            }
            iconHolder.addView(medallion, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))

            val lockDot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFFF4212E.toInt())
                    setStroke(dp(2), 0xFF16181C.toInt())
                }
            }
            iconHolder.addView(
                lockDot,
                FrameLayout.LayoutParams(dp(16), dp(16), Gravity.BOTTOM or Gravity.END)
            )
            card.addView(iconHolder, LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                bottomMargin = dp(16)
            })

            val titleTv = TextView(this).apply {
                text = title
                setTextColor(0xFFE7E9EA.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            overlayTitleView = titleTv
            card.addView(titleTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            val subTv = TextView(this).apply {
                text = subtitle
                setTextColor(0xFF71767B.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
            }
            overlaySubtitleView = subTv
            card.addView(subTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) })

            // Exact countdown to midnight reset pill
            val isFocusBlock = title.contains("Focus", ignoreCase = true)
            val countdownText = when {
                isFocusBlock -> "Unlocks when Focus ends"
                title.contains("Lockdown", ignoreCase = true) -> "Locked during scheduled window"
                else -> formatTimeUntilMidnight()
            }
            val pillBg = GradientDrawable().apply {
                setColor(0xFF202327.toInt())
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), 0xFF2F3336.toInt())
            }
            val countdownTv = TextView(this).apply {
                text = countdownText
                setTextColor(0xFF1D9BF0.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                gravity = Gravity.CENTER
                background = pillBg
                setPadding(dp(14), dp(6), dp(14), dp(6))
            }
            card.addView(countdownTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(22) })

            fun buildGlassPillDrawable(
                topColor: Int,
                bottomColor: Int,
                sheenTopColor: Int
            ): Drawable {
                val radius = dp(999).toFloat()
                val baseLayer = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(topColor, bottomColor)
                ).apply {
                    cornerRadius = radius
                }
                val sheenLayer = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(sheenTopColor, 0x00FFFFFF, 0x00FFFFFF)
                ).apply {
                    cornerRadius = radius
                }
                return LayerDrawable(arrayOf(baseLayer, sheenLayer))
            }

            fun attachLiquidStretchClick(
                target: View,
                restingBg: Drawable,
                pressedBg: Drawable,
                onClick: () -> Unit
            ) {
                var triggered = false
                target.background = restingBg
                target.isClickable = true
                target.isFocusable = true
                target.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            if (triggered) return@setOnTouchListener true
                            v.background = pressedBg
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            v.animate().cancel()
                            v.animate()
                                .scaleX(1.07f)
                                .scaleY(0.87f)
                                .setDuration(90L)
                                .setInterpolator(OvershootInterpolator(2.2f))
                                .start()
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (triggered) return@setOnTouchListener true
                            triggered = true
                            v.performClick()
                            v.postDelayed({
                                v.background = restingBg
                                v.animate().cancel()
                                v.animate()
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .setDuration(110L)
                                    .setInterpolator(OvershootInterpolator(1.8f))
                                    .withEndAction { onClick() }
                                    .start()
                            }, 95L)
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            if (!triggered) {
                                v.background = restingBg
                                v.animate().cancel()
                                v.animate()
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .setDuration(120L)
                                    .setInterpolator(OvershootInterpolator(1.6f))
                                    .start()
                            }
                            true
                        }
                        else -> false
                    }
                }
            }

            // Primary dark liquid glass "Return home" pill (matches Change Drive glassy pill)
            val primaryRestingBg = buildGlassPillDrawable(
                topColor = 0xD82B3038.toInt(),
                bottomColor = 0xC41D2026.toInt(),
                sheenTopColor = 0x24FFFFFF
            )
            val primaryPressedBg = buildGlassPillDrawable(
                topColor = 0xEE363C46.toInt(),
                bottomColor = 0xDC252930.toInt(),
                sheenTopColor = 0x36FFFFFF
            )
            val returnBtn = TextView(this).apply {
                text = "Return home"
                setTextColor(0xFFE7E9EA.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(13), dp(20), dp(13))
            }
            attachLiquidStretchClick(returnBtn, primaryRestingBg, primaryPressedBg) {
                try {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                } catch (_: Exception) {
                }
                dismissInstantBlockOverlay()
            }
            card.addView(returnBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            // Secondary translucent dark-glass "Start 25m Focus" pill with squash-and-stretch
            if (!isFocusBlock) {
                val secondaryRestingBg = buildGlassPillDrawable(
                    topColor = 0xD82B3038.toInt(),
                    bottomColor = 0xC41D2026.toInt(),
                    sheenTopColor = 0x24FFFFFF
                )
                val secondaryPressedBg = buildGlassPillDrawable(
                    topColor = 0xEE363C46.toInt(),
                    bottomColor = 0xDC252930.toInt(),
                    sheenTopColor = 0x36FFFFFF
                )
                val focusBtn = TextView(this).apply {
                    text = "Start 25m Focus"
                    setTextColor(0xFFE7E9EA.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(20), dp(12), dp(20), dp(12))
                }
                attachLiquidStretchClick(focusBtn, secondaryRestingBg, secondaryPressedBg) {
                    try {
                        val focusIntent = Intent().apply {
                            component = ComponentName(packageName, FOCUS_TIMER_SERVICE)
                            action = "org.commitmentblocker.focus.ACTION_START"
                            putExtra("extra_mode", "Timer")
                            putExtra("extra_minutes", 25)
                            putExtra("extra_title", "Deep Focus")
                            putExtra("extra_category", "")
                        }
                        ContextCompat.startForegroundService(this@CommitmentAccessibilityService, focusIntent)
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    } catch (_: Exception) {
                    }
                    dismissInstantBlockOverlay()
                }
                card.addView(focusBtn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) })
            }

            root.addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )

            var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    blurBehindRadius = 28
                }
            }

            wm.addView(root, params)
            activeOverlayView = root
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun dismissInstantBlockOverlay() {
        val view = activeOverlayView ?: return
        activeOverlayView = null
        overlayTitleView = null
        overlaySubtitleView = null
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            wm.removeViewImmediate(view)
        } catch (_: Exception) {
        }
    }

    private fun extractBrowserUrl(browserPkg: String): String? {
        val root: AccessibilityNodeInfo = rootInActiveWindow ?: return null
        val viewId = BROWSER_URL_BAR_IDS[browserPkg] ?: return null
        return try {
            val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
            nodes?.firstOrNull()?.text?.toString()?.trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveAppName(pkg: String): String = try {
        val appInfo = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(appInfo).toString()
    } catch (_: Exception) {
        pkg
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        dismissInstantBlockOverlay()
        if (activeInstance === this) {
            activeInstance = null
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var activeInstance: CommitmentAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        @Volatile
        private var cachedAppContext: Context? = null

        @Volatile
        private var cacheHydratedFromDisk: Boolean = false

        private val blockedPackagesReason = ConcurrentHashMap<String, Pair<String, String>>()

        private const val BLOCKED_CACHE_PREFS = "nerd_blocked_packages_cache"
        private const val KEY_BLOCKED_SET = "blocked_packages"

        fun hydrateBlockedCache(context: Context) {
            val appCtx = context.applicationContext
            cachedAppContext = appCtx
            if (cacheHydratedFromDisk) return
            cacheHydratedFromDisk = true
            try {
                val saved = appCtx
                    .getSharedPreferences(BLOCKED_CACHE_PREFS, Context.MODE_PRIVATE)
                    .getStringSet(KEY_BLOCKED_SET, emptySet())
                    .orEmpty()
                saved.forEach { pkg ->
                    blockedPackagesReason.putIfAbsent(pkg, "Blocked by Nerd" to "Daily limit reached")
                }
            } catch (_: Exception) {
            }
        }

        private fun persistBlockedCache() {
            val ctx = activeInstance?.applicationContext ?: cachedAppContext ?: return
            try {
                ctx.getSharedPreferences(BLOCKED_CACHE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet(KEY_BLOCKED_SET, blockedPackagesReason.keys.toSet())
                    .apply()
            } catch (_: Exception) {
            }
        }

        /**
         * Called by ForegroundMonitorService / UsageStatsTracker every 5 seconds when a tracked app
         * crosses its daily limit, enters a lockdown window, or Focus Mode locks it.
         * Immediately closes the app if it is currently open in the foreground.
         */
        fun kickOutIfInForeground(targetPackage: String, title: String, subtitle: String) {
            blockedPackagesReason[targetPackage] = title to subtitle
            persistBlockedCache()
            BlockedAppNotificationListenerService.cancelActiveForPackage(targetPackage)
            val service = activeInstance ?: return
            val liveForeground = try {
                service.rootInActiveWindow?.packageName?.toString()
            } catch (_: Exception) {
                null
            } ?: currentForegroundPackage

            if (liveForeground == targetPackage) {
                val appName = service.resolveAppName(targetPackage)
                service.enforceBlock(
                    key = "app:$targetPackage",
                    title = title,
                    target = appName,
                    subtitle = subtitle,
                    expectedForegroundPackage = targetPackage
                )
            }
        }

        fun isPackageCurrentlyBlocked(packageName: String, context: Context? = null): Boolean {
            if (!cacheHydratedFromDisk && context != null) {
                hydrateBlockedCache(context)
            }
            return blockedPackagesReason.containsKey(packageName)
        }

        fun clearBlockedPackage(packageName: String) {
            if (blockedPackagesReason.remove(packageName) != null) {
                persistBlockedCache()
            }
        }

        fun clearAllBlockedPackages() {
            if (blockedPackagesReason.isNotEmpty()) {
                blockedPackagesReason.clear()
                persistBlockedCache()
            }
        }

        private const val MINDFUL_FRICTION_ACTIVITY = "org.commitmentblocker.focus.MindfulFrictionActivity"
        private const val APP_BLOCK_OVERLAY_ACTIVITY = "org.commitmentblocker.focus.AppBlockOverlayActivity"
        private const val FOCUS_TIMER_SERVICE = "org.commitmentblocker.focus.FocusTimerService"
        private const val FRICTION_COOLDOWN_MS = 5 * 60_000L

        private val SAFE_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher",
            "com.android.launcher3",
            "com.sec.android.app.launcher",
            "com.google.android.apps.nexuslauncher"
        )

        private val BROWSER_URL_BAR_IDS = mapOf(
            "com.android.chrome" to "com.android.chrome:id/url_bar",
            "com.brave.browser" to "com.brave.browser:id/url_bar",
            "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
            "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "com.opera.browser" to "com.opera.browser:id/url_field"
        )
    }
}
