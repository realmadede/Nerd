package org.commitmentblocker.analytics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Dependency-free numerical helpers behind the widget's charts:
 *
 * - **Monotone cubic interpolation** (Fritsch–Carlson): a smooth curve through every data point that never
 *   overshoots between them, so a score of 72 → 75 never dips to 70 on the way. Exposed both as Hermite
 *   samples and as cubic-Bézier control points ready for `Path.cubicTo`.
 * - **Least-squares regression**, trailing **moving average**, next-step **projection**, a padded display range
 *   and a one-call [summarize] that turns a series into a trend readout.
 *
 * Everything is pure (no Android) so it is unit-tested on the JVM.
 */
object TrendMath {

    data class Point(val x: Double, val y: Double)

    /** One cubic-Bézier span of a smoothed curve: from the previous point through [c1], [c2] to [end]. */
    data class BezierSegment(val c1: Point, val c2: Point, val end: Point)

    data class Regression(val slope: Double, val intercept: Double, val rSquared: Double) {
        fun valueAt(x: Double): Double = intercept + slope * x
    }

    enum class Direction { UP, FLAT, DOWN }

    data class TrendSummary(
        /** Least-squares change per step (per day for the widget). */
        val slopePerStep: Double,
        /** Mean of the whole series. */
        val average: Double,
        /** Last value minus first value. */
        val delta: Double,
        val direction: Direction,
        /** The regression line extended one step past the last point, clamped to the allowed range. */
        val projectedNext: Double,
        /** Goodness of the linear fit, 0..1 (1 = perfectly linear). */
        val rSquared: Double
    )

    // ------------------------------------------------------------------ smoothing

    /** Trailing moving average; the first `window - 1` entries average over the points available so far. */
    fun movingAverage(values: List<Double>, window: Int): List<Double> {
        require(window >= 1) { "window must be >= 1" }
        if (values.isEmpty()) return emptyList()
        val out = ArrayList<Double>(values.size)
        var running = 0.0
        for (i in values.indices) {
            running += values[i]
            if (i >= window) running -= values[i - window]
            val count = min(i + 1, window)
            out.add(running / count)
        }
        return out
    }

    // ------------------------------------------------------------------ regression

    /** Ordinary least squares over x = 0, 1, 2 … n-1. Fewer than two points give a flat line. */
    fun linearRegression(values: List<Double>): Regression {
        val n = values.size
        if (n == 0) return Regression(0.0, 0.0, 0.0)
        if (n == 1) return Regression(0.0, values[0], 0.0)
        val xMean = (n - 1) / 2.0
        val yMean = values.average()
        var sxx = 0.0
        var sxy = 0.0
        var syy = 0.0
        for (i in 0 until n) {
            val dx = i - xMean
            val dy = values[i] - yMean
            sxx += dx * dx
            sxy += dx * dy
            syy += dy * dy
        }
        val slope = sxy / sxx
        val intercept = yMean - slope * xMean
        // A perfectly flat series is fitted perfectly by a flat line.
        val r2 = if (syy == 0.0) 1.0 else (sxy * sxy) / (sxx * syy)
        return Regression(slope, intercept, r2.coerceIn(0.0, 1.0))
    }

    /** The regression line evaluated [stepsAhead] points after the last one, clamped to [[minValue], [maxValue]]. */
    fun projectNext(values: List<Double>, stepsAhead: Int = 1, minValue: Double = 0.0, maxValue: Double = 100.0): Double {
        if (values.isEmpty()) return minValue
        val reg = linearRegression(values)
        return reg.valueAt((values.size - 1 + stepsAhead).toDouble()).coerceIn(minValue, maxValue)
    }

    /**
     * Summary of a series: slope, average, delta, direction and a one-step projection.
     * A slope within ±[flatThreshold] per step counts as [Direction.FLAT].
     */
    fun summarize(
        values: List<Double>,
        flatThreshold: Double = 0.5,
        minValue: Double = 0.0,
        maxValue: Double = 100.0
    ): TrendSummary {
        if (values.isEmpty()) return TrendSummary(0.0, 0.0, 0.0, Direction.FLAT, minValue, 0.0)
        val reg = linearRegression(values)
        val direction = when {
            reg.slope > flatThreshold -> Direction.UP
            reg.slope < -flatThreshold -> Direction.DOWN
            else -> Direction.FLAT
        }
        return TrendSummary(
            slopePerStep = reg.slope,
            average = values.average(),
            delta = values.last() - values.first(),
            direction = direction,
            projectedNext = projectNext(values, 1, minValue, maxValue),
            rSquared = reg.rSquared
        )
    }

    // ------------------------------------------------------------------ monotone cubic interpolation

    /**
     * Fritsch–Carlson tangents (dy/dx at every point). Interior tangents are the average of the adjacent secant
     * slopes, zeroed at local extrema and clamped so that the curve stays monotone on every span.
     * [xs] must be strictly increasing.
     */
    fun monotoneTangents(xs: List<Double>, ys: List<Double>): DoubleArray {
        require(xs.size == ys.size) { "xs and ys must have the same length" }
        val n = xs.size
        val m = DoubleArray(n)
        if (n < 2) return m
        val d = DoubleArray(n - 1)
        for (k in 0 until n - 1) {
            val dx = xs[k + 1] - xs[k]
            require(dx > 0.0) { "xs must be strictly increasing" }
            d[k] = (ys[k + 1] - ys[k]) / dx
        }
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (k in 1 until n - 1) {
            m[k] = if (d[k - 1] * d[k] <= 0.0) 0.0 else (d[k - 1] + d[k]) / 2.0
        }
        for (k in 0 until n - 1) {
            if (d[k] == 0.0) {
                m[k] = 0.0
                m[k + 1] = 0.0
            } else {
                val a = m[k] / d[k]
                val b = m[k + 1] / d[k]
                val s = a * a + b * b
                if (s > 9.0) {
                    val t = 3.0 / sqrt(s)
                    m[k] = t * a * d[k]
                    m[k + 1] = t * b * d[k]
                }
            }
        }
        return m
    }

    /** Bézier control points for each span (n points → n-1 segments), the exact equivalent of the Hermite curve. */
    fun monotoneBezier(xs: List<Double>, ys: List<Double>): List<BezierSegment> {
        val n = xs.size
        if (n < 2) return emptyList()
        val m = monotoneTangents(xs, ys)
        return (0 until n - 1).map { i ->
            val h = xs[i + 1] - xs[i]
            BezierSegment(
                c1 = Point(xs[i] + h / 3.0, ys[i] + m[i] * h / 3.0),
                c2 = Point(xs[i + 1] - h / 3.0, ys[i + 1] - m[i + 1] * h / 3.0),
                end = Point(xs[i + 1], ys[i + 1])
            )
        }
    }

    /** Evaluates the monotone cubic Hermite curve at [x] (clamped to the data range). */
    fun monotoneValueAt(xs: List<Double>, ys: List<Double>, x: Double): Double {
        val n = xs.size
        if (n == 0) return 0.0
        if (n == 1) return ys[0]
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        val m = monotoneTangents(xs, ys)
        var i = 0
        while (i < n - 2 && x > xs[i + 1]) i++
        val h = xs[i + 1] - xs[i]
        val t = (x - xs[i]) / h
        val t2 = t * t
        val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * ys[i] +
            (t3 - 2 * t2 + t) * h * m[i] +
            (-2 * t3 + 3 * t2) * ys[i + 1] +
            (t3 - t2) * h * m[i + 1]
    }

    /** [perSegment] evenly spaced samples of the curve per span (plus the final point), for polyline renderers. */
    fun monotoneSamples(xs: List<Double>, ys: List<Double>, perSegment: Int = 8): List<Point> {
        require(perSegment >= 1) { "perSegment must be >= 1" }
        val n = xs.size
        if (n == 0) return emptyList()
        if (n == 1) return listOf(Point(xs[0], ys[0]))
        val out = ArrayList<Point>((n - 1) * perSegment + 1)
        for (i in 0 until n - 1) {
            for (s in 0 until perSegment) {
                val x = xs[i] + (xs[i + 1] - xs[i]) * s / perSegment
                out.add(Point(x, monotoneValueAt(xs, ys, x)))
            }
        }
        out.add(Point(xs.last(), ys.last()))
        return out
    }

    // ------------------------------------------------------------------ display helpers

    /**
     * A display range for plotting: the data's min/max widened to at least [minSpan] (centred) and padded by
     * [padFraction] of the span on both sides, then kept inside [[floor], [ceiling]] when given.
     * Stops a nearly-flat series from being magnified into a dramatic zig-zag.
     */
    fun paddedRange(
        values: List<Double>,
        minSpan: Double = 12.0,
        padFraction: Double = 0.15,
        floor: Double? = null,
        ceiling: Double? = null
    ): Pair<Double, Double> {
        if (values.isEmpty()) return (floor ?: 0.0) to (ceiling ?: (floor ?: 0.0) + minSpan)
        var lo = values.min()
        var hi = values.max()
        if (hi - lo < minSpan) {
            val mid = (hi + lo) / 2.0
            lo = mid - minSpan / 2.0
            hi = mid + minSpan / 2.0
        }
        val pad = (hi - lo) * padFraction
        lo -= pad
        hi += pad
        if (floor != null && lo < floor) {
            hi += floor - lo
            lo = floor
        }
        if (ceiling != null && hi > ceiling) {
            lo -= hi - ceiling
            hi = ceiling
            if (floor != null) lo = max(lo, floor)
        }
        return lo to hi
    }

    /** Maps [value] from [[lo], [hi]] onto 0..1 (0 for a degenerate range), clamped. */
    fun normalize(value: Double, lo: Double, hi: Double): Double {
        val span = hi - lo
        if (abs(span) < 1e-9) return 0.0
        return ((value - lo) / span).coerceIn(0.0, 1.0)
    }
}
