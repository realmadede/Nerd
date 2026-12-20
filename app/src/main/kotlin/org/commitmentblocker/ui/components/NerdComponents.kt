package org.commitmentblocker.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Native Jetpack Compose AGSL Liquid Glass surface (API 33+ RuntimeShader with
 * specular edge refraction, clean translucent frosted fallback on API 26-32).
 *
 * Used selectively for Nerd's floating bottom bar and hero instrument surfaces
 * without introducing neon glows or hue gradients.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(cornerRadius)
    val baseFill = if (isDark) Color(0xCC1E1E22) else Color(0xD9FFFFFF)
    val borderColor = if (isDark) Color(0x28FFFFFF) else Color(0x1F181816)

    val shaderModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
        Modifier.drawBehind {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Modifier.background(baseFill)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .then(shaderModifier)
            .border(width = 1.dp, color = borderColor, shape = shape),
        content = content
    )
}

private const val LIQUID_GLASS_AGSL = """
    uniform float2 resolution;
    uniform float isDark;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        // Subtle monochrome top specular rim and edge lens sheen
        float topRim = smoothstep(0.35, 0.0, uv.y) * 0.09;
        float bottomShade = smoothstep(0.65, 1.0, uv.y) * 0.06;
        float edgeX = abs(uv.x - 0.5) * 2.0;
        float rimX = smoothstep(0.75, 1.0, edgeX) * 0.04;

        if (isDark > 0.5) {
            float lum = 0.115 + topRim + rimX - bottomShade;
            return half4(lum, lum, lum + 0.008, 0.88);
        } else {
            float lum = 0.96 + topRim * 0.4 - bottomShade * 0.5;
            return half4(lum, lum, lum - 0.008, 0.90);
        }
    }
"""

/**
 * Nerd's signature detail: crisp 5x7 monochrome LED dot-matrix numeral renderer
 * for focus timers, remaining commitment days, and headline metrics.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    dotSize: Dp = 5.dp,
    dotGap: Dp = 2.5.dp,
    charGap: Dp = 8.dp,
    activeColor: Color = MaterialTheme.colorScheme.onSurface,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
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
 * Circular dotted/tick countdown dial (combining the best of reference images 2 and 3).
 */
@Composable
fun RadialFocusDial(
    progress: Float,
    timeLabel: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    dialSize: Dp = 236.dp
) {
    val activeColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)

    Box(
        modifier = modifier.size(dialSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(dialSize)) {
            val tickCount = 48
            val activeTicks = (tickCount * progress.coerceIn(0f, 1f)).toInt()
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension / 2f - 8.dp.toPx()
            val innerR = outerR - 10.dp.toPx()

            for (i in 0 until tickCount) {
                val angleRad = (-90.0 + i * (360.0 / tickCount)) * PI / 180.0
                val cosA = cos(angleRad).toFloat()
                val sinA = sin(angleRad).toFloat()
                val start = Offset(center.x + innerR * cosA, center.y + innerR * sinA)
                val end = Offset(center.x + outerR * cosA, center.y + outerR * sinA)
                drawLine(
                    color = if (i < activeTicks) activeColor else trackColor,
                    start = start,
                    end = end,
                    strokeWidth = if (i % 4 == 0) 3.dp.toPx() else 2.dp.toPx(),
                    cap = StrokeCap.Round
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
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Unslop single-accent bar chart: muted neutral bars with one accented bar for the current/peak item.
 */
@Composable
fun SingleAccentBarChart(
    bars: List<Pair<String, Float>>,
    highlightIndex: Int,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 112.dp
) {
    val accent = MaterialTheme.colorScheme.secondary
    val neutral = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val maxVal = (bars.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
        ) {
            if (bars.isEmpty()) return@Canvas
            val slotWidth = size.width / bars.size
            val barWidth = (slotWidth * 0.56f).coerceAtMost(28.dp.toPx())
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

            bars.forEachIndexed { index, (_, value) ->
                val ratio = (value / maxVal).coerceIn(0.06f, 1f)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
