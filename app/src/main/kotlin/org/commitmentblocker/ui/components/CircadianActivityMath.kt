package org.commitmentblocker.ui.components

import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.persistence.FocusSessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class CircadianActivitySeries(
    val focusMinutesByHour: List<Float>,
    val trackedAppMinutesByHour: List<Float>,
    val hasTrackedAppData: Boolean
)

internal data class CircadianActivityData(
    val today: CircadianActivitySeries,
    val lastSevenDays: CircadianActivitySeries,
    val trackedAppDaysInLastSeven: Int,
    val sharedScaleMaximum: Float
)

internal fun calculateCircadianActivityData(
    focusSessions: List<FocusSessionEntity>,
    usageSessions: List<UsageSessionSummary>,
    dailyUsage: List<DailyAppUsage>,
    today: LocalDate,
    zone: ZoneId,
    usageTrackingAvailableToday: Boolean
): CircadianActivityData {
    val firstIncludedDate = today.minusDays(6)
    val todayFocusTotals = FloatArray(24)
    val weeklyFocusTotals = FloatArray(24)
    val todayAppTotals = FloatArray(24)
    val weeklyAppTotals = FloatArray(24)

    focusSessions.forEach { session ->
        val startedAt = Instant.ofEpochMilli(session.startedAtEpochMs).atZone(zone)
        val sessionDate = startedAt.toLocalDate()
        if (sessionDate == today) {
            todayFocusTotals[startedAt.hour] += session.completedMillis / 60_000f
        }
        if (sessionDate in firstIncludedDate..today) {
            weeklyFocusTotals[startedAt.hour] += session.completedMillis / 60_000f
        }
    }

    val windowUsageSessions = usageSessions.mapNotNull { session ->
        val date = LocalDate.parse(session.localDateIso)
        if (date in firstIncludedDate..today && session.hourOfDay in 0..23) {
            date to session
        } else {
            null
        }
    }
    val recordedUsageDates = dailyUsage.asSequence()
        .map { LocalDate.parse(it.localDateIso) }
        .filter { it in firstIncludedDate..today }
        .toSet()
    val sessionDates = windowUsageSessions.mapTo(mutableSetOf()) { it.first }
    val availableDates = (recordedUsageDates + sessionDates)
        .filterTo(mutableSetOf()) { it != today || usageTrackingAvailableToday }

    val todayHasTrackedAppData = usageTrackingAvailableToday && today in availableDates
    windowUsageSessions.forEach { (date, session) ->
        if (date == today && todayHasTrackedAppData) {
            todayAppTotals[session.hourOfDay] += session.durationMillis / 60_000f
        }
        if (date in availableDates) {
            weeklyAppTotals[session.hourOfDay] += session.durationMillis / 60_000f
        }
    }

    val weeklyAppDayCount = availableDates.size
    val todaySeries = CircadianActivitySeries(
        focusMinutesByHour = todayFocusTotals.toList(),
        trackedAppMinutesByHour = if (todayHasTrackedAppData) todayAppTotals.toList() else List(24) { 0f },
        hasTrackedAppData = todayHasTrackedAppData
    )
    val weeklySeries = CircadianActivitySeries(
        focusMinutesByHour = weeklyFocusTotals.map { it / 7f },
        trackedAppMinutesByHour = if (weeklyAppDayCount > 0) {
            weeklyAppTotals.map { it / weeklyAppDayCount }
        } else {
            List(24) { 0f }
        },
        hasTrackedAppData = weeklyAppDayCount > 0
    )

    val sharedScaleMaximum = maxOf(
        todaySeries.focusMinutesByHour.maxOrNull() ?: 0f,
        todaySeries.trackedAppMinutesByHour.maxOrNull() ?: 0f,
        weeklySeries.focusMinutesByHour.maxOrNull() ?: 0f,
        weeklySeries.trackedAppMinutesByHour.maxOrNull() ?: 0f,
        1f
    ) * 1.15f

    return CircadianActivityData(
        today = todaySeries,
        lastSevenDays = weeklySeries,
        trackedAppDaysInLastSeven = weeklyAppDayCount,
        sharedScaleMaximum = sharedScaleMaximum
    )
}
