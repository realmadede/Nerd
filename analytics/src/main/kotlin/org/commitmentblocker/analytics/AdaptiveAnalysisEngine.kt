package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.DailyAppUsage

data class UsageSessionSummary(
    val packageName: String,
    val localDateIso: String,
    val hourOfDay: Int,
    val durationMillis: Long
)

data class AppUsageAnalytics(
    val packageName: String,
    val configuredLimitMinutes: Int,
    val daysTracked: Int,
    val averageDailyMinutes: Double,
    val totalOpenCount: Int,
    val totalSuspendedAttempts: Int,
    val limitExhaustedDays: Int,
    val exhaustionRate: Double,
    val trendDeltaMinutes: Double, // positive = increasing usage over time, negative = decreasing
    val peakDistractionHour: Int?
)

data class AdaptiveRecommendation(
    val packageName: String,
    val currentLimitMinutes: Int,
    val suggestedNextCommitmentLimitMinutes: Int,
    val rationale: String
)

data class AdaptiveAnalysisReport(
    val isUnlocked: Boolean,
    val elapsedDays: Long,
    val daysUntilUnlock: Long,
    val overallPeakHours: List<Int>,
    val perAppAnalytics: List<AppUsageAnalytics>,
    val recommendations: List<AdaptiveRecommendation>
)

/**
 * Strictly observational and recommendation-based adaptive analysis engine.
 *
 * Activates only after 14 elapsed days of an active commitment (or upon expiration
 * of a commitment that lasted >= 14 days). Never mutates an active commitment.
 */
class AdaptiveAnalysisEngine {

    fun analyze(
        commitment: Commitment,
        dailyRecords: List<DailyAppUsage>,
        sessions: List<UsageSessionSummary>,
        trustedNowEpochMs: Long
    ): AdaptiveAnalysisReport {
        val effectiveNow = minOf(trustedNowEpochMs, commitment.expiresAtEpochMs)
        val elapsedDays = commitment.elapsedDaysAt(effectiveNow)
            .coerceAtMost(commitment.originalDurationDays.toLong())
        val isUnlocked = elapsedDays >= CommitmentConstraints.ADAPTIVE_ANALYSIS_UNLOCK_DAYS
        val daysUntilUnlock = (CommitmentConstraints.ADAPTIVE_ANALYSIS_UNLOCK_DAYS - elapsedDays).coerceAtLeast(0L)

        val hourlyTotals = LongArray(24) { 0L }
        sessions.forEach { session ->
            if (session.hourOfDay in 0..23 && session.durationMillis > 0L) {
                hourlyTotals[session.hourOfDay] += session.durationMillis
            }
        }
        val overallPeakHours = hourlyTotals.indices
            .filter { hourlyTotals[it] > 0L }
            .sortedByDescending { hourlyTotals[it] }
            .take(3)

        val perApp = commitment.apps.map { rule ->
            val appDays = dailyRecords
                .filter { it.packageName == rule.packageName }
                .sortedBy { it.localDateIso }
            val appSessions = sessions.filter { it.packageName == rule.packageName }

            val effectiveDays = maxOf(elapsedDays.toInt(), appDays.size)
            val averageMinutes = if (effectiveDays == 0) 0.0 else {
                appDays.sumOf { it.usedMillis } / 60_000.0 / effectiveDays
            }
            val totalOpens = appDays.sumOf { it.openCount }
            val totalSuspendedAttempts = appDays.sumOf { it.suspendedAttempts }
            val exhaustedDays = appDays.count { it.isLimitReached }
            val exhaustionRate = if (effectiveDays == 0) 0.0 else exhaustedDays.toDouble() / effectiveDays

            val trendDelta = if (appDays.size >= 4) {
                val midpoint = appDays.size / 2
                val firstHalfAvg = appDays.take(midpoint).map { it.usedMillis / 60_000.0 }.average()
                val secondHalfAvg = appDays.drop(midpoint).map { it.usedMillis / 60_000.0 }.average()
                secondHalfAvg - firstHalfAvg
            } else {
                0.0
            }

            val peakHour = appSessions
                .filter { it.hourOfDay in 0..23 }
                .groupBy { it.hourOfDay }
                .maxByOrNull { (_, list) -> list.sumOf { it.durationMillis } }
                ?.key

            AppUsageAnalytics(
                packageName = rule.packageName,
                configuredLimitMinutes = rule.dailyLimitMinutes,
                daysTracked = effectiveDays,
                averageDailyMinutes = averageMinutes,
                totalOpenCount = totalOpens,
                totalSuspendedAttempts = totalSuspendedAttempts,
                limitExhaustedDays = exhaustedDays,
                exhaustionRate = exhaustionRate,
                trendDeltaMinutes = trendDelta,
                peakDistractionHour = peakHour
            )
        }

        // Recommendations are only populated once the 14-day observation window has elapsed,
        // and are strictly advisory for the NEXT commitment after expiration.
        val recommendations = if (!isUnlocked) {
            emptyList()
        } else {
            perApp.map { stats -> buildRecommendation(stats) }
        }

        return AdaptiveAnalysisReport(
            isUnlocked = isUnlocked,
            elapsedDays = elapsedDays,
            daysUntilUnlock = daysUntilUnlock,
            overallPeakHours = overallPeakHours,
            perAppAnalytics = perApp,
            recommendations = recommendations
        )
    }

    private fun buildRecommendation(stats: AppUsageAnalytics): AdaptiveRecommendation {
        val current = stats.configuredLimitMinutes
        return when {
            stats.exhaustionRate >= 0.70 && stats.totalSuspendedAttempts >= 5 -> {
                val tighter = (current - 10).coerceAtLeast(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES)
                val advice = if (tighter < current) {
                    "Consider tightening to $tighter min in your next commitment."
                } else {
                    "Already at the ${CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES} min floor — consider adding lockdown windows or Mindful Pause next time."
                }
                AdaptiveRecommendation(
                    packageName = stats.packageName,
                    currentLimitMinutes = current,
                    suggestedNextCommitmentLimitMinutes = tighter,
                    rationale = "Frequently reached the $current min limit (${(stats.exhaustionRate * 100).toInt()}% of days) " +
                        "with ${stats.totalSuspendedAttempts} blocked launch attempts. $advice"
                )
            }
            stats.daysTracked >= 7 && stats.averageDailyMinutes < current * 0.5 && stats.exhaustionRate < 0.15 -> {
                val lower = (stats.averageDailyMinutes.toInt() + 10)
                    .coerceIn(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES, current)
                val advice = if (lower < current) {
                    "You can comfortably lock in a $lower min limit next time."
                } else {
                    "Keeping the $current min floor is recommended next time."
                }
                AdaptiveRecommendation(
                    packageName = stats.packageName,
                    currentLimitMinutes = current,
                    suggestedNextCommitmentLimitMinutes = lower,
                    rationale = "Average usage (${stats.averageDailyMinutes.toInt()} min/day) stayed well below $current min. $advice"
                )
            }
            else -> {
                AdaptiveRecommendation(
                    packageName = stats.packageName,
                    currentLimitMinutes = current,
                    suggestedNextCommitmentLimitMinutes = current,
                    rationale = "Usage patterns appear balanced around your $current min allowance " +
                        "(avg ${stats.averageDailyMinutes.toInt()} min/day). Keeping $current min is recommended."
                )
            }
        }
    }
}
