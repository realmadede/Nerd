package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.DailyAppUsage

data class DisciplineScoreBreakdown(
    val totalScore: Int,         // 0..100
    val shieldPoints: Int,       // 0..40
    val focusPoints: Int,        // 0..35
    val budgetPoints: Int,       // 0..25
    val summaryInsight: String
)

/**
 * Pure offline Unified Daily Discipline Score calculator combining:
 * - Shield compliance (40 pts): staying under daily app limits
 * - Focus output (35 pts): active focus minutes completed today (target 60m)
 * - Financial discipline (25 pts): staying within monthly expense budget pace
 */
object DisciplineScoreCalculator {

    fun calculate(
        todayAppUsage: List<DailyAppUsage>,
        todayFocusMinutes: Int,
        monthSpentMinorUnits: Long,
        monthBudgetMinorUnits: Long?,
        habitsCompletedToday: Int,
        totalHabits: Int
    ): DisciplineScoreBreakdown {
        val shieldPts = if (todayAppUsage.isEmpty()) {
            0
        } else {
            val underLimitRatio = todayAppUsage.count { !it.isLimitReached }.toDouble() / todayAppUsage.size
            (underLimitRatio * 40.0).toInt().coerceIn(0, 40)
        }

        val focusRatio = (todayFocusMinutes.toDouble() / 60.0).coerceIn(0.0, 1.0)
        val habitBonus = if (totalHabits > 0) (habitsCompletedToday.toDouble() / totalHabits) * 5.0 else 0.0
        val focusPts = ((focusRatio * 30.0) + habitBonus).toInt().coerceIn(0, 35)

        val budgetPts = when {
            monthBudgetMinorUnits == null || monthBudgetMinorUnits <= 0L -> 0
            monthSpentMinorUnits <= monthBudgetMinorUnits -> {
                val ratio = 1.0 - (monthSpentMinorUnits.toDouble() / monthBudgetMinorUnits.toDouble()) * 0.4
                (ratio * 25.0).toInt().coerceIn(12, 25)
            }
            else -> 5
        }

        val total = (shieldPts + focusPts + budgetPts).coerceIn(0, 100)
        val insight = when {
            total == 0 -> "Start a Focus session, Shield commitment, or Budget to build your score"
            total >= 85 -> "Strong discipline across limits, focus, and spending"
            focusPts < 15 -> "Complete a 25m focus session to lift your daily score"
            budgetPts in 1..11 -> "Monthly spending exceeded your budget cap"
            todayAppUsage.isNotEmpty() && shieldPts < 25 -> "Several tracked apps reached their daily limits today"
            else -> "Steady progress — keep habits and focus sessions consistent"
        }

        return DisciplineScoreBreakdown(
            totalScore = total,
            shieldPoints = shieldPts,
            focusPoints = focusPts,
            budgetPoints = budgetPts,
            summaryInsight = insight
        )
    }
}
