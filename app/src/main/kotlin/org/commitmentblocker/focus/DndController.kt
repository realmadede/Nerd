package org.commitmentblocker.focus

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Controls Android Do Not Disturb (Notification Policy) during Focus Mode.
 * Saves the user's prior interruption filter before enabling DND and restores it
 * when the Focus session ends or is stopped.
 */
@Singleton
class DndController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val notificationManager: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Volatile
    private var previousInterruptionFilter: Int? = null

    fun hasDndPermission(): Boolean =
        try {
            notificationManager.isNotificationPolicyAccessGranted
        } catch (_: Exception) {
            false
        }

    fun createDndSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun enableFocusDnd(): Boolean {
        if (!hasDndPermission()) return false
        return try {
            if (previousInterruptionFilter == null) {
                previousInterruptionFilter = notificationManager.currentInterruptionFilter
            }
            // Priority-only DND silences distracting notifications while allowing alarms/starred calls
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun restorePreviousDndState(): Boolean {
        if (!hasDndPermission()) {
            previousInterruptionFilter = null
            return false
        }
        return try {
            val target = previousInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            notificationManager.setInterruptionFilter(target)
            previousInterruptionFilter = null
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
