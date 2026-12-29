package org.commitmentblocker.usage

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import androidx.core.content.ContextCompat
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.commitmentblocker.commitment.AppFamilyPolicy
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.SettingsGuardPolicy
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.enforcement.BedtimeLockController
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
    @Inject lateinit var bedtimeLockController: BedtimeLockController

    @Volatile
    private var cachedCommitmentZoneId: String? = null
    @Volatile
    private var cachedTrustedOffsetMs: Long = 0L
    @Volatile
    private var hasCachedTrustedOffset: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frictionCooldownMs = ConcurrentHashMap<String, Long>()
    private val blockCooldownMs = ConcurrentHashMap<String, Long>()
    private var activeCurtainView: View? = null
    private val dismissCurtainRunnable = Runnable { removeCurtainNow() }
    private var packageInstallReceiverRegistered = false
    @Volatile private var lastScannedBrowserUrl: String = ""
    @Volatile private var lastScannedBrowserUrlMs: Long = 0L
    @Volatile private var lastInstallScanMs: Long = 0L

    private val packageInstallReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_PACKAGE_ADDED ||
                intent?.action == Intent.ACTION_PACKAGE_REPLACED
            ) {
                scope.launch {
                    try {
                        usageStatsTracker.reconcileUsageAndEnforce()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        hydrateBlockedCache(applicationContext)
        if (!packageInstallReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            try {
                ContextCompat.registerReceiver(
                    this,
                    packageInstallReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                packageInstallReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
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
        var exitedTrackedPackage = false
        if (isWindowStateChanged && isFullScreenEvent) {
            val previousPkg = currentForegroundPackage
            isEnteringApp = previousPkg != pkg
            exitedTrackedPackage = previousPkg != null && previousPkg != pkg &&
                previousPkg != packageName && previousPkg !in SAFE_SYSTEM_PACKAGES
            currentForegroundPackage = pkg
        } else if (isWindowStateChanged && currentForegroundPackage == null) {
            isEnteringApp = true
            currentForegroundPackage = pkg
        }

        // Bedtime Lock: a second, independent trigger besides the monitor service's screen-on receiver.
        // Only check against the active fullscreen foreground app so non-fullscreen SystemUI overlays
        // (volume slider, heads-up notification) over an exempt alarm or dialer don't trigger lockNow().
        if (isWindowStateChanged && (isFullScreenEvent || pkg != "com.android.systemui")) {
            val effectivePkg = if (isFullScreenEvent) pkg else (currentForegroundPackage ?: pkg)
            scope.launch {
                try {
                    bedtimeLockController.enforceIfNeeded(effectivePkg)
                } catch (_: Exception) {
                }
            }
        }

        // Scan all visible interactive windows (split-screen, PiP, pop-up view) so multi-window
        // modes can NEVER bypass app blocking, Settings Guard, or Install Lock.
        val visibleWindows = visibleInteractivePackages()
        val effectivePackages = if (visibleWindows.isNotEmpty()) visibleWindows + pkg else setOf(pkg)

        // Uninstall / force-stop protection: Settings and package-installer screens are checked
        // BEFORE the safe-package early return below, because Settings is otherwise exempt.
        if (effectivePackages.any { it in SettingsGuardPolicy.GUARDED_PACKAGES }) {
            guardSettingsScreen(immediate = isWindowStateChanged)
        }

        // Optional immutable "Block new app installs" guard: blocks app stores & APK install prompts
        val installPkg = effectivePackages.firstOrNull {
            it in AppFamilyPolicy.APP_STORE_PACKAGES || it in AppFamilyPolicy.PACKAGE_INSTALLER_PACKAGES
        }
        if (installPkg != null) {
            guardAppInstalls(pkg = installPkg, immediate = isWindowStateChanged)
        }

        // Fast-path: check BOTH the event package and any visible split-screen/PiP window against
        // the live blocked cache (dated to today so stale pre-midnight caches never fire).
        val blockedHitPkg = effectivePackages.firstOrNull { blockedPackagesReason.containsKey(it) }
        if (blockedHitPkg != null) {
            val cachedBlock = blockedPackagesReason[blockedHitPkg]
            if (cachedBlock != null) {
                if (isWindowStateChanged) {
                    scope.launch { usageStatsTracker.recordSuspendedLaunchAttempt(blockedHitPkg) }
                }
                val appName = resolveAppName(blockedHitPkg)
                enforceBlock(
                    key = "app:$blockedHitPkg",
                    title = cachedBlock.first,
                    target = appName,
                    subtitle = cachedBlock.second,
                    expectedForegroundPackage = blockedHitPkg
                )
                return
            }
        }

        if (pkg == packageName || pkg in SAFE_SYSTEM_PACKAGES) {
            // Flush usage immediately when exiting a tracked app to Home/Settings/Nerd/SystemUI
            // so up to 5s of extra phantom time isn't credited to the exited app.
            if (exitedTrackedPackage) {
                scope.launch { usageStatsTracker.reconcileUsageAndEnforce() }
            }
            return
        }

        val isBrowser = pkg in BROWSER_URL_BAR_IDS.keys
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && !isBrowser) return

        // Capture browser URL synchronously on the Accessibility callback thread and skip redundant
        // DB/HMAC coroutines when the URL bar is blank or unchanged within the last 2 seconds.
        val detectedUrl = if (isBrowser) extractBrowserUrl(pkg) else null
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && isBrowser) {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (detectedUrl.isNullOrBlank() ||
                (detectedUrl == lastScannedBrowserUrl && nowElapsed - lastScannedBrowserUrlMs < 2_000L)
            ) {
                return
            }
            lastScannedBrowserUrl = detectedUrl
            lastScannedBrowserUrlMs = nowElapsed
        }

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
            cachedCommitmentZoneId = commitment.timezoneId
            cachedTrustedOffsetMs = trustedNow - SystemClock.elapsedRealtime()
            hasCachedTrustedOffset = true

            // 1. Check Blocked Websites (both manually added domains AND auto-blocked companion domains
            //    of currently locked apps, e.g. instagram.com when Instagram hits its daily limit)
            if (isBrowser && !detectedUrl.isNullOrBlank()) {
                val manualDomains = focusAndTodoDao.getBlockedDomains(commitment.id).map { it.domain }
                val matchedManual = manualDomains.firstOrNull { d ->
                    matchesBlockedDomain(detectedUrl, d)
                }
                if (matchedManual != null) {
                    enforceBlock(
                        key = "web:$matchedManual",
                        title = "Website blocked",
                        target = matchedManual,
                        subtitle = "$matchedManual is blocked by your active Nerd commitment.",
                        expectedForegroundPackage = pkg
                    )
                    return@launch
                }

                val matchedCompanion = autoBlockedDomains.firstOrNull { d ->
                    matchesBlockedDomain(detectedUrl, d)
                }
                if (matchedCompanion != null) {
                    enforceBlock(
                        key = "web:$matchedCompanion",
                        title = "Website blocked",
                        target = matchedCompanion,
                        subtitle = "$matchedCompanion is locked while its app is blocked by Nerd.",
                        expectedForegroundPackage = pkg
                    )
                    return@launch
                }
            }

            if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return@launch

            val activeRules = commitment.apps.filterNot {
                it.isExpiredAt(trustedNow, commitment.expiresAtEpochMs)
            }
            val trackedLabels = activeRules.associate { it.packageName to resolveAppName(it.packageName) }
            val appName = resolveAppName(pkg)
            val activeRule = AppFamilyPolicy.findMatchingRule(
                packageName = pkg,
                appLabel = appName,
                activeRules = activeRules,
                trackedLabels = trackedLabels
            )
            if (activeRule == null) {
                clearBlockedPackage(pkg)
                return@launch
            }

            val isSiblingClient = activeRule.packageName != pkg
            val parentAppName = trackedLabels[activeRule.packageName] ?: appName

            val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
            val todayUsage = repository.getAllDailyUsage(commitment.id)
                .firstOrNull { it.localDateIso == todayIso && it.packageName == activeRule.packageName }

            val schedules = focusAndTodoDao.getShieldSchedules(commitment.id).map {
                ShieldTimeWindow(it.label, it.startHour, it.startMinute, it.endHour, it.endMinute)
            }
            val inLockdown = ScheduleEvaluator.isAnyWindowActive(schedules, trustedNow, commitment.timezoneId)

            val focusLocked = preferences.isFocusLockActiveNow()

            // 2. Enforce Daily Limit, Lockdown Window, or Focus Mode Lock (covers both primary & Lite/sibling clients)
            if (inLockdown || focusLocked || todayUsage?.isLimitReached == true) {
                usageStatsTracker.recordSuspendedLaunchAttempt(pkg)
                if (focusLocked) {
                    preferences.incrementActiveFocusDistractions()
                }
                val (blockTitle, blockSubtitle) = when {
                    focusLocked -> "Focus mode active" to "$appName is locked while your Focus session is running."
                    inLockdown -> "Lockdown active" to "$appName is locked during your scheduled lockdown window."
                    isSiblingClient -> "Daily limit reached" to "$appName shares your ${todayUsage?.limitMinutes ?: activeRule.dailyLimitMinutes}m daily limit with $parentAppName."
                    else -> "Daily limit reached" to "You reached your ${todayUsage?.limitMinutes ?: activeRule.dailyLimitMinutes}m daily limit for $appName."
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

                    val now = SystemClock.elapsedRealtime()
                    val lastShown = frictionCooldownMs[pkg] ?: 0L
                    if (lastShown > 0L && now - lastShown < FRICTION_COOLDOWN_MS) return@post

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

    // ---- Settings guard (uninstall / force stop / device-admin / accessibility protection) ----

    @Volatile private var lastSettingsScanMs = 0L
    @Volatile private var settingsScanPending = false
    @Volatile private var strictCache: Pair<Long, Boolean>? = null
    @Volatile private var cachedLocaleTag: String = ""
    private val localizedTermsCache = ConcurrentHashMap<String, Triple<List<String>, List<String>, List<String>>>()

    private fun guardSettingsScreen(immediate: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!immediate && now - lastSettingsScanMs < SETTINGS_SCAN_THROTTLE_MS) {
            // Settings fills its screen in several steps; make sure one scan happens after the last event.
            if (!settingsScanPending) {
                settingsScanPending = true
                mainHandler.postDelayed({
                    settingsScanPending = false
                    guardSettingsScreen(immediate = true)
                }, SETTINGS_SCAN_THROTTLE_MS)
            }
            return
        }
        lastSettingsScanMs = now

        val guardedRoot = findInteractiveRootForPackages(SettingsGuardPolicy.GUARDED_PACKAGES) ?: return
        val rootPackage = guardedRoot.packageName?.toString() ?: return

        val texts = ArrayList<String>(64)
        collectScreenTexts(guardedRoot, texts, intArrayOf(SETTINGS_SCAN_MAX_NODES))

        scope.launch {
            if (!isCommitmentProtectionActive()) return@launch
            val ownLabel = resolveAppName(packageName)
            val serviceLabel = resolveAccessibilityServiceLabel()
            val labels = listOfNotNull(ownLabel, serviceLabel).distinct()
            val (dangerTerms, activationTerms, uninstallTerms) = localizedTermsFor(rootPackage, labels)
            if (SettingsGuardPolicy.shouldBlock(rootPackage, texts, labels, dangerTerms, activationTerms, uninstallTerms)) {
                enforceBlock(
                    key = "settings-guard",
                    title = "Protected by your commitment",
                    target = ownLabel,
                    subtitle = "Force stop, uninstall and admin changes are locked until your commitment ends.",
                    expectedForegroundPackage = rootPackage
                )
            }
        }
    }

    private fun guardAppInstalls(pkg: String, immediate: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!immediate && now - lastInstallScanMs < SETTINGS_SCAN_THROTTLE_MS) return
        lastInstallScanMs = now

        val texts = if (pkg in AppFamilyPolicy.PACKAGE_INSTALLER_PACKAGES) {
            val root = findInteractiveRootForPackages(AppFamilyPolicy.PACKAGE_INSTALLER_PACKAGES) ?: return
            ArrayList<String>(48).also { collectScreenTexts(root, it, intArrayOf(SETTINGS_SCAN_MAX_NODES)) }
        } else {
            emptyList()
        }

        scope.launch {
            val load = repository.loadVerifiedActiveCommitment()
            if (load !is CommitmentLoadResult.Valid) return@launch
            val commitment = load.commitment
            val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
            if (trustedNow >= commitment.expiresAtEpochMs) return@launch
            if (!preferences.isInstallLockEnabled(commitment.id)) return@launch

            val ownLabels = listOfNotNull(resolveAppName(packageName), resolveAccessibilityServiceLabel()).distinct()
            val (extraInstall, extraUninstall) = localizedInstallerTermsFor(pkg)
            if (AppFamilyPolicy.isBlockedInstallPrompt(pkg, texts, ownLabels, extraInstall, extraUninstall)) {
                val targetName = resolveAppName(pkg)
                enforceBlock(
                    key = "install-guard:$pkg",
                    title = "App installs locked",
                    target = targetName,
                    subtitle = "Installing new apps is locked until your commitment ends.",
                    expectedForegroundPackage = pkg
                )
            }
        }
    }

    /** Returns every application package currently visible on screen (including split-screen & PiP). */
    fun visibleInteractivePackages(): Set<String> {
        val out = LinkedHashSet<String>()
        try {
            windows?.forEach { win ->
                val p = win.root?.packageName?.toString()
                if (!p.isNullOrBlank()) out.add(p)
            }
        } catch (_: Exception) {
        }
        try {
            rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        } catch (_: Exception) {
        }
        return out
    }

    private fun findInteractiveRootForPackages(targets: Set<String>): AccessibilityNodeInfo? {
        try {
            val focused = rootInActiveWindow
            if (focused?.packageName?.toString() in targets) return focused
        } catch (_: Exception) {
        }
        return try {
            windows?.firstNotNullOfOrNull { win ->
                val r = win.root
                if (r?.packageName?.toString() in targets) r else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun localizedInstallerTermsFor(installerPkg: String): Pair<List<String>, List<String>> {
        if (installerPkg !in AppFamilyPolicy.PACKAGE_INSTALLER_PACKAGES) return emptyList<String>() to emptyList()
        return try {
            val res = packageManager.getResourcesForApplication(installerPkg)
            val installNames = listOf("install", "install_confirm_question", "install_confirm_question_update")
            val uninstallNames = listOf("uninstall", "uninstall_application_text", "uninstall_text")
            val installTerms = installNames.mapNotNull { name ->
                val id = res.getIdentifier(name, "string", installerPkg)
                if (id != 0) runCatching { res.getString(id) }.getOrNull() else null
            }
            val uninstallTerms = uninstallNames.mapNotNull { name ->
                val id = res.getIdentifier(name, "string", installerPkg)
                if (id != 0) runCatching { res.getString(id) }.getOrNull() else null
            }
            installTerms to uninstallTerms
        } catch (_: Exception) {
            emptyList<String>() to emptyList()
        }
    }

    private fun resolveAccessibilityServiceLabel(): String? = try {
        serviceInfo?.resolveInfo?.loadLabel(packageManager)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    private fun collectScreenTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, budget: IntArray) {
        if (node == null || budget[0] <= 0) return
        budget[0]--
        node.text?.toString()?.let { out.add(it) }
        node.contentDescription?.toString()?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            if (budget[0] <= 0) return
            collectScreenTexts(node.getChild(i), out, budget)
        }
    }

    /** True while a verified commitment is running (or storage looks tampered with: fail closed). */
    private suspend fun isCommitmentProtectionActive(): Boolean {
        val nowElapsed = SystemClock.elapsedRealtime()
        strictCache?.let { (at, value) -> if (nowElapsed - at in 0 until STRICT_CACHE_MS) return value }
        val active = try {
            when (val load = repository.loadVerifiedActiveCommitment()) {
                is CommitmentLoadResult.Valid -> {
                    val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
                    trustedNow < load.commitment.expiresAtEpochMs
                }
                is CommitmentLoadResult.CorruptedOrMissing -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
        strictCache = nowElapsed to active
        return active
    }

    /** The Settings app's own (localized) danger, activation & uninstall wording, refreshed on locale change. */
    private fun localizedTermsFor(settingsPackage: String, labels: List<String>): Triple<List<String>, List<String>, List<String>> {
        val localeTag = try {
            resources.configuration.locales.toLanguageTags()
        } catch (_: Exception) {
            ""
        }
        if (localeTag != cachedLocaleTag) {
            cachedLocaleTag = localeTag
            localizedTermsCache.clear()
        }
        return localizedTermsCache.getOrPut(settingsPackage) {
            try {
                val res = packageManager.getResourcesForApplication(settingsPackage)
                val danger = mutableListOf<String>()
                SETTINGS_STRING_NAMES.forEach { name ->
                    val id = res.getIdentifier(name, "string", settingsPackage)
                    if (id != 0) {
                        try {
                            val raw = res.getString(id)
                            if (raw.contains("%")) {
                                labels.forEach { lbl ->
                                    runCatching { danger += res.getString(id, lbl) }
                                }
                            } else {
                                danger += raw
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                val activation = SETTINGS_ACTIVATION_STRING_NAMES.mapNotNull { name ->
                    val id = res.getIdentifier(name, "string", settingsPackage)
                    if (id != 0) runCatching { res.getString(id) }.getOrNull() else null
                }
                val uninstall = listOf("uninstall_text", "uninstall_application_text", "uninstall").mapNotNull { name ->
                    val id = res.getIdentifier(name, "string", settingsPackage)
                    if (id != 0) runCatching { res.getString(id) }.getOrNull() else null
                }
                Triple(danger, activation, uninstall)
            } catch (_: Exception) {
                Triple(emptyList(), emptyList(), emptyList())
            }
        }
    }

    private fun isPackageCurrentlyInForeground(pkg: String, strictFullScreen: Boolean = false): Boolean {
        val visible = visibleInteractivePackages()
        if (!strictFullScreen && pkg in visible) return true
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
            val now = SystemClock.elapsedRealtime()
            val last = blockCooldownMs[key] ?: 0L
            if (last > 0L && now - last < 350L) return@post
            blockCooldownMs[key] = now

            val blockKind = when {
                key.startsWith("web:") || title.contains("Website", ignoreCase = true) -> "website"
                key.startsWith("install-guard:") || title.contains("installs", ignoreCase = true) -> "settings"
                key == "settings-guard" || title.contains("Protected", ignoreCase = true) -> "settings"
                title.contains("Focus", ignoreCase = true) -> "focus"
                title.contains("Lockdown", ignoreCase = true) -> "lockdown"
                title.contains("check", ignoreCase = true) -> "verify"
                else -> "limit"
            }

            // Only suppress notifications for actually locked apps (never wipe Chrome/Settings/Play Store notifications)
            if (expectedForegroundPackage != null && blockKind in setOf("limit", "focus", "lockdown")) {
                BlockedAppNotificationListenerService.cancelActiveForPackage(expectedForegroundPackage)
            }

            // On website blocks, navigate back once so reopening the browser doesn't trap the user in a loop
            if (blockKind == "website") {
                try {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                } catch (_: Exception) {
                }
            }

            triggerSubtleBlockHaptic()
            val (heroValue, caption) = when (blockKind) {
                "limit" -> formatMidnightHeroAndCaption()
                "focus" -> "FOCUS" to "Unlocks when Focus ends"
                "website" -> "BLOCKED" to "Locked for this commitment"
                "lockdown" -> "LOCKED" to "Locked during scheduled window"
                "settings" -> "LOCKED" to "Protected until commitment ends"
                "verify" -> "VERIFY" to "Open Nerd to verify your commitment"
                else -> "LOCKED" to "Locked by Nerd"
            }

            // 1. Instant (~2ms) pure OLED black curtain hides the blocked app before a single frame leaks,
            // and auto-dismisses the instant AppBlockOverlayActivity resumes (or after a 700ms safety timeout).
            showInstantBlackCurtain()

            // 2. Launch Nerd's unified real Compose Liquid Glass block screen (exact same template as
            // MindfulFrictionActivity) with zero transition animation.
            val launched = try {
                val intent = Intent().apply {
                    component = ComponentName(packageName, APP_BLOCK_OVERLAY_ACTIVITY)
                    putExtra("extra_title", title)
                    putExtra("extra_target", target)
                    putExtra("extra_subtitle", subtitle)
                    putExtra("extra_block_kind", blockKind)
                    putExtra("extra_hero_value", heroValue)
                    putExtra("extra_countdown_caption", caption)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }

            if (!launched) {
                removeCurtainNow()
                try {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun formatMidnightHeroAndCaption(): Pair<String, String> {
        val zone = cachedCommitmentZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: ZoneId.systemDefault()
        val nowMs = if (hasCachedTrustedOffset) {
            cachedTrustedOffsetMs + SystemClock.elapsedRealtime()
        } else {
            System.currentTimeMillis()
        }
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone)
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        val dur = Duration.between(now, nextMidnight)
        val hours = dur.toHours().coerceAtLeast(0)
        val mins = (dur.toMinutes() % 60L).coerceAtLeast(0)
        val hero = if (hours > 0L) "%02d:%02d".format(hours, mins) else "${mins}M"
        val caption = if (hours > 0L) "Unlocks at 00:00 · ${hours}h ${mins}m left" else "Unlocks at 00:00 · ${mins}m left"
        return hero to caption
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

    private fun showInstantBlackCurtain() {
        mainHandler.removeCallbacks(dismissCurtainRunnable)
        if (activeCurtainView == null) {
            try {
                val wm = getSystemService(WINDOW_SERVICE) as WindowManager
                val curtain = View(this).apply {
                    setBackgroundColor(Color.BLACK)
                }
                val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    flags,
                    PixelFormat.OPAQUE
                ).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                wm.addView(curtain, params)
                activeCurtainView = curtain
            } catch (_: Exception) {
            }
        }
        mainHandler.postDelayed(dismissCurtainRunnable, CURTAIN_SAFETY_TIMEOUT_MS)
    }

    private fun removeCurtainNow() {
        mainHandler.removeCallbacks(dismissCurtainRunnable)
        val view = activeCurtainView ?: return
        activeCurtainView = null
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
        removeCurtainNow()
        if (packageInstallReceiverRegistered) {
            try {
                unregisterReceiver(packageInstallReceiver)
            } catch (_: Exception) {
            }
            packageInstallReceiverRegistered = false
        }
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

        fun dismissInstantCurtain() {
            val service = activeInstance ?: return
            service.mainHandler.post { service.removeCurtainNow() }
        }

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        @Volatile
        private var cachedAppContext: Context? = null

        @Volatile
        private var cacheHydratedFromDisk: Boolean = false

        private val blockedPackagesReason = ConcurrentHashMap<String, Pair<String, String>>()

        @Volatile
        private var autoBlockedDomains: Set<String> = emptySet()

        fun updateAutoBlockedDomains(domains: Set<String>) {
            autoBlockedDomains = domains
        }

        private const val BLOCKED_CACHE_PREFS = "nerd_blocked_packages_cache"
        private const val KEY_BLOCKED_SET = "blocked_packages"
        private const val KEY_BLOCKED_DATE_ISO = "blocked_date_iso"
        private const val KEY_BLOCKED_COMMITMENT_ID = "blocked_commitment_id"

        @Volatile private var cacheCommitmentId: String = ""
        @Volatile private var cacheDateIso: String = ""

        fun setBlockedCacheMetadata(commitmentId: String, localDateIso: String) {
            if (cacheCommitmentId != commitmentId || cacheDateIso != localDateIso) {
                if (cacheDateIso.isNotBlank() && cacheDateIso != localDateIso) {
                    blockedPackagesReason.clear()
                }
                cacheCommitmentId = commitmentId
                cacheDateIso = localDateIso
                persistBlockedCache()
            }
        }

        fun hydrateBlockedCache(context: Context) {
            val appCtx = context.applicationContext
            cachedAppContext = appCtx
            if (cacheHydratedFromDisk) return
            cacheHydratedFromDisk = true
            try {
                val prefs = appCtx.getSharedPreferences(BLOCKED_CACHE_PREFS, Context.MODE_PRIVATE)
                val savedDate = prefs.getString(KEY_BLOCKED_DATE_ISO, "").orEmpty()
                val todayIso = java.time.LocalDate.now().toString()
                // Never hydrate stale blocks across midnight or without a valid today date stamp
                if (savedDate != todayIso) {
                    prefs.edit().clear().apply()
                    return
                }
                cacheDateIso = savedDate
                cacheCommitmentId = prefs.getString(KEY_BLOCKED_COMMITMENT_ID, "").orEmpty()
                val saved = prefs.getStringSet(KEY_BLOCKED_SET, emptySet()).orEmpty()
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
                    .putString(KEY_BLOCKED_DATE_ISO, cacheDateIso.ifBlank { java.time.LocalDate.now().toString() })
                    .putString(KEY_BLOCKED_COMMITMENT_ID, cacheCommitmentId)
                    .apply()
            } catch (_: Exception) {
            }
        }

        /**
         * Called by ForegroundMonitorService / UsageStatsTracker every 5 seconds when a tracked app
         * crosses its daily limit, enters a lockdown window, or Focus Mode locks it.
         * Immediately closes the app if it is currently visible (including split-screen / PiP).
         */
        fun kickOutIfInForeground(targetPackage: String, title: String, subtitle: String) {
            val prev = blockedPackagesReason.put(targetPackage, title to subtitle)
            if (prev == null || prev.first != title || prev.second != subtitle) {
                persistBlockedCache()
                BlockedAppNotificationListenerService.cancelActiveForPackage(targetPackage)
            }
            val service = activeInstance ?: return
            val visible = service.visibleInteractivePackages()
            val isVisible = targetPackage in visible || currentForegroundPackage == targetPackage

            if (isVisible) {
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
            autoBlockedDomains = emptySet()
            if (blockedPackagesReason.isNotEmpty()) {
                blockedPackagesReason.clear()
                persistBlockedCache()
            }
        }

        /**
         * Launches the Liquid Glass 10m / 5m warning overlay from the active AccessibilityService
         * (exempt from Android 14+ background activity launch restrictions).
         * Returns true if AccessibilityService is connected and dispatched the launch.
         */
        fun showTimeWarning(kind: String, minutesLeft: Int, subtitle: String): Boolean {
            val service = activeInstance ?: return false
            service.mainHandler.post {
                val intent = Intent().apply {
                    component = ComponentName(service.packageName, TIME_WARNING_OVERLAY_ACTIVITY)
                    putExtra("extra_kind", kind)
                    putExtra("extra_minutes_left", minutesLeft)
                    putExtra("extra_subtitle", subtitle)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                try {
                    service.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            return true
        }

        /**
         * Shows the 10m / 5m daily limit warning popup ONLY if [targetPackage] is currently visible
         * in the foreground (including split-screen / PiP). Returns true when dispatched.
         */
        fun showLimitWarningIfInForeground(
            targetPackage: String,
            minutesLeft: Int,
            subtitle: String
        ): Boolean {
            val service = activeInstance ?: return false
            val visible = service.visibleInteractivePackages()
            val isVisible = targetPackage in visible || currentForegroundPackage == targetPackage
            if (!isVisible) return false
            return showTimeWarning(kind = "limit", minutesLeft = minutesLeft, subtitle = subtitle)
        }

        private const val MINDFUL_FRICTION_ACTIVITY = "org.commitmentblocker.focus.MindfulFrictionActivity"
        private const val APP_BLOCK_OVERLAY_ACTIVITY = "org.commitmentblocker.focus.AppBlockOverlayActivity"
        private const val TIME_WARNING_OVERLAY_ACTIVITY = "org.commitmentblocker.focus.TimeWarningOverlayActivity"
        private const val CURTAIN_SAFETY_TIMEOUT_MS = 700L
        private const val FRICTION_COOLDOWN_MS = 5 * 60_000L
        private const val SETTINGS_SCAN_THROTTLE_MS = 350L
        private const val SETTINGS_SCAN_MAX_NODES = 300
        private const val STRICT_CACHE_MS = 5_000L

        /** AOSP Settings string resource names for the risky actions (best effort; OEM builds differ). */
        private val SETTINGS_STRING_NAMES = listOf(
            "force_stop",
            "uninstall_text",
            "disable_text",
            "clear_user_data_text",
            "remove_device_admin",
            "deactivate_device_admin",
            "accessibility_service_primary_switch_title",
            "accessibility_service_master_switch_title",
            "disable_service_title",
            "accessibility_disable_service_title"
        )

        /** AOSP DeviceAdminAdd activation prompt strings so re-activating a lapsed admin is never blocked. */
        private val SETTINGS_ACTIVATION_STRING_NAMES = listOf(
            "add_device_admin",
            "activate_device_admin"
        )

        private val SAFE_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher",
            "com.android.launcher3",
            "com.sec.android.app.launcher",
            "com.google.android.apps.nexuslauncher",
            "com.miui.home",
            "com.android.launcher2",
            "com.oppo.launcher",
            "com.oplus.launcher",
            "net.oneplus.launcher",
            "com.bbk.launcher2",
            "com.huawei.android.launcher",
            "com.nothing.launcher",
            "com.teslacoilsw.launcher",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        )

        /**
         * Matches [rawUrlBarText] against [blockedDomain] strictly on host / subdomain boundaries
         * (e.g., blocking `x.com` blocks `x.com`, `www.x.com`, `m.x.com/home`, but NEVER `netflix.com`
         * or a search query that happens to mention `x.com`).
         */
        internal fun matchesBlockedDomain(rawUrlBarText: String, blockedDomain: String): Boolean {
            val domain = blockedDomain.trim()
                .lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore(":")
                .trim('.')
            if (domain.isBlank() || !domain.contains('.')) return false

            val raw = rawUrlBarText.trim().lowercase()
            if (raw.isBlank() || raw.contains(' ')) return false
            val withoutScheme = raw.removePrefix("https://").removePrefix("http://")
            val authority = withoutScheme
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore("#")
                .substringAfterLast("@")
                .substringBefore(":")
                .trim('.')
            if (authority.isBlank()) return false
            return authority == domain || authority.endsWith(".$domain")
        }

        private val BROWSER_URL_BAR_IDS = mapOf(
            "com.android.chrome" to "com.android.chrome:id/url_bar",
            "com.chrome.beta" to "com.chrome.beta:id/url_bar",
            "com.brave.browser" to "com.brave.browser:id/url_bar",
            "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
            "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "com.opera.browser" to "com.opera.browser:id/url_field"
        )
    }
}
