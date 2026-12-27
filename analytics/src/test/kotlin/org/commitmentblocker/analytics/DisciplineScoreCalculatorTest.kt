package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.DailyAppUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisciplineScoreCalculatorTest {

    private fun usage(pkg: String, usedMin: Long, limitMin: Int) =
        DailyAppUsage("c1", pkg, "2026-12-20", usedMillis = usedMin * 60_000L, limitMinutes = limitMin)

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
        assertFalse(score.shieldApplicable)
        assertFalse(score.budgetApplicable)
    }

    @Test
    fun `a perfect day can reach 100 without a budget`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = listOf(usage("com.a", 10, 45)),
            todayFocusMinutes = 60,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 2,
            totalHabits = 2
        )

        assertEquals(100, score.totalScore)
        assertFalse(score.budgetApplicable)
        assertTrue(score.shieldApplicable)
    }

    @Test
    fun `total is normalized to the applicable components only`() {
        // Shield 40/40 earned, focus 0/35, no budget -> 40 / 75 = 53
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = listOf(usage("com.a", 0, 45)),
            todayFocusMinutes = 0,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 0,
            totalHabits = 0
        )

        assertEquals(40, score.shieldPoints)
        assertEquals(53, score.totalScore)
    }

    @Test
    fun `apps that hit their limit reduce shield points`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = listOf(usage("com.a", 45, 45), usage("com.b", 5, 45)),
            todayFocusMinutes = 0,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 0,
            totalHabits = 0
        )

        assertEquals(20, score.shieldPoints)
    }

    @Test
    fun `25 minutes of focus is partial credit and the hint reports minutes to the 60m target`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = emptyList(),
            todayFocusMinutes = 25,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 0,
            totalHabits = 0
        )

        assertEquals(14, score.focusPoints)
        assertEquals(35, score.focusMinutesToTarget)
        assertTrue(score.summaryInsight.contains("35"))
        assertTrue(score.summaryInsight.contains("60m"))
    }

    @Test
    fun `focus minutes to target never goes negative`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = emptyList(),
            todayFocusMinutes = 200,
            monthSpentMinorUnits = 0L,
            monthBudgetMinorUnits = null,
            habitsCompletedToday = 0,
            totalHabits = 0
        )

        assertEquals(0, score.focusMinutesToTarget)
        assertEquals(35, score.focusPoints)
        assertEquals(100, score.totalScore)
    }

    @Test
    fun `budget at or under the monthly pace earns full points`() {
        // Day 15 of 30: pace is 50%; spent 40% -> on pace.
        assertEquals(25, DisciplineScoreCalculator.budgetPoints(400L, 1_000L, 15, 30))
        // Exactly on pace.
        assertEquals(25, DisciplineScoreCalculator.budgetPoints(500L, 1_000L, 15, 30))
    }

    @Test
    fun `spending ahead of pace slides down to the floor at the budget cap`() {
        // Day 1 of 30 and 99% of the budget already gone: barely above the 12-point floor.
        val nearCap = DisciplineScoreCalculator.budgetPoints(990L, 1_000L, 1, 30)
        assertTrue("expected near the floor but was $nearCap", nearCap in 12..13)
        // Exactly at the cap while far ahead of pace.
        assertEquals(12, DisciplineScoreCalculator.budgetPoints(1_000L, 1_000L, 1, 30))
        // Slightly ahead of pace scores between the floor and the max.
        val slightlyAhead = DisciplineScoreCalculator.budgetPoints(600L, 1_000L, 15, 30)
        assertTrue(slightlyAhead in 13..24)
    }

    @Test
    fun `last day of the month treats any within-budget spend as on pace`() {
        assertEquals(25, DisciplineScoreCalculator.budgetPoints(1_000L, 1_000L, 31, 31))
    }

    @Test
    fun `going over budget scores 5 down to 0`() {
        // A hair over the cap is still 5; the score fades to 0 as the overshoot reaches 100% of the budget.
        assertEquals(5, DisciplineScoreCalculator.budgetPoints(1_001L, 1_000L, 31, 31))
        assertEquals(4, DisciplineScoreCalculator.budgetPoints(1_200L, 1_000L, 10, 30))
        assertEquals(0, DisciplineScoreCalculator.budgetPoints(2_000L, 1_000L, 10, 30))
        assertEquals(0, DisciplineScoreCalculator.budgetPoints(2_500L, 1_000L, 10, 30))
    }

    @Test
    fun `pace is ignored when the day of month is unknown`() {
        assertEquals(25, DisciplineScoreCalculator.budgetPoints(900L, 1_000L, 0, 0))
    }

    @Test
    fun `no budget means zero budget points and it is excluded from the total`() {
        assertEquals(0, DisciplineScoreCalculator.budgetPoints(500L, null, 10, 30))
        assertEquals(0, DisciplineScoreCalculator.budgetPoints(500L, 0L, 10, 30))
    }

    @Test
    fun `over budget insight is reported`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = listOf(usage("com.a", 5, 45)),
            todayFocusMinutes = 60,
            monthSpentMinorUnits = 2_000L,
            monthBudgetMinorUnits = 1_000L,
            habitsCompletedToday = 0,
            totalHabits = 0,
            dayOfMonth = 10,
            daysInMonth = 30
        )

        assertTrue(score.summaryInsight.contains("exceeded"))
        assertTrue(score.totalScore < 85)
    }

    @Test
    fun `strong insight needs the normalized score to reach 85`() {
        val score = DisciplineScoreCalculator.calculate(
            todayAppUsage = listOf(usage("com.a", 5, 45)),
            todayFocusMinutes = 60,
            monthSpentMinorUnits = 100L,
            monthBudgetMinorUnits = 1_000L,
            habitsCompletedToday = 1,
            totalHabits = 1,
            dayOfMonth = 20,
            daysInMonth = 30
        )

        assertEquals(100, score.totalScore)
        assertTrue(score.summaryInsight.startsWith("Strong"))
    }
}
