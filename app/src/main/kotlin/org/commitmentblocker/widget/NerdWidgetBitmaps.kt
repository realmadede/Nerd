package org.commitmentblocker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.commitmentblocker.R

/**
 * High-DPI Canvas renderers for Nerd's flagship 4x2 Smoked Architectural Glass widget:
 * - Precision circular Discipline Score ring
 * - Ticked ruler commitment progress meter (architectural instrument style)
 */
object NerdWidgetBitmaps {

    private val COLOR_ORANGE = 0xFF1D9BF0.toInt()
    private val COLOR_ORANGE_LIGHT = 0xFF38AEFF.toInt()
    private const val COLOR_ORANGE_GLOW = 0x421D9BF0
    private val COLOR_TRACK = 0xFF2F3336.toInt()
    private const val COLOR_TICK_MINOR = 0x3371767B
    private const val COLOR_TICK_MAJOR = 0x7771767B
    private val COLOR_TEXT_PRIMARY = 0xFFE7E9EA.toInt()

    private fun dpToPx(context: Context, dp: Float): Float =
        dp * context.resources.displayMetrics.density

    private fun barlowBold(context: Context): Typeface =
        runCatching { ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD

    fun renderScoreRing(context: Context, score: Int, sizeDp: Float = 62f): Bitmap {
        val sizePx = dpToPx(context, sizeDp).toInt().coerceAtLeast(88)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokePx = dpToPx(context, 4.2f)
        val pad = strokePx + dpToPx(context, 3f)
        val oval = RectF(pad, pad, sizePx - pad, sizePx - pad)

        // Deep OLED dark medallion so the ring track pops crisply
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF0A0C0F.toInt()
        }
        canvas.drawOval(oval, fillPaint)

        // Crisp visible X hairline track ring
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = 0xFF383C42.toInt()
        }
        canvas.drawOval(oval, trackPaint)

        // Precision X Electric Blue progress arc
        val clamped = score.coerceIn(0, 100)
        val sweep = (clamped / 100f) * 360f
        if (sweep > 0f) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx * 1.85f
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

        // Crisp bold Barlow Condensed score + micro "SCORE" label centered inside ring
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textAlign = Paint.Align.CENTER
            typeface = barlowBold(context)
            textSize = sizePx * 0.36f
        }
        val fm = textPaint.fontMetrics
        val scoreBaseline = (sizePx * 0.45f) - ((fm.ascent + fm.descent) / 2f)
        canvas.drawText(clamped.toString(), sizePx / 2f, scoreBaseline, textPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF71767B.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = sizePx * 0.13f
        }
        canvas.drawText("SCORE", sizePx / 2f, sizePx * 0.72f, subPaint)

        return bitmap
    }

    /**
     * Precision ticked-ruler progress meter inspired by architectural hardware dials:
     * frosted bar + Signal Burnt Orange fill + crisp white indicator marker + ruler ticks below.
     */
    fun renderTickedProgressMeter(
        context: Context,
        progress: Float,
        widthDp: Float = 260f,
        heightDp: Float = 20f
    ): Bitmap {
        val w = dpToPx(context, widthDp).toInt().coerceAtLeast(160)
        val h = dpToPx(context, heightDp).toInt().coerceAtLeast(28)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val padH = dpToPx(context, 4f)
        val barTop = dpToPx(context, 2f)
        val barH = dpToPx(context, 6.5f)
        val barRect = RectF(padH, barTop, w - padH, barTop + barH)
        val barRadius = barH / 2f

        // Frosted smoked track bar
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_TRACK
        }
        canvas.drawRoundRect(barRect, barRadius, barRadius, trackPaint)

        val p = progress.coerceIn(0f, 1f)
        val trackW = (barRect.width()).coerceAtLeast(1f)
        val markerX = barRect.left + trackW * p

        // Signal Burnt Orange fill
        if (p > 0.01f) {
            val fillRect = RectF(barRect.left, barTop, markerX.coerceAtLeast(barRect.left + barH), barTop + barH)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    fillRect.left, barTop, fillRect.right, barTop,
                    COLOR_ORANGE, COLOR_ORANGE_LIGHT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(fillRect, barRadius, barRadius, fillPaint)
        }

        // Crisp white vertical indicator needle (matching Hume screenshot 4 Energy/Storage meters)
        val needleW = dpToPx(context, 2.4f)
        val needleRect = RectF(
            (markerX - needleW / 2f).coerceIn(barRect.left, barRect.right - needleW),
            barTop - dpToPx(context, 1.2f),
            (markerX + needleW / 2f).coerceIn(barRect.left + needleW, barRect.right),
            barTop + barH + dpToPx(context, 1.2f)
        )
        canvas.drawRoundRect(
            needleRect,
            needleW / 2f,
            needleW / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )

        // Subtle architectural ruler ticks underneath the bar
        val tickCount = 30
        val tickTop = barTop + barH + dpToPx(context, 3.5f)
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
            val tickLen = dpToPx(context, if (isMajor) 5.5f else 3.2f)
            canvas.drawLine(tx, tickTop, tx, tickTop + tickLen, if (isMajor) majorPaint else minorPaint)
        }

        return bitmap
    }
}
