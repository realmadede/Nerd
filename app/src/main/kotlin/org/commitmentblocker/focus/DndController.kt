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

    private val prefs by lazy {
        context.getSharedPreferences("nerd_dnd_state", Context.MODE_PRIVATE)
    }

    @Volatile
    private var previousInterruptionFilter: Int? = null

    fun hasDndPermission(): Boolean =
        try {
            notificationManager.isNotificationPolicyAccessGranted
        } catch (_: Exception) {
            false
        }

    fun isSystemDndActive(): Boolean =
        try {
            notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        } catch (_: Exception) {
            false
        }

    fun createDndSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun enableFocusDnd(): Boolean {
        if (!hasDndPermission()) return false
        return try {
            val saved = previousInterruptionFilter ?: readPersistedFilter()
            if (saved == null) {
                val current = notificationManager.currentInterruptionFilter
                previousInterruptionFilter = current
                prefs.edit().putInt(KEY_PREV_FILTER, current).apply()
            } else {
                previousInterruptionFilter = saved
            }
            // Priority-only DND silences distracting notifications while allowing alarms/starred calls
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun enableClassDndUntil(endEpochMs: Long): Boolean {
        if (!enableFocusDnd()) return false
        prefs.edit().putLong(KEY_CLASS_DND_END_EPOCH_MS, endEpochMs).apply()
        return true
    }

    fun getPendingClassDndEndEpochMs(): Long =
        prefs.getLong(KEY_CLASS_DND_END_EPOCH_MS, 0L)

    fun restoreClassDndIfDue(isFocusSessionActive: Boolean): Boolean {
        prefs.edit().remove(KEY_CLASS_DND_END_EPOCH_MS).apply()
        if (isFocusSessionActive) return false
        return restorePreviousDndState()
    }

    fun restorePreviousDndState(): Boolean {
        val saved = previousInterruptionFilter ?: readPersistedFilter()
        previousInterruptionFilter = null
        prefs.edit()
            .remove(KEY_PREV_FILTER)
            .remove(KEY_CLASS_DND_END_EPOCH_MS)
            .apply()
        if (!hasDndPermission()) return false
        return try {
            val target = saved ?: NotificationManager.INTERRUPTION_FILTER_ALL
            notificationManager.setInterruptionFilter(target)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun readPersistedFilter(): Int? =
        if (prefs.contains(KEY_PREV_FILTER)) prefs.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL) else null

    companion object {
        private const val KEY_PREV_FILTER = "prev_interruption_filter"
        private const val KEY_CLASS_DND_END_EPOCH_MS = "class_dnd_end_epoch_ms"
    }
}
