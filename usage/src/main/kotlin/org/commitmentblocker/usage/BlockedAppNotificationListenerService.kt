package org.commitmentblocker.usage

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.commitmentblocker.persistence.AppPreferencesDataStore
import javax.inject.Inject

/**
 * Optional NotificationListenerService that suppresses notifications (and inline Quick Reply)
 * from apps that are currently locked by Nerd (daily limit reached, Lockdown Window, or Focus Mode).
 *
 * Uses an in-memory volatile cache so cancellation happens in < 1ms before the shade or heads-up
 * notification gives the user a way to read or reply to locked apps.
 */
@AndroidEntryPoint
class BlockedAppNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var preferences: AppPreferencesDataStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefJob: Job? = null

    @Volatile
    private var suppressionEnabled: Boolean = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        CommitmentAccessibilityService.hydrateBlockedCache(applicationContext)
        prefJob?.cancel()
        prefJob = scope.launch {
            preferences.suppressBlockedNotifications.collectLatest { enabled ->
                suppressionEnabled = enabled
                if (enabled) {
                    sweepAllCurrentlyBlocked()
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || !suppressionEnabled) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        if (CommitmentAccessibilityService.isPackageCurrentlyBlocked(pkg, applicationContext)) {
            try {
                cancelNotification(sbn.key)
            } catch (_: Exception) {
            }
        }
    }

    private fun sweepPackage(targetPackage: String) {
        if (!suppressionEnabled) return
        try {
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == targetPackage) {
                    cancelNotification(sbn.key)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun sweepAllCurrentlyBlocked() {
        if (!suppressionEnabled) return
        try {
            activeNotifications?.forEach { sbn ->
                val pkg = sbn.packageName ?: return@forEach
                if (pkg != packageName && CommitmentAccessibilityService.isPackageCurrentlyBlocked(pkg, applicationContext)) {
                    cancelNotification(sbn.key)
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        prefJob?.cancel()
        prefJob = null
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeInstance: BlockedAppNotificationListenerService? = null

        fun cancelActiveForPackage(targetPackage: String) {
            activeInstance?.sweepPackage(targetPackage)
        }
    }
}
