package org.commitmentblocker.usage

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.commitmentblocker.enforcement.PackagePolicyController
import javax.inject.Inject

/**
 * Optional supplementary AccessibilityService for lower-latency foreground transition detection
 * and observing attempts to launch suspended applications (for post-Day-14 adaptive analytics).
 *
 * Primary enforcement relies on DevicePolicyManager + UsageStatsManager, never on Accessibility alone.
 */
@AndroidEntryPoint
class CommitmentAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var usageStatsTracker: UsageStatsTracker

    @Inject
    lateinit var policyController: PackagePolicyController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

        scope.launch {
            if (policyController.isPackageSuspended(pkg)) {
                usageStatsTracker.recordSuspendedLaunchAttempt(pkg)
            } else {
                usageStatsTracker.reconcileUsageAndEnforce()
            }
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
