package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.DailyAppUsage
import org.junit.Assert.assertTrue
import org.junit.Test

class DisciplineScoreCalculatorTest {

    @Test
    fun `computes high discipline score when limits, focus, habits, and budget are met`() {
        val usage = listOf(
            DailyAppUsage("c1", "com.a", "2026-12-20", usedMillis = 15 * 60_000L, limitMinutes = 30),
            DailyAppUsage("c1", "com.b", "2026-12-20", usedMillis = 20 * 60_000L, limitMinutes = 45)
        )
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = usage,
            todayFocusMinutes = 60,
            monthSpentMinorUnits = 100_000L,
            monthBudgetMinorUnits = 300_000L,
            habitsCompletedToday = 2,
            totalHabits = 2
        )

        assertTrue(score.totalScore >= 85)
    }

    @Test
    fun `starts at zero when no commitment, focus, or budget exists`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = emptyList(),
            todayFocusMinutes = 0,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 0,
            totalHabits = 0
        )

        assertTrue(score.totalScore == 0)
        assertTrue(score.shieldPoints == 0)
        assertTrue(score.focusPoints == 0)
        assertTrue(score.budgetPoints == 0)
    }
}
