package org.commitmentblocker.usage

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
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

            val isTracked = commitment.apps.any { it.packageName == pkg }
            if (!isTracked) return@launch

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

            // 1. Instant (~2ms) full-screen Smoked Architectural Glass TYPE_ACCESSIBILITY_OVERLAY
            // covers the blocked app BEFORE it can finish rendering a single frame.
            val overlayShown = showInstantBlockOverlay(title, subtitle)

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

    private fun showInstantBlockOverlay(title: String, subtitle: String): Boolean {
        if (activeOverlayView != null) {
            overlayTitleView?.text = title
            overlaySubtitleView?.text = subtitle
            return true
        }
        return try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val density = resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).toInt()

            val root = FrameLayout(this).apply {
                setBackgroundColor(0xF5111214.toInt())
                setPadding(dp(28), dp(28), dp(28), dp(28))
                isClickable = true
                isFocusable = true
            }

            val cardBg = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF24262B.toInt(), 0xFF16171A.toInt())
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), 0x30FFFFFF)
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = cardBg
                setPadding(dp(26), dp(28), dp(26), dp(24))
            }

            val badgeBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x28F2541B)
                setStroke(dp(1), 0x55F2541B)
            }
            val dotView = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFFF2541B.toInt())
                }
            }
            val badge = FrameLayout(this).apply {
                background = badgeBg
                addView(
                    dotView,
                    FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER)
                )
            }
            card.addView(badge, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                bottomMargin = dp(18)
            })

            val titleTv = TextView(this).apply {
                text = title
                setTextColor(0xFFF5F5F5.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            overlayTitleView = titleTv
            card.addView(titleTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })

            val subTv = TextView(this).apply {
                text = subtitle
                setTextColor(0xFF9A9DA4.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
            }
            overlaySubtitleView = subTv
            card.addView(subTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(24) })

            val btnBg = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFFFA652C.toInt(), 0xFFDE4611.toInt())
            ).apply {
                cornerRadius = dp(999).toFloat()
            }
            val returnBtn = TextView(this).apply {
                text = "Return home"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = btnBg
                setPadding(dp(20), dp(13), dp(20), dp(13))
                setOnClickListener {
                    try {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    } catch (_: Exception) {
                    }
                    dismissInstantBlockOverlay()
                }
            }
            card.addView(returnBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            root.addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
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

        private val blockedPackagesReason = ConcurrentHashMap<String, Pair<String, String>>()

        /**
         * Called by ForegroundMonitorService / UsageStatsTracker every 5 seconds when a tracked app
         * crosses its daily limit, enters a lockdown window, or Focus Mode locks it.
         * Immediately closes the app if it is currently open in the foreground.
         */
        fun kickOutIfInForeground(targetPackage: String, title: String, subtitle: String) {
            blockedPackagesReason[targetPackage] = title to subtitle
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

        fun isPackageCurrentlyBlocked(packageName: String): Boolean =
            blockedPackagesReason.containsKey(packageName)

        fun clearBlockedPackage(packageName: String) {
            blockedPackagesReason.remove(packageName)
        }

        fun clearAllBlockedPackages() {
            blockedPackagesReason.clear()
        }

        private const val MINDFUL_FRICTION_ACTIVITY = "org.commitmentblocker.focus.MindfulFrictionActivity"
        private const val APP_BLOCK_OVERLAY_ACTIVITY = "org.commitmentblocker.focus.AppBlockOverlayActivity"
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
