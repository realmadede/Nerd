package org.commitmentblocker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.commitmentblocker.R
import java.time.LocalDate
import java.time.YearMonth

/**
 * High-DPI Canvas bitmap renderers for Nerd's Smoked Glass + Signal Burnt Orange widgets:
 * - Circular Discipline Score ring
 * - Commitment horizontal progress bar with glowing indicator knob
 * - Smooth 7-day Catmull-Rom weekly spend spline chart
 */
object NerdWidgetBitmaps {

    private const val COLOR_ORANGE = 0xFFF2541B.toInt()
    private const val COLOR_ORANGE_LIGHT = 0xFFFA652C.toInt()
    private const val COLOR_ORANGE_GLOW = 0x4DF2541B
    private const val COLOR_ORANGE_FILL_TOP = 0x55F2541B
    private const val COLOR_ORANGE_FILL_BOTTOM = 0x05F2541B
    private const val COLOR_TRACK = 0x29FFFFFF
    private const val COLOR_GRID = 0x16FFFFFF
    private const val COLOR_TEXT_PRIMARY = 0xFFF5F5F5.toInt()
    private const val COLOR_TEXT_MUTED = 0xFF9A9DA4.toInt()

    private fun dpToPx(context: Context, dp: Float): Float =
        dp * context.resources.displayMetrics.density

    private fun barlowBold(context: Context): Typeface =
        runCatching { ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD

    fun renderScoreRing(context: Context, score: Int, sizeDp: Float = 60f): Bitmap {
        val sizePx = dpToPx(context, sizeDp).toInt().coerceAtLeast(80)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokePx = dpToPx(context, 4.5f)
        val pad = strokePx + dpToPx(context, 3f)
        val oval = RectF(pad, pad, sizePx - pad, sizePx - pad)

        // Background track ring
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = COLOR_TRACK
        }
        canvas.drawOval(oval, trackPaint)

        // Subtle outer glow + Signal Burnt Orange progress arc
        val clamped = score.coerceIn(0, 100)
        val sweep = (clamped / 100f) * 360f
        if (sweep > 0f) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx * 1.9f
                strokeCap = Paint.Cap.ROUND
                color = COLOR_ORANGE_GLOW
            }
            canvas.drawArc(oval, -90f, sweep, false, glowPaint)

            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                    COLOR_ORANGE_LIGHT, COLOR_ORANGE,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawArc(oval, -90f, sweep, false, arcPaint)
        }

        // Bold Barlow Condensed score centered inside ring
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textAlign = Paint.Align.CENTER
            typeface = barlowBold(context)
            textSize = sizePx * 0.42f
        }
        val fm = textPaint.fontMetrics
        val baselineY = (sizePx / 2f) - ((fm.ascent + fm.descent) / 2f)
        canvas.drawText(clamped.toString(), sizePx / 2f, baselineY, textPaint)

        return bitmap
    }

    fun renderProgressBar(
        context: Context,
        progress: Float,
        widthDp: Float = 240f,
        heightDp: Float = 14f
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(120)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(18)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cy = h / 2f
        val barH = dpToPx(context, 4.5f)
        val knobR = dpToPx(context, 4.5f)
        val startX = knobR + dpToPx(context, 2f)
        val endX = w - knobR - dpToPx(context, 2f)
        val trackLen = (endX - startX).coerceAtLeast(1f)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TRACK
            strokeWidth = barH
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(startX, cy, endX, cy, trackPaint)

        val p = progress.coerceIn(0f, 1f)
        val fillEndX = startX + trackLen * p

        if (p > 0.01f) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = barH
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    startX, cy, fillEndX, cy,
                    COLOR_ORANGE, COLOR_ORANGE_LIGHT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawLine(startX, cy, fillEndX, cy, fillPaint)
        }

        // Glowing indicator knob
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE_GLOW }
        canvas.drawCircle(fillEndX, cy, knobR * 1.55f, haloPaint)

        val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE }
        canvas.drawCircle(fillEndX, cy, knobR, knobPaint)

        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(fillEndX, cy, knobR * 0.42f, corePaint)

        return bitmap
    }

    fun renderWeeklySpendSpline(
        context: Context,
        labels: List<String>,
        values: List<Long>,
        widthDp: Float = 310f,
        heightDp: Float = 86f
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(240)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(100)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val count = values.size.coerceAtLeast(2)
        val padH = dpToPx(context, 14f)
        val padTop = dpToPx(context, 10f)
        val labelAreaH = dpToPx(context, 18f)
        val plotBottom = h - labelAreaH
        val plotH = (plotBottom - padTop).coerceAtLeast(10f)
        val plotW = (w - padH * 2f).coerceAtLeast(10f)
        val stepX = plotW / (count - 1).coerceAtLeast(1)

        // Subtle horizontal baseline
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_GRID
            strokeWidth = dpToPx(context, 0.8f)
        }
        canvas.drawLine(padH, plotBottom, w - padH, plotBottom, gridPaint)
        canvas.drawLine(padH, padTop + plotH * 0.5f, w - padH, padTop + plotH * 0.5f, gridPaint)

        val maxVal = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val hasAnySpend = values.any { it > 0L }

        val ptsX = FloatArray(count) { i -> padH + i * stepX }
        val ptsY = FloatArray(count) { i ->
            if (!hasAnySpend) {
                plotBottom - dpToPx(context, 2f)
            } else {
                val ratio = (values[i].toFloat() / maxVal).coerceIn(0f, 1f)
                plotBottom - (ratio * (plotH - dpToPx(context, 6f))) - dpToPx(context, 2f)
            }
        }

        // Smooth Catmull-Rom cubic spline path
        val linePath = Path().apply {
            moveTo(ptsX[0], ptsY[0])
            for (i in 0 until count - 1) {
                val x0 = ptsX[(i - 1).coerceAtLeast(0)]
                val y0 = ptsY[(i - 1).coerceAtLeast(0)]
                val x1 = ptsX[i]
                val y1 = ptsY[i]
                val x2 = ptsX[i + 1]
                val y2 = ptsY[i + 1]
                val x3 = ptsX[(i + 2).coerceAtMost(count - 1)]
                val y3 = ptsY[(i + 2).coerceAtMost(count - 1)]

                val cp1x = x1 + (x2 - x0) / 6f
                val cp1y = (y1 + (y2 - y0) / 6f).coerceIn(padTop, plotBottom)
                val cp2x = x2 - (x3 - x1) / 6f
                val cp2y = (y2 - (y3 - y1) / 6f).coerceIn(padTop, plotBottom)
                cubicTo(cp1x, cp1y, cp2x, cp2y, x2, y2)
            }
        }

        // Gradient ember fill under the spline
        val fillPath = Path(linePath).apply {
            lineTo(ptsX.last(), plotBottom)
            lineTo(ptsX.first(), plotBottom)
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, padTop, 0f, plotBottom,
                COLOR_ORANGE_FILL_TOP, COLOR_ORANGE_FILL_BOTTOM,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(fillPath, fillPaint)

        // Glowing stroke + crisp Signal Burnt Orange spline
        val glowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 5.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = COLOR_ORANGE_GLOW
        }
        canvas.drawPath(linePath, glowStroke)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 2.4f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = COLOR_ORANGE
        }
        canvas.drawPath(linePath, linePaint)

        // Highlight peak day with a crisp halo dot
        var peakIdx = count - 1
        var peakVal = -1L
        values.forEachIndexed { idx, v ->
            if (v >= peakVal) {
                peakVal = v
                peakIdx = idx
            }
        }
        if (hasAnySpend) {
            val px = ptsX[peakIdx]
            val py = ptsY[peakIdx]
            canvas.drawCircle(px, py, dpToPx(context, 7f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE_GLOW })
            canvas.drawCircle(px, py, dpToPx(context, 3.6f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE })
            canvas.drawCircle(px, py, dpToPx(context, 1.5f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }

        // Day labels along the bottom (Mon..Sun)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = dpToPx(context, 9.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val labelY = h - dpToPx(context, 3f)
        for (i in 0 until minOf(count, labels.size)) {
            labelPaint.color = if (hasAnySpend && i == peakIdx) COLOR_TEXT_PRIMARY else COLOR_TEXT_MUTED
            canvas.drawText(labels[i], ptsX[i], labelY, labelPaint)
        }

        return bitmap
    }

    /**
     * Renders the Monthly Activity Calendar grid (Pic 3 "Daily Activity" style) in Smoked Glass + Signal Burnt Orange:
     * - Today: solid Signal Burnt Orange circle with soft ember halo + crisp white day number
     * - Disciplined days (Focus/Habit/Shield): frosted silver-white circle with crisp white numeral
     * - Other days: subtle dark circle with muted numeral
     */
    fun renderMonthlyActivityCalendar(
        context: Context,
        year: Int,
        month: Int,
        todayDay: Int,
        activeDays: Set<Int>,
        widthDp: Float = 310f,
        heightDp: Float = 128f
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(240)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(140)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val ym = YearMonth.of(year, month)
        val daysInMonth = ym.lengthOfMonth()
        val firstDayOffset = LocalDate.of(year, month, 1).dayOfWeek.value - 1 // 0 = Mon .. 6 = Sun
        val totalCells = firstDayOffset + daysInMonth
        val rows = ((totalCells + 6) / 7).coerceIn(4, 6)

        val padH = dpToPx(context, 8f)
        val headerH = dpToPx(context, 16f)
        val colW = (w - padH * 2f) / 7f
        val rowH = (h - headerH - dpToPx(context, 4f)) / rows.toFloat()

        // Weekday header (M T W T F S S)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textAlign = Paint.Align.CENTER
            textSize = dpToPx(context, 9f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val weekdays = listOf("M", "T", "W", "T", "F", "S", "S")
        weekdays.forEachIndexed { col, letter ->
            val cx = padH + col * colW + colW / 2f
            canvas.drawText(letter, cx, dpToPx(context, 11f), headerPaint)
        }

        val radius = (minOf(colW, rowH) * 0.41f).coerceAtLeast(dpToPx(context, 7f))
        val todayHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE_GLOW }
        val todayFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE }
        val activeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x3DFFFFFF }
        val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 0.9f)
            color = 0x55FFFFFF
        }
        val idleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x12FFFFFF }

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = (radius * 1.12f).coerceIn(dpToPx(context, 8.5f), dpToPx(context, 12.5f))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val fm = numPaint.fontMetrics

        for (day in 1..daysInMonth) {
            val cellIdx = firstDayOffset + (day - 1)
            val row = cellIdx / 7
            val col = cellIdx % 7
            val cx = padH + col * colW + colW / 2f
            val cy = headerH + row * rowH + rowH / 2f

            val isToday = day == todayDay
            val isActive = day in activeDays
            val isFuture = day > todayDay

            when {
                isToday -> {
                    canvas.drawCircle(cx, cy, radius * 1.24f, todayHaloPaint)
                    canvas.drawCircle(cx, cy, radius, todayFillPaint)
                    numPaint.color = Color.WHITE
                }
                isActive -> {
                    canvas.drawCircle(cx, cy, radius, activeFillPaint)
                    canvas.drawCircle(cx, cy, radius, activeStrokePaint)
                    numPaint.color = COLOR_TEXT_PRIMARY
                }
                else -> {
                    canvas.drawCircle(cx, cy, radius, idleFillPaint)
                    numPaint.color = if (isFuture) 0x559A9DA4 else COLOR_TEXT_MUTED
                }
            }

            val baselineY = cy - ((fm.ascent + fm.descent) / 2f)
            canvas.drawText(day.toString(), cx, baselineY, numPaint)
        }

        return bitmap
    }
}
