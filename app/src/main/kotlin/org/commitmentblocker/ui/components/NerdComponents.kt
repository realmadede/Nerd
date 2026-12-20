package org.commitmentblocker.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.commitmentblocker.ui.theme.NerdPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full-screen atmospheric obsidian backdrop that gives every Liquid Glass card,
 * pill, and floating nav bar authentic refractive light & depth behind it.
 */
@Composable
fun NerdGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NerdPalette.ObsidianBg)
            .drawBehind {
                // Subtle deep atmospheric ambient pools behind the glass surfaces
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x362C3778), Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.14f),
                        radius = size.width * 0.85f
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.18f, size.height * 0.14f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2E5C294E), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.42f),
                        radius = size.width * 0.78f
                    ),
                    radius = size.width * 0.78f,
                    center = Offset(size.width * 0.85f, size.height * 0.42f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x266B361D), Color.Transparent),
                        center = Offset(size.width * 0.30f, size.height * 0.84f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.30f, size.height * 0.84f)
                )
            },
        content = content
    )
}

/**
 * Full Liquid Glass surface:
 * - Android 13+ (API 33+): Real AGSL RuntimeShader with Fresnel edge glow,
 *   top-left specular lens sheen, subtle refraction gradient, and glass depth.
 * - Android 8–12 (API 26–32): Layered translucent specular gradient fallback.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    tintColor: Color = Color(0xFF1D1E26),
    tintStrength: Float = 0.28f,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color(0x52FFFFFF),
            Color(0x1CFFFFFF),
            Color(0x0AFFFFFF),
            Color(0x2AFFFFFF)
        ),
        start = Offset(0f, 0f),
        end = Offset(600f, 600f)
    )

    val glassFillModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(FULL_LIQUID_GLASS_AGSL) }
        Modifier.drawBehind {
            shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("tint", tintColor.red, tintColor.green, tintColor.blue, tintStrength)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Modifier.background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    tintColor.copy(alpha = (0.34f + tintStrength * 0.35f).coerceIn(0f, 0.85f)),
                    Color(0xB817181E),
                    Color(0xCC121318)
                )
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .then(glassFillModifier)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
        content = content
    )
}

private const val FULL_LIQUID_GLASS_AGSL = """
    uniform float2 resolution;
    uniform float4 tint;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));

        // Top specular glass catch-light + Fresnel edge lens dispersion
        float topSpecular = smoothstep(0.42, 0.0, uv.y) * 0.14;
        float leftSpecular = smoothstep(0.38, 0.0, uv.x) * 0.06;
        float bottomDepth = smoothstep(0.55, 1.0, uv.y) * 0.07;
        float edgeX = abs(uv.x - 0.5) * 2.0;
        float edgeY = abs(uv.y - 0.5) * 2.0;
        float fresnel = smoothstep(0.65, 1.0, max(edgeX, edgeY)) * 0.09;

        // Subtle curved glass sheen band across upper-left quadrant
        float sheenDist = abs((uv.x * 0.55 + uv.y * 0.85) - 0.32);
        float glassSheen = smoothstep(0.24, 0.0, sheenDist) * 0.055;

        float3 base = float3(0.095, 0.10, 0.125);
        float3 tinted = mix(base, tint.rgb, tint.a * (0.55 + 0.45 * (1.0 - uv.y)));
        float3 finalRgb = tinted + float3(topSpecular + leftSpecular + fresnel + glassSheen - bottomDepth);
        return half4(clamp(finalRgb, 0.0, 1.0), 0.78);
    }
"""

/**
 * Compact, sleek pill primary button (matching reference image proportions).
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
 * Compact, sleek glass outlined pill button.
 */
@Composable
fun GlassOutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        border = BorderStroke(1.dp, Color(0x30FFFFFF)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color(0x1CFFFFFF),
            contentColor = NerdPalette.TextPrimary
        )
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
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
