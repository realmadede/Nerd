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
}
