package org.commitmentblocker.ui.components

import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.persistence.FocusSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CircadianActivityMathTest {

    @Test
    fun averagesRecentSessionsByHourAndExcludesOlderSessions() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 22)
        val startOfWindow = today.minusDays(6).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val oldSession = startOfWindow - 24 * 60 * 60 * 1000L

        val result = calculateCircadianActivityAverages(
            focusSessions = listOf(
                focusSession(startedAt = startOfWindow, completedMillis = 60 * 60_000L),
                focusSession(startedAt = oldSession, completedMillis = 7 * 60 * 60_000L)
            ),
            usageSessions = listOf(
                usageSession(date = today.minusDays(2), hour = 9, durationMillis = 70 * 60_000L),
                usageSession(date = today.minusDays(7), hour = 9, durationMillis = 14 * 60 * 60_000L)
            ),
            today = today,
            zone = zone
        )

        assertEquals(60f / 7f, result.focusMinutesByHour[9], 0.001f)
        assertEquals(10f, result.trackedAppMinutesByHour[9], 0.001f)
    }

    @Test
    fun usesEachSessionStartHourAndLeavesUnrecordedHoursAtZero() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 22)
        val start = today.atTime(18, 30).atZone(zone).toInstant().toEpochMilli()

        val result = calculateCircadianActivityAverages(
            focusSessions = listOf(focusSession(startedAt = start, completedMillis = 35 * 60_000L)),
            usageSessions = listOf(
                usageSession(date = today, hour = 21, durationMillis = 14 * 60_000L)
            ),
            today = today,
            zone = zone
        )

        assertEquals(5f, result.focusMinutesByHour[18], 0.001f)
        assertEquals(2f, result.trackedAppMinutesByHour[21], 0.001f)
        assertEquals(0f, result.focusMinutesByHour[17], 0f)
        assertEquals(0f, result.trackedAppMinutesByHour[22], 0f)
    }

    private fun focusSession(startedAt: Long, completedMillis: Long) = FocusSessionEntity(
        taskId = null,
        taskTitle = "Focus",
        category = "",
        plannedMinutes = 25,
        completedMillis = completedMillis,
        dndEnabled = false,
        completedFully = true,
        startedAtEpochMs = startedAt,
        endedAtEpochMs = startedAt + completedMillis,
        localDateIso = "",
        completionNote = ""
    )

    private fun usageSession(date: LocalDate, hour: Int, durationMillis: Long) =
        UsageSessionSummary(
            packageName = "com.example.app",
            localDateIso = date.toString(),
            hourOfDay = hour,
            durationMillis = durationMillis
        )
}
