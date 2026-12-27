package org.commitmentblocker.analytics

import org.commitmentblocker.analytics.TrendMath.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendMathTest {

    private val eps = 1e-9

    private fun xs(n: Int) = List(n) { it.toDouble() }

    // ------------------------------------------------------------------ moving average

    @Test
    fun `moving average is trailing with partial windows at the start`() {
        val out = TrendMath.movingAverage(listOf(10.0, 20.0, 30.0, 40.0), 3)
        assertEquals(listOf(10.0, 15.0, 20.0, 30.0), out)
    }

    @Test
    fun `moving average window of one is the identity and empty stays empty`() {
        assertEquals(listOf(5.0, 7.0), TrendMath.movingAverage(listOf(5.0, 7.0), 1))
        assertTrue(TrendMath.movingAverage(emptyList(), 3).isEmpty())
    }

    // ------------------------------------------------------------------ regression

    @Test
    fun `regression recovers an exact line`() {
        val reg = TrendMath.linearRegression(listOf(2.0, 5.0, 8.0, 11.0, 14.0))
        assertEquals(3.0, reg.slope, eps)
        assertEquals(2.0, reg.intercept, eps)
        assertEquals(1.0, reg.rSquared, eps)
        assertEquals(17.0, reg.valueAt(5.0), eps)
    }

    @Test
    fun `regression of a flat series has zero slope and a perfect fit`() {
        val reg = TrendMath.linearRegression(listOf(40.0, 40.0, 40.0, 40.0))
        assertEquals(0.0, reg.slope, eps)
        assertEquals(40.0, reg.intercept, eps)
        assertEquals(1.0, reg.rSquared, eps)
    }

    @Test
    fun `regression of noisy data has r squared strictly between 0 and 1`() {
        val reg = TrendMath.linearRegression(listOf(10.0, 30.0, 20.0, 40.0, 30.0, 50.0))
        assertTrue(reg.slope > 0.0)
        assertTrue(reg.rSquared > 0.0 && reg.rSquared < 1.0)
    }

    @Test
    fun `regression handles empty and single point input`() {
        assertEquals(0.0, TrendMath.linearRegression(emptyList()).slope, eps)
        val one = TrendMath.linearRegression(listOf(66.0))
        assertEquals(0.0, one.slope, eps)
        assertEquals(66.0, one.intercept, eps)
    }

    @Test
    fun `regression slope of a falling series is negative`() {
        assertTrue(TrendMath.linearRegression(listOf(90.0, 80.0, 70.0, 60.0)).slope < 0.0)
    }

    // ------------------------------------------------------------------ projection and summary

    @Test
    fun `projection continues the line and clamps to the allowed range`() {
        assertEquals(50.0, TrendMath.projectNext(listOf(20.0, 30.0, 40.0)), eps)
        assertEquals(100.0, TrendMath.projectNext(listOf(80.0, 90.0, 100.0)), eps)
        assertEquals(0.0, TrendMath.projectNext(listOf(20.0, 10.0, 0.0)), eps)
        assertEquals(0.0, TrendMath.projectNext(emptyList()), eps)
    }

    @Test
    fun `summary reports direction average delta and projection`() {
        val up = TrendMath.summarize(listOf(50.0, 55.0, 60.0, 65.0))
        assertEquals(Direction.UP, up.direction)
        assertEquals(5.0, up.slopePerStep, eps)
        assertEquals(57.5, up.average, eps)
        assertEquals(15.0, up.delta, eps)
        assertEquals(70.0, up.projectedNext, eps)

        assertEquals(Direction.DOWN, TrendMath.summarize(listOf(80.0, 70.0, 60.0)).direction)
        assertEquals(Direction.FLAT, TrendMath.summarize(listOf(70.0, 70.2, 69.9, 70.1)).direction)
    }

    @Test
    fun `summary of empty input is flat and safe`() {
        val s = TrendMath.summarize(emptyList())
        assertEquals(Direction.FLAT, s.direction)
        assertEquals(0.0, s.slopePerStep, eps)
    }

    // ------------------------------------------------------------------ monotone cubic

    @Test
    fun `curve passes exactly through every data point`() {
        val x = xs(6)
        val y = listOf(40.0, 55.0, 52.0, 70.0, 68.0, 82.0)
        for (i in x.indices) {
            assertEquals(y[i], TrendMath.monotoneValueAt(x, y, x[i]), 1e-9)
        }
    }

    @Test
    fun `curve never overshoots between monotone data points`() {
        val x = xs(6)
        val y = listOf(10.0, 12.0, 50.0, 52.0, 53.0, 90.0)
        val samples = TrendMath.monotoneSamples(x, y, 40)
        for (i in 0 until x.size - 1) {
            val lo = minOf(y[i], y[i + 1]) - 1e-9
            val hi = maxOf(y[i], y[i + 1]) + 1e-9
            samples.filter { it.x >= x[i] && it.x <= x[i + 1] }.forEach {
                assertTrue("overshoot at x=${it.x}: ${it.y} not in [$lo,$hi]", it.y in lo..hi)
            }
        }
    }

    @Test
    fun `curve is non decreasing for non decreasing data`() {
        val x = xs(7)
        val y = listOf(0.0, 1.0, 1.0, 5.0, 5.5, 20.0, 100.0)
        val samples = TrendMath.monotoneSamples(x, y, 25)
        for (i in 1 until samples.size) {
            assertTrue("dip at ${samples[i].x}", samples[i].y >= samples[i - 1].y - 1e-9)
        }
    }

    @Test
    fun `local extrema get a flat tangent so peaks are not exceeded`() {
        val x = xs(5)
        val y = listOf(10.0, 30.0, 90.0, 40.0, 20.0)
        val m = TrendMath.monotoneTangents(x, y)
        assertEquals(0.0, m[2], eps)
        val samples = TrendMath.monotoneSamples(x, y, 30)
        assertTrue(samples.maxOf { it.y } <= 90.0 + 1e-9)
        assertTrue(samples.minOf { it.y } >= 10.0 - 1e-9)
    }

    @Test
    fun `flat spans stay perfectly flat`() {
        val x = xs(4)
        val y = listOf(20.0, 60.0, 60.0, 90.0)
        val samples = TrendMath.monotoneSamples(x, y, 10)
        samples.filter { it.x >= 1.0 && it.x <= 2.0 }.forEach { assertEquals(60.0, it.y, 1e-9) }
    }

    @Test
    fun `a straight line is reproduced exactly`() {
        val x = xs(5)
        val y = listOf(10.0, 20.0, 30.0, 40.0, 50.0)
        TrendMath.monotoneSamples(x, y, 7).forEach { assertEquals(10.0 + 10.0 * it.x, it.y, 1e-9) }
    }

    @Test
    fun `tangent limiter keeps the Fritsch Carlson bound`() {
        val x = xs(3)
        val y = listOf(0.0, 1.0, 100.0)
        val m = TrendMath.monotoneTangents(x, y)
        val d0 = 1.0
        val d1 = 99.0
        // alpha^2 + beta^2 <= 9 on each span
        val a0 = m[0] / d0
        val b0 = m[1] / d0
        assertTrue(a0 * a0 + b0 * b0 <= 9.0 + 1e-9)
        val a1 = m[1] / d1
        val b1 = m[2] / d1
        assertTrue(a1 * a1 + b1 * b1 <= 9.0 + 1e-9)
    }

    @Test
    fun `bezier control points match the hermite curve at the midpoint`() {
        val x = xs(4)
        val y = listOf(30.0, 45.0, 44.0, 70.0)
        val segs = TrendMath.monotoneBezier(x, y)
        assertEquals(3, segs.size)
        for (i in segs.indices) {
            val p0 = TrendMath.Point(x[i], y[i])
            val s = segs[i]
            // De Casteljau at t = 0.5 for a cubic Bézier.
            val bx = (p0.x + 3 * s.c1.x + 3 * s.c2.x + s.end.x) / 8.0
            val by = (p0.y + 3 * s.c1.y + 3 * s.c2.y + s.end.y) / 8.0
            assertEquals(TrendMath.monotoneValueAt(x, y, bx), by, 1e-9)
            assertEquals(x[i + 1], s.end.x, eps)
            assertEquals(y[i + 1], s.end.y, eps)
        }
    }

    @Test
    fun `degenerate inputs are safe`() {
        assertTrue(TrendMath.monotoneBezier(listOf(0.0), listOf(5.0)).isEmpty())
        assertTrue(TrendMath.monotoneSamples(emptyList(), emptyList()).isEmpty())
        assertEquals(1, TrendMath.monotoneSamples(listOf(0.0), listOf(5.0)).size)
        assertEquals(5.0, TrendMath.monotoneValueAt(listOf(0.0), listOf(5.0), 3.0), eps)
        assertEquals(0.0, TrendMath.monotoneValueAt(emptyList(), emptyList(), 3.0), eps)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non increasing x is rejected`() {
        TrendMath.monotoneTangents(listOf(0.0, 1.0, 1.0), listOf(1.0, 2.0, 3.0))
    }

    @Test
    fun `two points give a straight segment`() {
        val samples = TrendMath.monotoneSamples(listOf(0.0, 1.0), listOf(10.0, 30.0), 4)
        assertEquals(5, samples.size)
        assertEquals(20.0, samples[2].y, 1e-9)
    }

    // ------------------------------------------------------------------ display helpers

    @Test
    fun `padded range widens a flat series to the minimum span and pads it`() {
        val (lo, hi) = TrendMath.paddedRange(listOf(70.0, 70.0, 70.0), minSpan = 12.0, padFraction = 0.25)
        assertEquals(70.0 - 6.0 - 3.0, lo, eps)
        assertEquals(70.0 + 6.0 + 3.0, hi, eps)
    }

    @Test
    fun `padded range keeps a wide series and pads by the fraction`() {
        val (lo, hi) = TrendMath.paddedRange(listOf(20.0, 80.0), minSpan = 12.0, padFraction = 0.1)
        assertEquals(14.0, lo, eps)
        assertEquals(86.0, hi, eps)
    }

    @Test
    fun `padded range stays inside floor and ceiling and preserves the span`() {
        val (lo, hi) = TrendMath.paddedRange(listOf(2.0, 4.0), minSpan = 20.0, padFraction = 0.0, floor = 0.0, ceiling = 100.0)
        assertEquals(0.0, lo, eps)
        assertEquals(20.0, hi, eps)
        val (lo2, hi2) = TrendMath.paddedRange(listOf(97.0, 99.0), minSpan = 20.0, padFraction = 0.0, floor = 0.0, ceiling = 100.0)
        assertEquals(80.0, lo2, eps)
        assertEquals(100.0, hi2, eps)
    }

    @Test
    fun `normalize maps into 0 to 1 and clamps`() {
        assertEquals(0.5, TrendMath.normalize(50.0, 0.0, 100.0), eps)
        assertEquals(0.0, TrendMath.normalize(-5.0, 0.0, 100.0), eps)
        assertEquals(1.0, TrendMath.normalize(500.0, 0.0, 100.0), eps)
        assertEquals(0.0, TrendMath.normalize(5.0, 3.0, 3.0), eps)
    }
}
