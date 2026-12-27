package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.DailyAppUsage
import kotlin.math.roundToInt

data class DisciplineScoreBreakdown(
    val totalScore: Int,         // 0..100, normalized to the components that apply to you
    val shieldPoints: Int,       // 0..40 raw
    val focusPoints: Int,        // 0..35 raw
    val budgetPoints: Int,       // 0..25 raw
    val summaryInsight: String,
    /** False when there is no active commitment usage to judge, so Shield is excluded from the total. */
    val shieldApplicable: Boolean = true,
    /** False when no monthly budget is set, so Budget is excluded from the total. */
    val budgetApplicable: Boolean = true,
    /** Minutes still needed to reach today's focus target (0 once reached). */
    val focusMinutesToTarget: Int = 0
)

/**
 * Pure offline Unified Daily Discipline Score calculator combining:
 * - Shield compliance (40 pts): staying under daily app limits
 * - Focus output (35 pts): active focus minutes completed today (target [FOCUS_TARGET_MINUTES]) + habit bonus
 * - Financial discipline (25 pts): keeping month-to-date spending on or under your monthly budget pace
 *
 * The total is normalized against the components that actually apply: without a budget the 25 budget
 * points simply don't exist, so a perfect day can still reach 100 instead of capping at 75.
 */
object DisciplineScoreCalculator {

    const val SHIELD_MAX = 40
    const val FOCUS_MAX = 35
    const val BUDGET_MAX = 25
    const val FOCUS_TARGET_MINUTES = 60
    private const val STRONG_SCORE = 85
    private const val OVER_BUDGET_MAX_POINTS = 5
    private const val BEHIND_PACE_FLOOR = 12

    fun calculate(
        todayAppUsage: List<DailyAppUsage>,
        todayFocusMinutes: Int,
        monthSpentMinorUnits: Long,
        monthBudgetMinorUnits: Long?,
        habitsCompletedToday: Int,
        totalHabits: Int,
        /** 1-based day of the month; with [daysInMonth] enables pace-aware budget scoring (0 = ignore pace). */
        dayOfMonth: Int = 0,
        daysInMonth: Int = 0
    ): DisciplineScoreBreakdown {
        val shieldApplicable = todayAppUsage.isNotEmpty()
        val shieldPts = if (!shieldApplicable) {
            0
        } else {
            val underLimitRatio = todayAppUsage.count { !it.isLimitReached }.toDouble() / todayAppUsage.size
            (underLimitRatio * SHIELD_MAX).toInt().coerceIn(0, SHIELD_MAX)
        }

        val focusRatio = (todayFocusMinutes.toDouble() / FOCUS_TARGET_MINUTES).coerceIn(0.0, 1.0)
        // When no habits are configured, allocate the full 35 focus points to Focus minutes so users
        // without habits (and historical widget trend days) can still reach 100 instead of capping lower.
        val focusPts = if (totalHabits > 0) {
            val habitBonus = (habitsCompletedToday.toDouble() / totalHabits).coerceIn(0.0, 1.0) * 5.0
            ((focusRatio * 30.0) + habitBonus).toInt().coerceIn(0, FOCUS_MAX)
        } else {
            (focusRatio * FOCUS_MAX.toDouble()).toInt().coerceIn(0, FOCUS_MAX)
        }
        val focusMinutesToTarget = (FOCUS_TARGET_MINUTES - todayFocusMinutes).coerceAtLeast(0)

        val budgetApplicable = monthBudgetMinorUnits != null && monthBudgetMinorUnits > 0L
        val overBudget = budgetApplicable && monthSpentMinorUnits > monthBudgetMinorUnits
        val budgetPts = budgetPoints(monthSpentMinorUnits, monthBudgetMinorUnits, dayOfMonth, daysInMonth)
        val behindPace = budgetApplicable && !overBudget && budgetPts < BUDGET_MAX

        val possible = FOCUS_MAX +
            (if (shieldApplicable) SHIELD_MAX else 0) +
            (if (budgetApplicable) BUDGET_MAX else 0)
        val earned = shieldPts + focusPts + (if (budgetApplicable) budgetPts else 0)
        val total = ((earned * 100.0) / possible).roundToInt().coerceIn(0, 100)

        val insight = when {
            total == 0 -> "Start a Focus session, Shield commitment, or Budget to build your score"
            total >= STRONG_SCORE -> "Strong discipline across limits, focus, and spending"
            focusPts < 15 && focusMinutesToTarget > 0 ->
                "Focus $focusMinutesToTarget more min to reach today's ${FOCUS_TARGET_MINUTES}m target"
            overBudget -> "Monthly spending exceeded your budget cap"
            behindPace -> "Spending is running ahead of your monthly budget pace"
            shieldApplicable && shieldPts < 25 -> "Several tracked apps reached their daily limits today"
            !budgetApplicable -> "Set a monthly budget to include spending in your score"
            else -> "Steady progress — keep habits and focus sessions consistent"
        }

        return DisciplineScoreBreakdown(
            totalScore = total,
            shieldPoints = shieldPts,
            focusPoints = focusPts,
            budgetPoints = budgetPts,
            summaryInsight = insight,
            shieldApplicable = shieldApplicable,
            budgetApplicable = budgetApplicable,
            focusMinutesToTarget = focusMinutesToTarget
        )
    }

    /**
     * Budget points (0..25):
     * - No budget → 0 (and excluded from the total).
     * - At or under the month's pace → full 25 (on the last day, anything within budget is on pace).
     * - Ahead of pace but within budget → slides from 25 down to 12 as spending approaches the cap.
     * - Over budget → 5 fading to 0 as the overshoot grows to 100% of the budget.
     */
    internal fun budgetPoints(
        spentMinorUnits: Long,
        budgetMinorUnits: Long?,
        dayOfMonth: Int,
        daysInMonth: Int
    ): Int {
        if (budgetMinorUnits == null || budgetMinorUnits <= 0L) return 0
        val budget = budgetMinorUnits.toDouble()
        val spent = spentMinorUnits.coerceAtLeast(0L).toDouble()

        if (spent > budget) {
            val overshoot = ((spent - budget) / budget).coerceIn(0.0, 1.0)
            return (OVER_BUDGET_MAX_POINTS * (1.0 - overshoot)).roundToInt()
        }

        val spentRatio = spent / budget
        val paceRatio = if (dayOfMonth > 0 && daysInMonth > 0) {
            (dayOfMonth.toDouble() / daysInMonth).coerceIn(0.0, 1.0)
        } else {
            1.0
        }
        if (spentRatio <= paceRatio) return BUDGET_MAX

        val ahead = (spentRatio - paceRatio) / (1.0 - paceRatio).coerceAtLeast(1e-9)
        val span = BUDGET_MAX - BEHIND_PACE_FLOOR
        return (BUDGET_MAX - ahead.coerceIn(0.0, 1.0) * span).toInt().coerceIn(BEHIND_PACE_FLOOR, BUDGET_MAX)
    }
}
