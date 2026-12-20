package org.commitmentblocker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExpenseQuantitativeMathTest {

    @Test
    fun `OLS linear regression computes exact slope, R2, and end-of-period projection`() {
        val start = LocalDate.of(2026, 12, 1)
        val end = LocalDate.of(2026, 12, 10)
        val today = LocalDate.of(2026, 12, 5)
        // Constant 10,000 TZS per day for 5 days -> cumulative: 10k, 20k, 30k, 40k, 50k
        val daily = (0 until 5).associate { start.plusDays(it.toLong()) to 10_000L }

        val analysis = ExpenseQuantitativeMath.computeTrajectory(start, end, today, daily)

        assertEquals(5, analysis.elapsedCount)
        assertEquals(10_000.0, analysis.slopePerDay, 0.01)
        assertEquals(1.0, analysis.rSquared, 0.001)
        assertEquals(0.0, analysis.dailySigma, 0.001)
        assertEquals(100_000.0, analysis.projectedEndTotal, 0.5)
    }

    @Test
    fun `Shannon concentration index distinguishes even vs single-category spend`() {
        val even = ExpenseQuantitativeMath.categoryConcentrationIndex(listOf(10_000L, 10_000L, 10_000L, 10_000L))
        val concentrated = ExpenseQuantitativeMath.categoryConcentrationIndex(listOf(95_000L, 5_000L))
        assertEquals(0.0, even, 0.001)
        assertTrue(concentrated > 0.7)
    }
}
