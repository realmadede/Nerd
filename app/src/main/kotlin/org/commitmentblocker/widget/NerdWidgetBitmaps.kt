package org.commitmentblocker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.commitmentblocker.R
import org.commitmentblocker.analytics.TrendMath
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * High-DPI Canvas renderers for the Nerd Home Screen widget:
 * - Premium Discipline Score ring (sweep-gradient arc, soft glow, ticks)
 * - Ticked ruler commitment progress meter (precision-instrument style)
 * - Smooth gradient-fill score sparkline (monotone cubic spline)
 * - Analysis chart: score trend + moving average + least-squares regression + next-day projection
 * - Focus bars: 7 days with a goal line, today highlighted
 *
 * Colors match the app's X Lights-Out palette (`nerd_accent` family, `nerd_border`, `nerd_text_*`,
 * `nerd_success`, `nerd_danger`); glows and fills are alpha variants of the same hues.
 * All curve math lives in [TrendMath] (JVM-tested); this file only draws.
 */
object NerdWidgetBitmaps {

    private val COLOR_ACCENT = 0xFF1D9BF0.toInt()
    private val COLOR_ACCENT_LIGHT = 0xFF38AEFF.toInt()
    private val COLOR_ACCENT_DEEP = 0xFF1682CC.toInt()
    private const val COLOR_ACCENT_GLOW = 0x661D9BF0
    private const val COLOR_ACCENT_FILL_TOP = 0x661D9BF0
    private const val COLOR_ACCENT_FILL_BOTTOM = 0x001D9BF0
    private val COLOR_TRACK = 0xFF2F3336.toInt()
    private val COLOR_RING_TRACK = 0xFF383C42.toInt()
    private val COLOR_RING_FILL = 0xFF0A0C0F.toInt()
    private const val COLOR_GRID = 0x552F3336
    private const val COLOR_TICK_MINOR = 0x3371767B
    private const val COLOR_TICK_MAJOR = 0x7771767B
    private val COLOR_BAR_IDLE = 0xFF3A4046.toInt()
    private val COLOR_TEXT_PRIMARY = 0xFFE7E9EA.toInt()
    private val COLOR_TEXT_SECONDARY = 0xFF71767B.toInt()
    private val COLOR_SUCCESS = 0xFF00BA7C.toInt()
    private val COLOR_DANGER = 0xFFF4212E.toInt()

    private fun dpToPx(context: Context, dp: Float): Float =
        dp * context.resources.displayMetrics.density

    private fun barlowBold(context: Context): Typeface =
        runCatching { ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD

    private fun jakartaSemibold(context: Context): Typeface =
        runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_semibold) }.getOrNull()
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun stroke(color: Int, widthPx: Float, cap: Paint.Cap = Paint.Cap.ROUND) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = widthPx
        strokeCap = cap
        strokeJoin = Paint.Join.ROUND
    }

    private fun text(color: Int, sizePx: Float, face: Typeface, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = sizePx
            typeface = face
            textAlign = align
        }

    /**
     * Circular Discipline Score ring: deep OLED medallion, a sweep-gradient arc with round caps and a soft blue
     * glow, a glowing end knob and (on rings of ~60dp and up) a ring of fine ticks plus the "SCORE" caption.
     */
    fun renderScoreRing(
        context: Context,
        score: Int,
        sizeDp: Float = 62f,
        showLabel: Boolean = true
    ): Bitmap {
        val sizePx = dpToPx(context, sizeDp).toInt().coerceAtLeast(88)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = sizePx / 2f
        val cy = sizePx / 2f

        val strokePx = dpToPx(context, 4.4f).coerceAtMost(sizePx * 0.09f)
        val pad = strokePx * 1.6f + dpToPx(context, 1f)
        val oval = RectF(pad, pad, sizePx - pad, sizePx - pad)
        val radius = oval.width() / 2f

        // Deep OLED medallion so the track and arc pop.
        canvas.drawOval(oval, fill(COLOR_RING_FILL))
        canvas.drawOval(oval, stroke(COLOR_RING_TRACK, strokePx))

        // Fine tick ring inside the track (large rings only; on a small ring it would just be noise).
        if (showLabel) {
            val tickCount = 60
            val outer = radius - strokePx * 0.5f - dpToPx(context, 2.2f)
            val minor = stroke(COLOR_TICK_MINOR, dpToPx(context, 0.8f))
            val major = stroke(COLOR_TICK_MAJOR, dpToPx(context, 1f))
            for (i in 0 until tickCount) {
                val isMajor = i % 5 == 0
                val len = dpToPx(context, if (isMajor) 3.2f else 1.8f)
                val angle = Math.toRadians(i * 360.0 / tickCount - 90.0)
                val ca = cos(angle).toFloat()
                val sa = sin(angle).toFloat()
                canvas.drawLine(
                    cx + ca * outer, cy + sa * outer,
                    cx + ca * (outer - len), cy + sa * (outer - len),
                    if (isMajor) major else minor
                )
            }
        }

        val clamped = score.coerceIn(0, 100)
        val fraction = clamped / 100f
        val sweep = fraction * 360f
        if (sweep > 0f) {
            // Soft glow underneath (software Canvas, so BlurMaskFilter is honoured).
            val glow = stroke(COLOR_ACCENT_GLOW, strokePx * 1.25f).apply {
                maskFilter = BlurMaskFilter(strokePx * 0.9f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawArc(oval, -90f, sweep, false, glow)

            // Sweep gradient rotated so 0 sits at 12 o'clock; it ends exactly where the arc ends.
            val f = fraction.coerceAtLeast(0.02f)
            val gradient = SweepGradient(
                cx, cy,
                intArrayOf(COLOR_ACCENT_DEEP, COLOR_ACCENT, COLOR_ACCENT_LIGHT),
                floatArrayOf(0f, f * 0.6f, f)
            )
            gradient.setLocalMatrix(Matrix().apply { setRotate(-90f, cx, cy) })
            val arc = stroke(COLOR_ACCENT, strokePx).apply { shader = gradient }
            canvas.drawArc(oval, -90f, sweep, false, arc)

            // Glowing knob at the arc's tip.
            if (clamped < 100) {
                val angle = Math.toRadians(-90.0 + sweep)
                val kx = cx + radius * cos(angle).toFloat()
                val ky = cy + radius * sin(angle).toFloat()
                canvas.drawCircle(kx, ky, strokePx * 0.75f, fill(0x40FFFFFF))
                canvas.drawCircle(kx, ky, strokePx * 0.32f, fill(Color.WHITE))
            }
        }

        // Bold Barlow Condensed score centred in the ring (optionally with a micro "SCORE" caption).
        val numeral = text(
            COLOR_TEXT_PRIMARY,
            sizePx * if (showLabel) 0.34f else 0.42f,
            barlowBold(context),
            Paint.Align.CENTER
        )
        val fm = numeral.fontMetrics
        val centerY = if (showLabel) sizePx * 0.44f else sizePx * 0.5f
        canvas.drawText(clamped.toString(), cx, centerY - ((fm.ascent + fm.descent) / 2f), numeral)

        if (showLabel) {
            val caption = text(COLOR_TEXT_SECONDARY, sizePx * 0.10f, jakartaSemibold(context), Paint.Align.CENTER)
            canvas.drawText("SCORE", cx, sizePx * 0.675f, caption)
        }

        return bitmap
    }

    /**
     * Precision ticked-ruler progress meter: smoked track bar + electric-blue fill +
     * crisp white indicator needle + ruler ticks underneath.
     *
     * Rendered at [widthDp] and shown with `fitXY`; callers pick a width close to the widget's real
     * width so the horizontal stretch stays imperceptible.
     */
    fun renderTickedProgressMeter(
        context: Context,
        progress: Float,
        widthDp: Float = 300f,
        heightDp: Float = 20f
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(160)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(16)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // All vertical measurements are designed for a 20dp-tall bitmap and scale with [heightDp].
        val v = (heightDp / 20f).coerceIn(0.5f, 2f)
        val padH = dpToPx(context, 4f)
        val barTop = dpToPx(context, 2f * v)
        val barH = dpToPx(context, 6.5f * v)
        val barRect = RectF(padH, barTop, w - padH, barTop + barH)
        val barRadius = barH / 2f

        // Smoked track bar
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_TRACK
        }
        canvas.drawRoundRect(barRect, barRadius, barRadius, trackPaint)

        val p = progress.coerceIn(0f, 1f)
        val trackW = (barRect.width()).coerceAtLeast(1f)
        val markerX = barRect.left + trackW * p

        // Electric-blue fill
        if (p > 0.01f) {
            val fillRect = RectF(barRect.left, barTop, markerX.coerceAtLeast(barRect.left + barH), barTop + barH)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    fillRect.left, barTop, fillRect.right, barTop,
                    COLOR_ACCENT, COLOR_ACCENT_LIGHT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(fillRect, barRadius, barRadius, fillPaint)
        }

        // Crisp white vertical indicator needle
        val needleW = dpToPx(context, 2.4f)
        val needleRect = RectF(
            (markerX - needleW / 2f).coerceIn(barRect.left, barRect.right - needleW),
            barTop - dpToPx(context, 1.2f * v),
            (markerX + needleW / 2f).coerceIn(barRect.left + needleW, barRect.right),
            barTop + barH + dpToPx(context, 1.2f * v)
        )
        canvas.drawRoundRect(
            needleRect,
            needleW / 2f,
            needleW / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )

        // Subtle ruler ticks underneath the bar
        val tickCount = 30
        val tickTop = barTop + barH + dpToPx(context, 3.5f * v)
        val minorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TICK_MINOR
            strokeWidth = dpToPx(context, 0.9f)
            strokeCap = Paint.Cap.ROUND
        }
        val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TICK_MAJOR
            strokeWidth = dpToPx(context, 1.1f)
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0..tickCount) {
            val tx = barRect.left + (trackW * i / tickCount.toFloat())
            val isMajor = i % 5 == 0
            val tickLen = dpToPx(context, (if (isMajor) 5.5f else 3.2f) * v)
            canvas.drawLine(tx, tickTop, tx, tickTop + tickLen, if (isMajor) majorPaint else minorPaint)
        }

        return bitmap
    }

    // ====================================================================== charts

    /** Glowing end-of-line marker used by the sparkline and the analysis chart. */
    private fun drawEndPoint(canvas: Canvas, context: Context, x: Float, y: Float) {
        canvas.drawCircle(x, y, dpToPx(context, 5.5f), fill(0x401D9BF0))
        canvas.drawCircle(x, y, dpToPx(context, 3.1f), fill(COLOR_ACCENT_LIGHT))
        canvas.drawCircle(x, y, dpToPx(context, 1.3f), fill(Color.WHITE))
    }

    /** Builds a smooth monotone-cubic path through the points (screen coordinates in, path out). */
    private fun smoothPath(
        xs: List<Double>,
        ys: List<Double>,
        mapX: (Double) -> Float,
        mapY: (Double) -> Float
    ): Path {
        val path = Path()
        if (xs.isEmpty()) return path
        path.moveTo(mapX(xs[0]), mapY(ys[0]))
        if (xs.size == 1) return path
        for (seg in TrendMath.monotoneBezier(xs, ys)) {
            path.cubicTo(
                mapX(seg.c1.x), mapY(seg.c1.y),
                mapX(seg.c2.x), mapY(seg.c2.y),
                mapX(seg.end.x), mapY(seg.end.y)
            )
        }
        return path
    }

    /** Dashed baseline + caption shown until there are at least two days of score history. */
    private fun drawTrendPlaceholder(
        canvas: Canvas,
        context: Context,
        w: Int,
        h: Int,
        caption: String,
        sizeDp: Float
    ) {
        val y = h * 0.62f
        val dashed = stroke(COLOR_TRACK, dpToPx(context, 1.4f)).apply {
            pathEffect = DashPathEffect(floatArrayOf(dpToPx(context, 3f), dpToPx(context, 4f)), 0f)
        }
        val path = Path().apply {
            moveTo(dpToPx(context, 6f), y)
            cubicTo(w * 0.35f, y - h * 0.18f, w * 0.6f, y + h * 0.12f, w - dpToPx(context, 6f), y - h * 0.14f)
        }
        canvas.drawPath(path, dashed)
        val label = text(COLOR_TEXT_SECONDARY, dpToPx(context, sizeDp), jakartaSemibold(context), Paint.Align.CENTER)
        canvas.drawText(caption, w / 2f, h * 0.34f, label)
    }

    /**
     * Compact 7-day score sparkline: monotone-cubic line with a gradient area and a glowing end point.
     * The vertical range adapts to the data (never magnifying a nearly flat series) so the shape is honest.
     * Render at the exact size the layout gives the ImageView (no stretching).
     */
    fun renderSparkline(
        context: Context,
        scores: List<Int>,
        widthDp: Float,
        heightDp: Float,
        placeholder: String
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(48)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (!WidgetLogicMath.hasTrend(scores)) {
            drawTrendPlaceholder(canvas, context, w, h, placeholder, 9f)
            return bitmap
        }

        val ys = scores.map { it.toDouble() }
        val xs = List(ys.size) { it.toDouble() }
        val (lo, hi) = TrendMath.paddedRange(ys, minSpan = 16.0, padFraction = 0.18, floor = 0.0, ceiling = 100.0)

        val left = dpToPx(context, 6f)
        val right = w - dpToPx(context, 6f)
        val top = dpToPx(context, 6f)
        val bottom = h - dpToPx(context, 5f)
        val lastIndex = (xs.size - 1).toDouble()
        val mapX: (Double) -> Float = { x -> left + (right - left) * (x / lastIndex).toFloat() }
        val mapY: (Double) -> Float = { y -> bottom - (bottom - top) * TrendMath.normalize(y, lo, hi).toFloat() }

        // Faint mid guide.
        val guide = stroke(COLOR_GRID, dpToPx(context, 1f), Paint.Cap.BUTT)
        canvas.drawLine(left, (top + bottom) / 2f, right, (top + bottom) / 2f, guide)

        val line = smoothPath(xs, ys, mapX, mapY)
        val area = Path(line).apply {
            lineTo(mapX(lastIndex), h.toFloat())
            lineTo(mapX(0.0), h.toFloat())
            close()
        }
        canvas.drawPath(
            area,
            fill(COLOR_ACCENT).apply {
                shader = LinearGradient(0f, top, 0f, h.toFloat(), COLOR_ACCENT_FILL_TOP, COLOR_ACCENT_FILL_BOTTOM, Shader.TileMode.CLAMP)
            }
        )
        canvas.drawPath(
            line,
            stroke(COLOR_ACCENT, dpToPx(context, 1.9f)).apply {
                shader = LinearGradient(left, 0f, right, 0f, 0x991D9BF0.toInt(), COLOR_ACCENT_LIGHT, Shader.TileMode.CLAMP)
            }
        )

        // Data dots (fine) and the glowing tip.
        val dot = fill(0xCC38AEFF.toInt())
        for (i in 0 until xs.size - 1) {
            canvas.drawCircle(mapX(xs[i]), mapY(ys[i]), dpToPx(context, 1.3f), dot)
        }
        drawEndPoint(canvas, context, mapX(lastIndex), mapY(ys.last()))
        return bitmap
    }

    /**
     * Analysis panel chart: the score series (smooth line + area), its 3-day moving average (thin grey), the
     * least-squares regression line (dashed, extended one day) with a hollow marker at tomorrow's projection,
     * labelled gridlines, and a headline readout ([headline] = slope per day, [subline] = the rest).
     */
    fun renderAnalysisChart(
        context: Context,
        scores: List<Int>,
        widthDp: Float,
        heightDp: Float,
        headline: String,
        subline: String,
        direction: TrendMath.Direction,
        placeholder: String
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(120)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(60)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (!WidgetLogicMath.hasTrend(scores)) {
            drawTrendPlaceholder(canvas, context, w, h, placeholder, 10f)
            return bitmap
        }

        val ys = scores.map { it.toDouble() }
        val n = ys.size
        val xs = List(n) { it.toDouble() }
        val (lo, hi) = TrendMath.paddedRange(ys, minSpan = 20.0, padFraction = 0.12, floor = 0.0, ceiling = 100.0)

        val gutter = dpToPx(context, 20f)
        val left = dpToPx(context, 3f)
        val right = w - gutter
        val top = dpToPx(context, 17f)
        val bottom = h - dpToPx(context, 5f)
        // x domain 0..n: the extra step on the right is tomorrow's projection.
        val mapX: (Double) -> Float = { x -> left + (right - left) * (x / n.toDouble()).toFloat() }
        val mapY: (Double) -> Float = { y -> bottom - (bottom - top) * TrendMath.normalize(y, lo, hi).toFloat() }

        // Headline readout.
        val tint = when (direction) {
            TrendMath.Direction.UP -> COLOR_SUCCESS
            TrendMath.Direction.DOWN -> COLOR_DANGER
            TrendMath.Direction.FLAT -> COLOR_TEXT_SECONDARY
        }
        val headlinePaint = text(tint, dpToPx(context, 12f), barlowBold(context))
        val headlineBaseline = dpToPx(context, 11f)
        canvas.drawText(headline, left, headlineBaseline, headlinePaint)
        val subPaint = text(COLOR_TEXT_SECONDARY, dpToPx(context, 8.5f), jakartaSemibold(context))
        canvas.drawText(subline, left + headlinePaint.measureText(headline) + dpToPx(context, 5f), headlineBaseline, subPaint)

        // Gridlines with axis labels (top / middle / bottom of the padded range).
        val grid = stroke(COLOR_GRID, dpToPx(context, 1f), Paint.Cap.BUTT)
        val axis = text(COLOR_TEXT_SECONDARY, dpToPx(context, 8.5f), barlowBold(context), Paint.Align.RIGHT)
        val levels = doubleArrayOf(hi, (hi + lo) / 2.0, lo)
        for (level in levels) {
            val y = mapY(level)
            canvas.drawLine(left, y, right + dpToPx(context, 2f), y, grid)
            canvas.drawText(Math.round(level).toInt().toString(), w - dpToPx(context, 2f), y + dpToPx(context, 3f), axis)
        }

        // Area + score line.
        val line = smoothPath(xs, ys, mapX, mapY)
        val lastX = mapX((n - 1).toDouble())
        val area = Path(line).apply {
            lineTo(lastX, bottom)
            lineTo(mapX(0.0), bottom)
            close()
        }
        canvas.drawPath(
            area,
            fill(COLOR_ACCENT).apply {
                shader = LinearGradient(0f, top, 0f, bottom, COLOR_ACCENT_FILL_TOP, COLOR_ACCENT_FILL_BOTTOM, Shader.TileMode.CLAMP)
            }
        )

        // 3-day moving average (thin, quiet).
        val avg = TrendMath.movingAverage(ys, 3)
        canvas.drawPath(
            smoothPath(xs, avg, mapX, mapY),
            stroke(0x9971767B.toInt(), dpToPx(context, 1.1f))
        )

        // Least-squares regression, extended one step to tomorrow.
        val reg = TrendMath.linearRegression(ys)
        val regY0 = reg.valueAt(0.0).coerceIn(lo, hi)
        val regY1 = reg.valueAt(n.toDouble()).coerceIn(lo, hi)
        val dashed = stroke(0xB338AEFF.toInt(), dpToPx(context, 1.1f)).apply {
            pathEffect = DashPathEffect(floatArrayOf(dpToPx(context, 3.5f), dpToPx(context, 3f)), 0f)
        }
        canvas.drawLine(mapX(0.0), mapY(regY0), mapX(n.toDouble()), mapY(regY1), dashed)

        canvas.drawPath(
            line,
            stroke(COLOR_ACCENT, dpToPx(context, 2.1f)).apply {
                shader = LinearGradient(left, 0f, lastX, 0f, 0x991D9BF0.toInt(), COLOR_ACCENT_LIGHT, Shader.TileMode.CLAMP)
            }
        )

        // Hollow projection marker for tomorrow.
        val projected = TrendMath.projectNext(ys).coerceIn(lo, hi)
        canvas.drawCircle(mapX(n.toDouble()), mapY(projected), dpToPx(context, 2.7f), fill(COLOR_RING_FILL))
        canvas.drawCircle(mapX(n.toDouble()), mapY(projected), dpToPx(context, 2.7f), stroke(COLOR_ACCENT_LIGHT, dpToPx(context, 1.2f)))

        drawEndPoint(canvas, context, lastX, mapY(ys.last()))
        return bitmap
    }

    /**
     * Seven focus-minute bars (oldest → today) with a dashed goal line. Today is the bright gradient bar; past
     * days that reached the goal are solid blue, the rest are quiet grey. [headline] sits top-left.
     */
    fun renderFocusBars(
        context: Context,
        minutes: List<Int>,
        dayLabels: List<String>,
        goalMinutes: Int,
        widthDp: Float,
        heightDp: Float,
        headline: String,
        goalLabel: String
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(96)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(60)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val headlinePaint = text(COLOR_TEXT_SECONDARY, dpToPx(context, 8.5f), jakartaSemibold(context))
        canvas.drawText(headline, dpToPx(context, 2f), dpToPx(context, 9.5f), headlinePaint)

        val n = minutes.size
        if (n == 0) return bitmap

        val gutter = dpToPx(context, 17f)
        val left = dpToPx(context, 2f)
        val right = w - gutter
        val top = dpToPx(context, 14f)
        val bottom = h - dpToPx(context, 11f)
        val slot = (right - left) / n
        val barWidth = slot * 0.56f
        val yMax = max(goalMinutes * 1.25, (minutes.maxOrNull() ?: 0).toDouble()).coerceAtLeast(1.0)
        fun yFor(value: Double): Float = bottom - (bottom - top) * (value / yMax).toFloat()

        // Goal line + label.
        val goalY = yFor(goalMinutes.toDouble())
        val dashed = stroke(0x8871767B.toInt(), dpToPx(context, 1f), Paint.Cap.BUTT).apply {
            pathEffect = DashPathEffect(floatArrayOf(dpToPx(context, 3f), dpToPx(context, 3f)), 0f)
        }
        canvas.drawLine(left, goalY, right + dpToPx(context, 2f), goalY, dashed)
        val goalPaint = text(COLOR_TEXT_SECONDARY, dpToPx(context, 8.5f), barlowBold(context), Paint.Align.RIGHT)
        canvas.drawText(goalLabel, w - dpToPx(context, 1f), goalY + dpToPx(context, 3f), goalPaint)

        val labelPaint = text(COLOR_TEXT_SECONDARY, dpToPx(context, 8f), jakartaSemibold(context), Paint.Align.CENTER)
        val todayLabelPaint = text(COLOR_TEXT_PRIMARY, dpToPx(context, 8f), jakartaSemibold(context), Paint.Align.CENTER)
        val minHeight = dpToPx(context, 2.2f)

        for (i in 0 until n) {
            val value = minutes[i].coerceAtLeast(0)
            val isToday = i == n - 1
            val cx = left + slot * (i + 0.5f)
            val barTop = minOf(yFor(value.toDouble()), bottom - minHeight)
            val rect = RectF(cx - barWidth / 2f, barTop, cx + barWidth / 2f, bottom)
            val radius = barWidth / 2.4f
            val paint = when {
                isToday -> fill(COLOR_ACCENT).apply {
                    shader = LinearGradient(0f, rect.top, 0f, rect.bottom, COLOR_ACCENT_LIGHT, COLOR_ACCENT_DEEP, Shader.TileMode.CLAMP)
                }
                value >= goalMinutes -> fill(0xCC1D9BF0.toInt())
                else -> fill(COLOR_BAR_IDLE)
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
            val label = dayLabels.getOrNull(i).orEmpty()
            canvas.drawText(label, cx, h - dpToPx(context, 2f), if (isToday) todayLabelPaint else labelPaint)
        }
        return bitmap
    }
}
