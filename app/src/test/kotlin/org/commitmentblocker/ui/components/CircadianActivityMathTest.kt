package org.commitmentblocker.ui.components

import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.persistence.FocusSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CircadianActivityMathTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 22)

    @Test
    fun todayShowsOnlyCurrentDayTotalsWithoutAveraging() {
        val result = calculate(
            focusSessions = listOf(
                focusSession(today.minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), 60 * 60_000L),
                focusSession(today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), 30 * 60_000L)
            ),
            usageSessions = listOf(
                usageSession(today, 9, 20 * 60_000L),
                usageSession(today.minusDays(1), 9, 70 * 60_000L)
            ),
            dailyUsage = listOf(dailyUsage(today))
        )

        assertEquals(30f, result.today.focusMinutesByHour[9], 0f)
        assertEquals(20f, result.today.trackedAppMinutesByHour[9], 0f)
        assertEquals(90f / 7f, result.lastSevenDays.focusMinutesByHour[9], 0.001f)
        assertEquals(45f, result.lastSevenDays.trackedAppMinutesByHour[9], 0f)
        assertTrue(result.sharedScaleMaximum >= 45f)
    }

    @Test
    fun weeklyAppAverageUsesRecordedCoverageDaysAndIgnoresOlderData() {
        val result = calculate(
            usageSessions = listOf(
                usageSession(today.minusDays(2), 10, 30 * 60_000L),
                usageSession(today.minusDays(7), 10, 90 * 60_000L)
            ),
            dailyUsage = listOf(
                dailyUsage(today.minusDays(2)),
                dailyUsage(today.minusDays(1))
            )
        )

        assertEquals(2, result.trackedAppDaysInLastSeven)
        assertEquals(15f, result.lastSevenDays.trackedAppMinutesByHour[10], 0f)
        assertTrue(result.lastSevenDays.hasTrackedAppData)
    }

    @Test
    fun unavailableTrackingDoesNotRenderTodayAsZeroUsage() {
        val result = calculate(
            usageSessions = listOf(usageSession(today, 13, 45 * 60_000L)),
            dailyUsage = listOf(dailyUsage(today)),
            trackingAvailable = false
        )

        assertFalse(result.today.hasTrackedAppData)
        assertEquals(0f, result.today.trackedAppMinutesByHour[13], 0f)
        assertFalse(result.lastSevenDays.hasTrackedAppData)
        assertEquals(0, result.trackedAppDaysInLastSeven)
    }

    @Test
    fun availableTrackingWithNoSessionsShowsARecordedZero() {
        val result = calculate(dailyUsage = listOf(dailyUsage(today)))

        assertTrue(result.today.hasTrackedAppData)
        assertEquals(0f, result.today.trackedAppMinutesByHour[13], 0f)
    }

    @Test
    fun newSessionsAndDateChangesRecalculateTheHourlySeries() {
        val first = calculate(
            usageSessions = listOf(usageSession(today, 8, 10 * 60_000L)),
            dailyUsage = listOf(dailyUsage(today))
        )
        val afterNewSession = calculate(
            usageSessions = listOf(
                usageSession(today, 8, 10 * 60_000L),
                usageSession(today, 9, 20 * 60_000L)
            ),
            dailyUsage = listOf(dailyUsage(today))
        )
        val nextDay = today.plusDays(1)
        val afterDateChanges = calculate(
            usageSessions = listOf(
                usageSession(today, 8, 10 * 60_000L),
                usageSession(nextDay, 9, 20 * 60_000L)
            ),
            dailyUsage = listOf(dailyUsage(today), dailyUsage(nextDay)),
            date = nextDay
        )

        assertEquals(0f, first.today.trackedAppMinutesByHour[9], 0f)
        assertEquals(20f, afterNewSession.today.trackedAppMinutesByHour[9], 0f)
        assertEquals(20f, afterDateChanges.today.trackedAppMinutesByHour[9], 0f)
        assertEquals(0f, afterDateChanges.today.trackedAppMinutesByHour[8], 0f)
    }

    @Test
    fun focusSessionsUseTheCommitmentTimezoneAtDayBoundaries() {
        val timezone = ZoneId.of("America/Los_Angeles")
        val startedAt = Instant.parse("2026-12-22T08:30:00Z").toEpochMilli()

        val result = calculate(
            focusSessions = listOf(focusSession(startedAt, 20 * 60_000L)),
            date = today,
            timezone = timezone
        )

        assertEquals(20f, result.today.focusMinutesByHour[0], 0f)
        assertEquals(0f, result.today.focusMinutesByHour[8], 0f)
    }

    private fun calculate(
        focusSessions: List<FocusSessionEntity> = emptyList(),
        usageSessions: List<UsageSessionSummary> = emptyList(),
        dailyUsage: List<DailyAppUsage> = emptyList(),
        date: LocalDate = today,
        trackingAvailable: Boolean = true,
        timezone: ZoneId = zone
    ) = calculateCircadianActivityData(
        focusSessions = focusSessions,
        usageSessions = usageSessions,
        dailyUsage = dailyUsage,
        today = date,
        zone = timezone,
        usageTrackingAvailableToday = trackingAvailable
    )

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

    private fun dailyUsage(date: LocalDate) = DailyAppUsage(
        commitmentId = "commitment",
        packageName = "com.example.app",
        localDateIso = date.toString(),
        usedMillis = 0,
        limitMinutes = 60
    )
}
