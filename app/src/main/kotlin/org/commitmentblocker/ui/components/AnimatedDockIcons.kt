package org.commitmentblocker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import org.commitmentblocker.ui.theme.NerdPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class DockIconKind {
    SHIELD,
    FOCUS,
    EXPENSES,
    INSIGHTS,
    SYSTEM
}

/**
 * Apple SF-Symbol-inspired 120fps Canvas dock icons with part-by-part mechanical micro-motion.
 * Runs a single ~520ms animation on tab tap and settles back to its exact resting geometry
 * with zero idle background loops.
 */
@Composable
fun AnimatedDockIcon(
    kind: DockIconKind,
    trigger: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    accentColor: Color = NerdPalette.LimeAccent
) {
    // 1f = resting pose. On trigger > 0, animates 0f -> 1f smoothly and lands back at rest.
    val progress = remember { Animatable(1f) }

    LaunchedEffect(trigger) {
        if (trigger > 0) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 540,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    val t = progress.value
    // Brief Electric Blue glint peaks mid-motion and blends cleanly back to resting tint
    val accentMix = sin(t * PI).toFloat().coerceIn(0f, 1f) * 0.85f
    val movingColor = lerp(tint, accentColor, accentMix)

    // Pre-allocated scratch Paths & PathMeasure so 120fps frames allocate zero objects
    val scratchFullPath = remember { Path() }
    val scratchTrimPath = remember { Path() }
    val scratchOutlinePath = remember { Path() }
    val scratchMeasure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val strokePx = 1.75.dp.toPx()
        when (kind) {
            DockIconKind.SHIELD -> drawShieldIcon(
                t = t,
                tint = tint,
                movingColor = movingColor,
                strokePx = strokePx,
                shieldPath = scratchOutlinePath,
                checkFull = scratchFullPath,
                trimmedCheck = scratchTrimPath,
                measure = scratchMeasure
            )
            DockIconKind.FOCUS -> drawFocusStopwatchIcon(t, tint, movingColor, strokePx)
            DockIconKind.EXPENSES -> drawExpensesWalletIcon(t, tint, movingColor, strokePx)
            DockIconKind.INSIGHTS -> drawInsightsChartIcon(
                t = t,
                tint = tint,
                movingColor = movingColor,
                strokePx = strokePx,
                chartFull = scratchFullPath,
                partialPath = scratchTrimPath,
                measure = scratchMeasure
            )
            DockIconKind.SYSTEM -> drawSystemTuneIcon(t, tint, movingColor, strokePx)
        }
    }
}

/**
 * 1. Shield: Solid shield silhouette settles with a brief protective bounce while the inner
 *    checkmark draws cleanly left-to-right and locks into place.
 */
private fun DrawScope.drawShieldIcon(
    t: Float,
    tint: Color,
    movingColor: Color,
    strokePx: Float,
    shieldPath: Path,
    checkFull: Path,
    trimmedCheck: Path,
    measure: PathMeasure
) {
    val w = size.width
    val h = size.height
    val pulseScale = 1f + sin(t * PI).toFloat() * 0.08f

    scale(scale = pulseScale, pivot = Offset(w * 0.5f, h * 0.5f)) {
        shieldPath.rewind()
        shieldPath.moveTo(w * 0.50f, h * 0.08f)
        shieldPath.lineTo(w * 0.84f, h * 0.22f)
        shieldPath.lineTo(w * 0.84f, h * 0.50f)
        shieldPath.cubicTo(
            w * 0.84f, h * 0.72f,
            w * 0.69f, h * 0.86f,
            w * 0.50f, h * 0.93f
        )
        shieldPath.cubicTo(
            w * 0.31f, h * 0.86f,
            w * 0.16f, h * 0.72f,
            w * 0.16f, h * 0.50f
        )
        shieldPath.lineTo(w * 0.16f, h * 0.22f)
        shieldPath.close()

        drawPath(
            path = shieldPath,
            color = tint,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Inner checkmark draws smoothly 0 -> 1 on tap (full at rest t == 1f)
        checkFull.rewind()
        checkFull.moveTo(w * 0.35f, h * 0.51f)
        checkFull.lineTo(w * 0.46f, h * 0.62f)
        checkFull.lineTo(w * 0.66f, h * 0.40f)

        val checkTrim = ((t - 0.10f) / 0.72f).coerceIn(0f, 1f)
        trimmedCheck.rewind()
        measure.setPath(checkFull, false)
        measure.getSegment(0f, measure.length * checkTrim, trimmedCheck, true)
        if (checkTrim > 0.01f) {
            drawPath(
                path = trimmedCheck,
                color = movingColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * 2. Focus (Stopwatch): Outer bezel stays steady while the top crown clicks down and pops back,
 *    and ONLY the clock pointer sweeps a crisp 360° clockwise rotation back to its resting angle.
 */
private fun DrawScope.drawFocusStopwatchIcon(
    t: Float,
    tint: Color,
    movingColor: Color,
    strokePx: Float
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.50f
    val cy = h * 0.57f
    val radius = w * 0.35f

    // Top crown button clicks down slightly at the start of the tap and rebounds
    val crownPhase = (t / 0.42f).coerceIn(0f, 1f)
    val crownPressY = sin(crownPhase * PI).toFloat() * (h * 0.065f)

    // Crown top bar & short neck
    drawLine(
        color = tint,
        start = Offset(cx - w * 0.12f, h * 0.11f + crownPressY),
        end = Offset(cx + w * 0.12f, h * 0.11f + crownPressY),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )
    drawLine(
        color = tint,
        start = Offset(cx, h * 0.11f + crownPressY),
        end = Offset(cx, cy - radius),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )

    // Side pusher notch at ~1:30
    val notchAngle = -PI / 4.0
    val nx1 = cx + (radius * cos(notchAngle)).toFloat()
    val ny1 = cy + (radius * sin(notchAngle)).toFloat()
    val nx2 = cx + ((radius + w * 0.09f) * cos(notchAngle)).toFloat()
    val ny2 = cy + ((radius + w * 0.09f) * sin(notchAngle)).toFloat()
    drawLine(
        color = tint,
        start = Offset(nx1, ny1),
        end = Offset(nx2, ny2),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )

    // Static outer stopwatch bezel
    drawCircle(
        color = tint,
        radius = radius,
        center = Offset(cx, cy),
        style = Stroke(width = strokePx)
    )

    // Rotating pointer: sweeps a smooth 360° clockwise with subtle mechanical overshoot settle
    val dampedOvershoot = sin(t * PI * 2.0).toFloat() * (1f - t) * 10f
    val sweepDegrees = if (t >= 0.999f) 0f else (t * 360f + dampedOvershoot)
    rotate(degrees = sweepDegrees, pivot = Offset(cx, cy)) {
        drawLine(
            color = movingColor,
            start = Offset(cx, cy),
            end = Offset(cx, cy - radius * 0.62f),
            strokeWidth = strokePx * 1.05f,
            cap = StrokeCap.Round
        )
    }

    // Center pivot dot
    drawCircle(
        color = movingColor,
        radius = strokePx * 0.65f,
        center = Offset(cx, cy)
    )
}

/**
 * 3. Expenses (Wallet): Rounded wallet body stays grounded while an inner card peeks smoothly
 *    up from the top seam and tucks cleanly back into place.
 */
private fun DrawScope.drawExpensesWalletIcon(
    t: Float,
    tint: Color,
    movingColor: Color,
    strokePx: Float
) {
    val w = size.width
    val h = size.height
    val bodyTop = h * 0.29f
    val bodyLeft = w * 0.11f
    val bodyWidth = w * 0.78f
    val bodyHeight = h * 0.56f

    // Peeking card behind top seam (clipped cleanly to the region above the wallet top)
    val peekLift = sin(t * PI).toFloat().coerceIn(0f, 1f) * (h * 0.16f)
    if (peekLift > 0.3f) {
        clipRect(left = 0f, top = 0f, right = w, bottom = bodyTop + strokePx * 0.35f) {
            drawRoundRect(
                color = movingColor,
                topLeft = Offset(w * 0.21f, bodyTop - peekLift),
                size = Size(w * 0.52f, h * 0.28f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = Stroke(width = strokePx)
            )
        }
    }

    // Static wallet body
    drawRoundRect(
        color = tint,
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyWidth, bodyHeight),
        cornerRadius = CornerRadius(w * 0.13f, w * 0.13f),
        style = Stroke(width = strokePx)
    )

    // Right-side clasp pocket
    val claspWidth = w * 0.25f
    val claspHeight = h * 0.22f
    val claspTop = bodyTop + (bodyHeight - claspHeight) * 0.5f
    val claspLeft = bodyLeft + bodyWidth - claspWidth + strokePx * 0.2f
    drawRoundRect(
        color = tint,
        topLeft = Offset(claspLeft, claspTop),
        size = Size(claspWidth, claspHeight),
        cornerRadius = CornerRadius(claspHeight * 0.45f, claspHeight * 0.45f),
        style = Stroke(width = strokePx)
    )

    // Clasp button dot subtly pulses with the card tuck
    val dotScale = 1f + sin(t * PI).toFloat() * 0.28f
    drawCircle(
        color = movingColor,
        radius = strokePx * 0.62f * dotScale,
        center = Offset(claspLeft + claspWidth * 0.42f, claspTop + claspHeight * 0.5f)
    )
}

/**
 * 4. Insights (Trend Chart): Ascending trend line draws itself smoothly left-to-right via
 *    PathMeasure while the peak node and sparkle star pop in sequentially.
 */
private fun DrawScope.drawInsightsChartIcon(
    t: Float,
    tint: Color,
    movingColor: Color,
    strokePx: Float,
    chartFull: Path,
    partialPath: Path,
    measure: PathMeasure
) {
    val w = size.width
    val h = size.height

    chartFull.rewind()
    chartFull.moveTo(w * 0.13f, h * 0.74f)
    chartFull.lineTo(w * 0.37f, h * 0.48f)
    chartFull.lineTo(w * 0.58f, h * 0.60f)
    chartFull.lineTo(w * 0.86f, h * 0.26f)

    val drawFraction = (t / 0.72f).coerceIn(0f, 1f)
    partialPath.rewind()
    measure.setPath(chartFull, false)
    measure.getSegment(0f, measure.length * drawFraction, partialPath, true)

    if (drawFraction > 0.01f) {
        drawPath(
            path = partialPath,
            color = movingColor,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Peak anchor dot pops in near the end of the line draw
    val peakPop = ((t - 0.55f) / 0.35f).coerceIn(0f, 1f)
    val peakBounce = if (peakPop <= 0f) 0f else peakPop + sin(peakPop * PI).toFloat() * 0.28f
    if (peakBounce > 0.01f) {
        drawCircle(
            color = movingColor,
            radius = strokePx * 0.95f * peakBounce,
            center = Offset(w * 0.86f, h * 0.26f)
        )
    }

    // Small 4-point sparkle accent at top-left pops softly in sync
    val sparklePhase = ((t - 0.35f) / 0.55f).coerceIn(0f, 1f)
    val sparkleScale = if (sparklePhase <= 0f) 0f else sparklePhase + sin(sparklePhase * PI).toFloat() * 0.3f
    if (sparkleScale > 0.01f) {
        val sx = w * 0.27f
        val sy = h * 0.25f
        val arm = w * 0.10f * sparkleScale
        drawLine(
            color = tint,
            start = Offset(sx - arm, sy),
            end = Offset(sx + arm, sy),
            strokeWidth = strokePx * 0.8f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(sx, sy - arm),
            end = Offset(sx, sy + arm),
            strokeWidth = strokePx * 0.8f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * 5. System (Precision Sliders): 3 horizontal slider tracks remain stationary while the 3 circular
 *    knobs glide smoothly in staggered opposite directions and spring back to rest.
 */
private fun DrawScope.drawSystemTuneIcon(
    t: Float,
    tint: Color,
    movingColor: Color,
    strokePx: Float
) {
    val w = size.width
    val h = size.height
    val left = w * 0.12f
    val right = w * 0.88f
    val knobR = w * 0.095f

    fun wave(delayFrac: Float): Float {
        val local = ((t - delayFrac) / (1f - delayFrac)).coerceIn(0f, 1f)
        return sin(local * PI).toFloat()
    }

    val rows = listOf(
        Triple(h * 0.24f, 0.34f + wave(0.00f) * 0.36f, tint),
        Triple(h * 0.50f, 0.66f - wave(0.08f) * 0.36f, movingColor),
        Triple(h * 0.76f, 0.40f + wave(0.16f) * 0.30f, tint)
    )

    rows.forEach { (y, knobFrac, knobColor) ->
        val kx = w * knobFrac
        // Left track segment (stops cleanly at knob edge)
        if (kx - knobR > left) {
            drawLine(
                color = tint,
                start = Offset(left, y),
                end = Offset(kx - knobR, y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
        // Right track segment
        if (kx + knobR < right) {
            drawLine(
                color = tint,
                start = Offset(kx + knobR, y),
                end = Offset(right, y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
        // Circular hardware knob
        drawCircle(
            color = knobColor,
            radius = knobR,
            center = Offset(kx, y),
            style = Stroke(width = strokePx)
        )
    }
}
