package org.commitmentblocker.usage

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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
 * 1. Immediately blocks tracked apps that reached their daily limit or are inside an active Lockdown Window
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
    private val frictionCooldownMs = ConcurrentHashMap<String, Long>()
    private val blockCooldownMs = ConcurrentHashMap<String, Long>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in SAFE_SYSTEM_PACKAGES) return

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
                enforceBlock(
                    key = "app:$pkg",
                    title = blockTitle,
                    target = appName,
                    subtitle = blockSubtitle
                )
                return@launch
            }

            // 3. Optional 10-second Mindful Friction pause before entering tracked apps
            if (preferences.isMindfulFrictionEnabledNow()) {
                val now = System.currentTimeMillis()
                val lastShown = frictionCooldownMs[pkg] ?: 0L
                if (now - lastShown >= FRICTION_COOLDOWN_MS) {
                    frictionCooldownMs[pkg] = now
                    val intent = Intent().apply {
                        component = ComponentName(packageName, MINDFUL_FRICTION_ACTIVITY)
                        putExtra("extra_app_name", appName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    try {
                        startActivity(intent)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun enforceBlock(key: String, title: String, target: String, subtitle: String) {
        val now = System.currentTimeMillis()
        val last = blockCooldownMs[key] ?: 0L
        if (now - last < 1_500L) return
        blockCooldownMs[key] = now

        performGlobalAction(GLOBAL_ACTION_HOME)
        val intent = Intent().apply {
            component = ComponentName(packageName, APP_BLOCK_OVERLAY_ACTIVITY)
            putExtra("extra_title", title)
            putExtra("extra_target", target)
            putExtra("extra_subtitle", subtitle)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(intent)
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
        scope.cancel()
        super.onDestroy()
    }

    companion object {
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
