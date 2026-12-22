package org.commitmentblocker.ui.components

import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.persistence.FocusSessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class CircadianActivityAverages(
    val focusMinutesByHour: List<Float>,
    val trackedAppMinutesByHour: List<Float>
)

internal fun calculateCircadianActivityAverages(
    focusSessions: List<FocusSessionEntity>,
    usageSessions: List<UsageSessionSummary>,
    today: LocalDate,
    zone: ZoneId
): CircadianActivityAverages {
    val firstIncludedDate = today.minusDays(6)
    val focusTotals = FloatArray(24)
    val trackedAppTotals = FloatArray(24)

    focusSessions.forEach { session ->
        val startedAt = Instant.ofEpochMilli(session.startedAtEpochMs).atZone(zone)
        if (startedAt.toLocalDate() in firstIncludedDate..today && startedAt.hour in 0..23) {
            focusTotals[startedAt.hour] += session.completedMillis / 60_000f
        }
    }

    usageSessions.forEach { session ->
        val date = LocalDate.parse(session.localDateIso)
        if (date in firstIncludedDate..today && session.hourOfDay in 0..23) {
            trackedAppTotals[session.hourOfDay] += session.durationMillis / 60_000f
        }
    }

    return CircadianActivityAverages(
        focusMinutesByHour = focusTotals.map { it / 7f },
        trackedAppMinutesByHour = trackedAppTotals.map { it / 7f }
    )
}
