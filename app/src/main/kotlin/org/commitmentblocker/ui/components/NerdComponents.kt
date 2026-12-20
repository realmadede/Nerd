package org.commitmentblocker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import org.commitmentblocker.ui.theme.NerdPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalNerdBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Full-screen atmospheric obsidian backdrop captured into a live [LayerBackdrop]
 * so every [LiquidGlassSurface] card, pill, and control refracts real light and depth.
 */
@Composable
fun NerdGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val backgroundBackdrop = rememberLayerBackdrop()

    Box(modifier = modifier.fillMaxSize()) {
        // Live background canvas captured for optical Liquid Glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backgroundBackdrop)
                .background(NerdPalette.ObsidianBg)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x663B48A8), Color(0x22202658), Color.Transparent),
                            center = Offset(size.width * 0.16f, size.height * 0.16f),
                            radius = size.width * 0.88f
                        ),
                        radius = size.width * 0.88f,
                        center = Offset(size.width * 0.16f, size.height * 0.16f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x5E7A3067), Color(0x1E3D1533), Color.Transparent),
                            center = Offset(size.width * 0.86f, size.height * 0.44f),
                            radius = size.width * 0.82f
                        ),
                        radius = size.width * 0.82f,
                        center = Offset(size.width * 0.86f, size.height * 0.44f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x528A4220), Color(0x1C4A2210), Color.Transparent),
                            center = Offset(size.width * 0.28f, size.height * 0.84f),
                            radius = size.width * 0.80f
                        ),
                        radius = size.width * 0.80f,
                        center = Offset(size.width * 0.28f, size.height * 0.84f)
                    )
                    // Subtle precision grid hairlines so lens refraction along glass edges is unmistakably visible
                    val step = 36.dp.toPx()
                    var y = step
                    while (y < size.height) {
                        drawLine(
                            color = Color(0x0BFFFFFF),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                        y += step
                    }
                }
        )

        CompositionLocalProvider(LocalNerdBackdrop provides backgroundBackdrop) {
            content()
        }
    }
}

/**
 * Real optical Liquid Glass surface powered by AndroidLiquidGlass (`io.github.kyant0:backdrop`).
 * Uses live backdrop sampling + vibrancy + Gaussian blur + SDF lens refraction + chromatic aberration.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    tintColor: Color = Color(0xFF1A1C26),
    tintStrength: Float = 0.22f,
    blurRadius: Dp = 10.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 24.dp,
    backdropOverride: Backdrop? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val activeBackdrop = backdropOverride ?: LocalNerdBackdrop.current
    val shape = RoundedCornerShape(cornerRadius)

    val glassModifier = if (activeBackdrop != null) {
        Modifier.drawBackdrop(
            backdrop = activeBackdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(blurRadius.toPx())
                lens(
                    refractionHeight = refractionHeight.toPx(),
                    refractionAmount = refractionAmount.toPx(),
                    chromaticAberration = true
                )
            },
            onDrawSurface = {
                drawRect(tintColor.copy(alpha = tintStrength.coerceIn(0.06f, 0.45f)))
            }
        )
    } else {
        Modifier
            .clip(shape)
            .background(tintColor.copy(alpha = 0.72f))
    }

    Box(
        modifier = modifier.then(glassModifier),
        content = content
    )
}

/**
 * Compact, sleek pill primary button.
 */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (accent) NerdPalette.LimeAccent else NerdPalette.TextPrimary,
            contentColor = NerdPalette.ObsidianBg,
            disabledContainerColor = Color(0x28FFFFFF),
            disabledContentColor = NerdPalette.TextMuted
        )
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge)
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/**
 * Compact, real Liquid Glass outlined pill button using optical backdrop refraction.
 */
@Composable
fun GlassOutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    LiquidGlassSurface(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        cornerRadius = 20.dp,
        tintColor = Color(0xFFFFFFFF),
        tintStrength = if (enabled) 0.10f else 0.04f,
        blurRadius = 8.dp,
        refractionHeight = 10.dp,
        refractionAmount = 18.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) NerdPalette.TextPrimary else NerdPalette.TextMuted
            )
        }
    }
}

/**
 * Geometric Nerd brand mark (matches the custom launcher icon).
 */
@Composable
fun NerdBrandMark(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val top = Path().apply {
            moveTo(w * 0.14f, h * 0.08f)
            lineTo(w * 0.86f, h * 0.08f)
            lineTo(w * 0.50f, h * 0.48f)
            close()
        }
        val bottom = Path().apply {
            moveTo(w * 0.50f, h * 0.52f)
            lineTo(w * 0.86f, h * 0.92f)
            lineTo(w * 0.14f, h * 0.92f)
            close()
        }
        drawPath(top, color = NerdPalette.TextPrimary)
        drawPath(bottom, color = NerdPalette.LimeAccent)
    }
}

/**
 * Interactive horizontal ruler scrubber matching the Focus timer reference screen.
 */
@Composable
fun FocusRulerScrubber(
    valueMinutes: Int,
    minMinutes: Int = 5,
    maxMinutes: Int = 120,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = NerdPalette.LimeAccent
    val tickColor = Color(0x55FFFFFF)
    val majorTickColor = Color(0x99FFFFFF)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(enabled, valueMinutes) {
                if (!enabled) return@pointerInput
                var dragAccum = 0f
                detectHorizontalDragGestures { _, dragAmount ->
                    dragAccum -= dragAmount
                    val stepPx = 14f
                    if (kotlin.math.abs(dragAccum) >= stepPx) {
                        val delta = (dragAccum / stepPx).roundToInt()
                        dragAccum -= delta * stepPx
                        onValueChange((valueMinutes + delta).coerceIn(minMinutes, maxMinutes))
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val totalTicks = 31
            val centerIdx = totalTicks / 2
            val spacing = size.width / (totalTicks - 1)
            val centerY = size.height / 2f

            for (i in 0 until totalTicks) {
                val x = i * spacing
                val isCenter = i == centerIdx
                val isMajor = (i - centerIdx) % 5 == 0
                val halfH = when {
                    isCenter -> 15.dp.toPx()
                    isMajor -> 10.dp.toPx()
                    else -> 6.dp.toPx()
                }
                drawLine(
                    color = when {
                        isCenter -> accent
                        isMajor -> majorTickColor
                        else -> tickColor
                    },
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = if (isCenter) 2.5.dp.toPx() else 1.3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${(valueMinutes - 15).coerceAtLeast(minMinutes)}",
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextMuted
            )
            Text(
                text = "$valueMinutes",
                style = MaterialTheme.typography.labelMedium,
                color = NerdPalette.LimeAccent
            )
            Text(
                text = "${(valueMinutes + 15).coerceAtMost(maxMinutes)}",
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextMuted
            )
        }
    }
}

/**
 * Nerd's signature 5x7 monochrome LED dot-matrix numeral renderer.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    dotSize: Dp = 5.dp,
    dotGap: Dp = 2.5.dp,
    charGap: Dp = 8.dp,
    activeColor: Color = NerdPalette.TextPrimary,
    inactiveColor: Color = Color(0x16FFFFFF)
) {
    val glyphs = remember(text) { text.uppercase().map { DOT_FONT[it] ?: DOT_FONT[' ']!! } }
    val totalCols = glyphs.sumOf { it.first().length }
    val widthDp = (dotSize * totalCols) +
        (dotGap * (totalCols - glyphs.size).coerceAtLeast(0)) +
        (charGap * (glyphs.size - 1).coerceAtLeast(0))
    val heightDp = (dotSize * 7) + (dotGap * 6)

    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val dPx = dotSize.toPx()
        val gPx = dotGap.toPx()
        val cGapPx = charGap.toPx()
        val radius = dPx / 2f

        var cursorX = 0f
        glyphs.forEachIndexed { gIdx, glyph ->
            val cols = glyph.first().length
            for (row in 0 until 7) {
                val rowStr = glyph[row]
                for (col in 0 until cols) {
                    val cx = cursorX + col * (dPx + gPx) + radius
                    val cy = row * (dPx + gPx) + radius
                    val on = rowStr[col] == '#'
                    drawCircle(
                        color = if (on) activeColor else inactiveColor,
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
            cursorX += cols * dPx + (cols - 1).coerceAtLeast(0) * gPx
            if (gIdx < glyphs.lastIndex) {
                cursorX += cGapPx
            }
        }
    }
}

/**
 * Circular dotted countdown dial for active Focus sessions.
 */
@Composable
fun RadialFocusDial(
    progress: Float,
    timeLabel: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    dialSize: Dp = 216.dp
) {
    val activeColor = NerdPalette.LimeAccent
    val trackColor = Color(0x24FFFFFF)

    Box(
        modifier = modifier.size(dialSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(dialSize)) {
            val dotCount = 48
            val activeDots = (dotCount * progress.coerceIn(0f, 1f)).toInt()
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 10.dp.toPx()

            for (i in 0 until dotCount) {
                val angleRad = (-90.0 + i * (360.0 / dotCount)) * PI / 180.0
                val x = center.x + radius * cos(angleRad).toFloat()
                val y = center.y + radius * sin(angleRad).toFloat()
                drawCircle(
                    color = if (i < activeDots) activeColor else trackColor,
                    radius = if (i < activeDots) 3.dp.toPx() else 2.2.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DotMatrixText(
                text = timeLabel,
                dotSize = 4.dp,
                dotGap = 2.dp,
                charGap = 6.dp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = NerdPalette.TextSecondary
            )
        }
    }
}

/**
 * Single-accent bar chart for weekly Focus insights.
 */
@Composable
fun SingleAccentBarChart(
    bars: List<Pair<String, Float>>,
    highlightIndex: Int,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 104.dp
) {
    val accent = NerdPalette.LimeAccent
    val neutral = Color(0x28FFFFFF)
    val maxVal = (bars.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
        ) {
            if (bars.isEmpty()) return@Canvas
            val slotWidth = size.width / bars.size
            val barWidth = (slotWidth * 0.52f).coerceAtMost(24.dp.toPx())
            val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())

            bars.forEachIndexed { index, (_, value) ->
                val ratio = (value / maxVal).coerceIn(0.08f, 1f)
                val barHeight = size.height * ratio
                val left = index * slotWidth + (slotWidth - barWidth) / 2f
                val top = size.height - barHeight
                drawRoundRect(
                    color = if (index == highlightIndex) accent else neutral,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEach { (label, _) ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }
    }
}

private val DOT_FONT: Map<Char, List<String>> = mapOf(
    '0' to listOf(" ### ", "#   #", "#  ##", "# # #", "##  #", "#   #", " ### "),
    '1' to listOf("  #  ", " ##  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### "),
    '2' to listOf(" ### ", "#   #", "    #", "  ## ", " #   ", "#    ", "#####"),
    '3' to listOf(" ### ", "#   #", "    #", "  ## ", "    #", "#   #", " ### "),
    '4' to listOf("   # ", "  ## ", " # # ", "#  # ", "#####", "   # ", "   # "),
    '5' to listOf("#####", "#    ", "#### ", "    #", "    #", "#   #", " ### "),
    '6' to listOf(" ### ", "#    ", "#### ", "#   #", "#   #", "#   #", " ### "),
    '7' to listOf("#####", "    #", "   # ", "  #  ", " #   ", " #   ", " #   "),
    '8' to listOf(" ### ", "#   #", "#   #", " ### ", "#   #", "#   #", " ### "),
    '9' to listOf(" ### ", "#   #", "#   #", " ####", "    #", "   # ", " ### "),
    ':' to listOf("  ", "  ", "##", "  ", "##", "  ", "  "),
    'D' to listOf("#### ", "#   #", "#   #", "#   #", "#   #", "#   #", "#### "),
    'M' to listOf("#   #", "## ##", "# # #", "#   #", "#   #", "#   #", "#   #"),
    ' ' to listOf("  ", "  ", "  ", "  ", "  ", "  ", "  ")
)
