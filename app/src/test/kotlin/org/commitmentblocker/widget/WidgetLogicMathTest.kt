package org.commitmentblocker.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetLogicMathTest {

    @Test
    fun `countdown base returns elapsedRealtime plus remaining ms when active and in future`() {
        val base = WidgetLogicMath.computeCountdownBaseElapsedMs(
            focusActive = true,
            focusEndWallMs = 1_000_000L + 25 * 60_000L,
            nowWallMs = 1_000_000L,
            nowElapsedMs = 500_000L
        )
        assertEquals(500_000L + 25 * 60_000L, base)
    }

    @Test
    fun `countdown base returns null when inactive, stopwatch, or expired`() {
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = false,
                focusEndWallMs = 2_000_000L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = true,
                focusEndWallMs = 0L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
        assertNull(
            WidgetLogicMath.computeCountdownBaseElapsedMs(
                focusActive = true,
                focusEndWallMs = 999_000L,
                nowWallMs = 1_000_000L,
                nowElapsedMs = 500_000L
            )
        )
    }

    @Test
    fun `extractActiveDaysForMonth filters strictly to requested month and valid days`() {
        val dates = listOf(
            "2026-12-01",
            "2026-12-01", // duplicate
            "2026-12-15",
            "2026-12-31",
            "2026-12-32", // invalid day
            "2026-11-20", // previous month
            "2027-12-05", // different year
            "invalid"
        )
        val active = WidgetLogicMath.extractActiveDaysForMonth(dates, year = 2026, month = 12)
        assertEquals(setOf(1, 15, 31), active)
    }

    @Test
    fun `extractActiveDaysForMonth respects non-leap February length`() {
        val dates = listOf("2026-02-28", "2026-02-29")
        assertEquals(setOf(28), WidgetLogicMath.extractActiveDaysForMonth(dates, year = 2026, month = 2))
        val leapDates = listOf("2028-02-28", "2028-02-29")
        assertEquals(setOf(28, 29), WidgetLogicMath.extractActiveDaysForMonth(leapDates, year = 2028, month = 2))
    }
}
