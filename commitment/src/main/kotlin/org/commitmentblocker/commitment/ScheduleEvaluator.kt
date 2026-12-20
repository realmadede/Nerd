package org.commitmentblocker.commitment

import java.time.Instant
import java.time.ZoneId

data class ShieldTimeWindow(
    val label: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
) {
    fun formattedRange(): String =
        "%02d:%02d – %02d:%02d".format(startHour, startMinute, endHour, endMinute)
}

/**
 * Evaluates immutable daily lockdown time windows (supports both daytime windows
 * like 08:00-12:00 and overnight windows like 22:00-07:00) using the commitment's
 * frozen activation timezone.
 */
object ScheduleEvaluator {

    fun isInsideWindow(
        window: ShieldTimeWindow,
        trustedNowEpochMs: Long,
        commitmentTimezoneId: String
    ): Boolean {
        val zoned = Instant.ofEpochMilli(trustedNowEpochMs).atZone(ZoneId.of(commitmentTimezoneId))
        val nowMinutes = zoned.hour * 60 + zoned.minute
        val startMinutes = window.startHour * 60 + window.startMinute
        val endMinutes = window.endHour * 60 + window.endMinute

        return if (startMinutes <= endMinutes) {
            nowMinutes in startMinutes until endMinutes
        } else {
            // Overnight schedule (e.g. 22:00 -> 07:00)
            nowMinutes >= startMinutes || nowMinutes < endMinutes
        }
    }

    fun isAnyWindowActive(
        windows: List<ShieldTimeWindow>,
        trustedNowEpochMs: Long,
        commitmentTimezoneId: String
    ): Boolean = windows.any { isInsideWindow(it, trustedNowEpochMs, commitmentTimezoneId) }
}
