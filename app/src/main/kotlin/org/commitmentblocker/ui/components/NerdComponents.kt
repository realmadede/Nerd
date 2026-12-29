package org.commitmentblocker.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.composed
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.commitmentblocker.ui.theme.BarlowCondensed
import org.commitmentblocker.ui.theme.NerdPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalNerdBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }
val LocalScrollingContentBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Elastic liquid rubber-band stretch for vertical scrollable containers (LazyColumn / Column):
 * stretches smoothly from the top edge when pulling down and from the bottom edge when pulling up,
 * then springs back cleanly on release.
 */
fun Modifier.liquidVerticalOverscrollStretch(
    maxPullPx: Float = 160f,
    maxScaleDelta: Float = 0.065f
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val overscroll = remember { Animatable(0f) }

    val connection = remember(maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val current = overscroll.value
                // If user reverses direction while stretched, unwind the stretch before scrolling
                if ((current > 0f && available.y < 0f) || (current < 0f && available.y > 0f)) {
                    val next = if (current > 0f) {
                        (current + available.y * 0.45f).coerceAtLeast(0f)
                    } else {
                        (current + available.y * 0.45f).coerceAtMost(0f)
                    }
                    scope.launch { overscroll.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                val resistance = 1f - (abs(overscroll.value) / maxPullPx).coerceIn(0f, 0.85f)
                val next = (overscroll.value + available.y * 0.38f * resistance)
                    .coerceIn(-maxPullPx, maxPullPx)
                scope.launch { overscroll.snapTo(next) }
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (overscroll.value != 0f) {
                    overscroll.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 340f)
                    )
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (overscroll.value != 0f) {
                    overscroll.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 340f)
                    )
                }
                return Velocity.Zero
            }
        }
    }

    val pull = overscroll.value
    val fraction = (abs(pull) / maxPullPx).coerceIn(0f, 1f)
    this
        .nestedScroll(connection)
        .graphicsLayer {
            transformOrigin = if (pull >= 0f) TransformOrigin(0.5f, 0f) else TransformOrigin(0.5f, 1f)
            scaleY = 1f + fraction * maxScaleDelta
            translationY = pull * 0.28f
        }
}

/**
 * Full-screen atmospheric obsidian backdrop captured into a live [LayerBackdrop],
 * and provides [LocalContentColor] = [NerdPalette.TextPrimary] so text & icons are
 * always crisp white on every glass surface.
 */
@Composable
fun NerdGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val backgroundBackdrop = rememberLayerBackdrop()

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backgroundBackdrop)
                .background(NerdPalette.ObsidianBg)
                .drawBehind {
                    // Ultra-subtle cool-graphite OLED sheen so Liquid Glass retains crisp refraction
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x241B222C), Color(0x0A0E1217), Color.Transparent),
                            center = Offset(size.width * 0.22f, size.height * 0.10f),
                            radius = size.width * 0.88f
                        ),
                        radius = size.width * 0.88f,
                        center = Offset(size.width * 0.22f, size.height * 0.10f)
                    )
                }
        )

        CompositionLocalProvider(
            LocalNerdBackdrop provides backgroundBackdrop,
            LocalContentColor provides NerdPalette.TextPrimary
        ) {
            content()
        }
    }
}

/**
 * Real optical Liquid Glass surface powered by AndroidLiquidGlass (`io.github.kyant0:backdrop`).
 * Samples the live backdrop with vibrancy, blur, SDF lens refraction, and chromatic aberration.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    tintColor: Color = Color(0xFF16181C),
    tintStrength: Float = 0.52f,
    blurRadius: Dp = 12.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 24.dp,
    showBorder: Boolean = true,
    backdropOverride: Backdrop? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val activeBackdrop = backdropOverride ?: LocalNerdBackdrop.current
    val shape = RoundedCornerShape(cornerRadius)

    val topRimBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF383C40), Color(0xFF2F3336), Color(0xFF232629))
    )

    val glassModifier = if (activeBackdrop != null) {
        Modifier
            .drawBackdrop(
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
                    val baseAlpha = tintStrength.coerceIn(0.18f, 0.94f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                tintColor.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(0.96f)),
                                if (showBorder) {
                                    Color(0xFF0E1013).copy(alpha = (baseAlpha + 0.24f).coerceAtMost(0.96f))
                                } else {
                                    tintColor.copy(alpha = (baseAlpha + 0.20f).coerceAtMost(0.96f))
                                }
                            )
                        )
                    )
                }
            )
            .let { if (showBorder) it.border(0.9.dp, topRimBrush, shape) else it }
    } else {
        Modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        tintColor.copy(alpha = 0.92f),
                        if (showBorder) Color(0xF00E1013) else tintColor.copy(alpha = 0.96f)
                    )
                )
            )
            .let { if (showBorder) it.border(0.9.dp, topRimBrush, shape) else it }
    }

    Box(
        modifier = modifier.then(glassModifier),
        content = content
    )
}

/**
 * Tactile spring-animated primary pill button (squashes slightly on press with haptic feedback).
 */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapPulse by remember { mutableStateOf(false) }
    val stretched = (pressed || tapPulse) && enabled

    val scaleX by animateFloatAsState(
        targetValue = if (stretched) 1.11f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "pillScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (stretched) 0.87f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "pillScaleY"
    )

    val bgColor = when {
        !enabled -> Color(0xFF202327)
        destructive -> Color(0x28F4212E)
        accent -> NerdPalette.PrimaryCtaBg
        else -> NerdPalette.PrimaryCtaBg
    }
    val fgColor = when {
        !enabled -> NerdPalette.TextMuted
        destructive -> NerdPalette.Danger
        else -> NerdPalette.PrimaryCtaFg
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .height(44.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (tapPulse) return@clickable
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    tapPulse = true
                    delay(95L)
                    tapPulse = false
                    onClick()
                }
            }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(6.dp))
                }
                Text(text = text, style = MaterialTheme.typography.labelLarge, color = fgColor, maxLines = 1)
                if (trailing != null) {
                    Spacer(Modifier.width(6.dp))
                    trailing()
                }
            }
        }
    }
}

/**
 * Tactile, compact Liquid Glass pill button.
 * Wraps its content width cleanly (or centers cleanly when fillMaxWidth is passed) and
 * responds to both quick taps and presses with bouncy liquid squash-and-stretch + glass refraction + haptic feedback.
 */
@Composable
fun GlassOutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapPulse by remember { mutableStateOf(false) }
    val stretched = (pressed || tapPulse) && enabled

    val scaleX by animateFloatAsState(
        targetValue = if (stretched) 1.11f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "glassBtnScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (stretched) 0.87f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "glassBtnScaleY"
    )

    LiquidGlassSurface(
        modifier = modifier
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .height(44.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (tapPulse) return@clickable
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    tapPulse = true
                    delay(95L)
                    tapPulse = false
                    onClick()
                }
            },
        cornerRadius = 22.dp,
        tintColor = if (stretched) Color(0xFF2B2F36) else Color(0xFF202327),
        tintStrength = if (stretched) 0.86f else 0.78f,
        blurRadius = 10.dp,
        refractionHeight = if (stretched) 22.dp else 11.dp,
        refractionAmount = if (stretched) 42.dp else 20.dp,
        showBorder = false
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) NerdPalette.TextPrimary else NerdPalette.TextMuted,
                    maxLines = 1
                )
                if (trailing != null) {
                    Spacer(Modifier.width(4.dp))
                    trailing()
                }
            }
        }
    }
}

/**
 * Press-and-hold Liquid Glass pill button matching [GlassOutlinedPillButton] optics and spring physics.
 * Fills at 120Hz with a refractive liquid wash while held, ticks rhythmically on each second,
 * springs smoothly back on early release, and fires [onCompletedHold] on full completion.
 */
@Composable
fun LiquidGlassHoldButton(
    idleText: String,
    holdDurationMs: Long = 3_000L,
    onCompletedHold: () -> Unit,
    modifier: Modifier = Modifier,
    fillColor: Color = NerdPalette.Danger,
    leading: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnCompleted by rememberUpdatedState(onCompletedHold)
    val holdProgress = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }

    val progress = holdProgress.value
    val totalSeconds = (holdDurationMs / 1000L).toInt().coerceAtLeast(1)
    val remainingSeconds = ceil((1f - progress) * (holdDurationMs / 1000f))
        .toInt()
        .coerceIn(1, totalSeconds)

    // Subtle rhythmic haptic tick as each second counts down while holding
    LaunchedEffect(isHolding, remainingSeconds) {
        if (isHolding && remainingSeconds < totalSeconds) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val scaleX by animateFloatAsState(
        targetValue = if (isHolding) 1.035f + progress * 0.025f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 340f),
        label = "holdBtnScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (isHolding) 0.93f - progress * 0.03f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 340f),
        label = "holdBtnScaleY"
    )

    LiquidGlassSurface(
        modifier = modifier
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .height(44.dp)
            .clip(CircleShape)
            .pointerInput(holdDurationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isHolding = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    var completed = false
                    val holdJob = scope.launch {
                        val remainingMs = ((1f - holdProgress.value) * holdDurationMs)
                            .toLong()
                            .coerceAtLeast(1L)
                        holdProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = remainingMs.toInt(),
                                easing = LinearEasing
                            )
                        )
                        completed = true
                        isHolding = false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnCompleted()
                        holdProgress.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (!completed) {
                        holdJob.cancel()
                        isHolding = false
                        scope.launch {
                            holdProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
                            )
                        }
                    }
                }
            },
        cornerRadius = 22.dp,
        tintColor = if (isHolding) Color(0xFF2B2F36) else Color(0xFF202327),
        tintStrength = if (isHolding) 0.86f else 0.78f,
        blurRadius = 10.dp,
        refractionHeight = if (isHolding) 22.dp else 11.dp,
        refractionAmount = if (isHolding) 42.dp else 20.dp,
        showBorder = false
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (progress > 0.001f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillWidth = (size.width * progress).coerceIn(0f, size.width)
                    if (fillWidth > 0.5f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    fillColor.copy(alpha = 0.22f),
                                    fillColor.copy(alpha = 0.44f),
                                    fillColor.copy(alpha = 0.62f)
                                ),
                                startX = 0f,
                                endX = fillWidth
                            ),
                            topLeft = Offset.Zero,
                            size = Size(fillWidth, size.height)
                        )
                        // Subtle top liquid specular sheen across filled area
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = size.height * 0.48f
                            ),
                            topLeft = Offset.Zero,
                            size = Size(fillWidth, size.height * 0.48f)
                        )
                        // Bright soft leading crest edge while filling
                        if (progress < 0.99f) {
                            val crestWidth = 2.5.dp.toPx()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        fillColor.copy(alpha = 0.88f),
                                        Color.White.copy(alpha = 0.55f)
                                    ),
                                    startX = (fillWidth - crestWidth * 2f).coerceAtLeast(0f),
                                    endX = fillWidth
                                ),
                                topLeft = Offset((fillWidth - crestWidth * 2f).coerceAtLeast(0f), 0f),
                                size = Size(crestWidth * 2f, size.height)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val contentTint = if (isHolding) NerdPalette.TextPrimary else NerdPalette.TextSecondary
                CompositionLocalProvider(LocalContentColor provides contentTint) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isHolding) "Hold · ${remainingSeconds}s" else idleText,
                        style = MaterialTheme.typography.labelLarge,
                        color = contentTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Circular Liquid Glass icon button (for modal X close buttons, +/- steppers, and DND button)
 * with bouncy liquid stretch-pulse on tap/press and haptic tick.
 */
@Composable
fun LiquidGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapPulse by remember { mutableStateOf(false) }
    val stretched = (pressed || tapPulse) && enabled

    val scaleX by animateFloatAsState(
        targetValue = if (stretched) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "iconBtnScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (stretched) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "iconBtnScaleY"
    )

    LiquidGlassSurface(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (tapPulse) return@clickable
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    tapPulse = true
                    delay(95L)
                    tapPulse = false
                    onClick()
                }
            },
        cornerRadius = size / 2f,
        tintColor = if (stretched) Color(0xFF2B2F36) else Color(0xFF202327),
        tintStrength = if (stretched) 0.86f else 0.78f,
        blurRadius = 8.dp,
        refractionHeight = if (stretched) 18.dp else 10.dp,
        refractionAmount = if (stretched) 34.dp else 18.dp,
        showBorder = false
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Dynamic iOS 26-style Liquid Glass Bottom Tab Dock:
 * - Floating refractive glass bar capturing live scrolling content underneath
 * - Interactive sliding Liquid Glass lens indicator that smoothly springs AND physically
 *   stretches horizontally (liquid jelly squash-and-stretch) when switching tabs or dragging!
 * - Supports both tapping any tab AND dragging your finger across the dock.
 */
data class GlassTabItem(
    val label: String,
    val icon: ImageVector,
    val animatedKind: DockIconKind? = null
)

@Composable
fun LiquidGlassBottomDock(
    tabs: List<GlassTabItem>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    scrollingContentBackdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val animatedIndex = remember { Animatable(selectedIndex.toFloat()) }
    val iconTriggers = remember(tabs.size) { androidx.compose.runtime.mutableStateListOf(*Array(tabs.size) { 0 }) }
    var lastTriggeredIndex by remember { mutableStateOf(selectedIndex) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityStretch by remember { mutableFloatStateOf(0f) }
    var overscrollPull by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(selectedIndex) {
        if (selectedIndex != lastTriggeredIndex && selectedIndex in iconTriggers.indices) {
            lastTriggeredIndex = selectedIndex
            iconTriggers[selectedIndex] = iconTriggers[selectedIndex] + 1
        }
        if (!isDragging) {
            animatedIndex.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.56f,
                    stiffness = 320f
                )
            )
        }
    }

    // Dynamic elastic stretch for both the outer glass dock and the sliding liquid lens pill
    val distanceToTarget = abs(animatedIndex.value - selectedIndex.toFloat())
    val targetStretch = (distanceToTarget * 0.38f + if (isDragging) 0.16f else 0f + dragVelocityStretch)
        .coerceIn(0f, 0.38f)
    val smoothStretch by animateFloatAsState(
        targetValue = targetStretch,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 340f),
        label = "dockLensStretch"
    )
    val smoothDockScaleX by animateFloatAsState(
        targetValue = if (isDragging) 1.032f + abs(overscrollPull) * 0.03f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 320f),
        label = "dockOuterScaleX"
    )
    val smoothDockScaleY by animateFloatAsState(
        targetValue = if (isDragging) 0.955f - abs(overscrollPull) * 0.02f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 320f),
        label = "dockOuterScaleY"
    )
    val smoothOverscrollPx by animateFloatAsState(
        targetValue = overscrollPull * 18f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 300f),
        label = "dockOverscrollPx"
    )
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val lensScaleX = 1f + smoothStretch
    val lensScaleY = (1f - smoothStretch * 0.28f).coerceAtLeast(0.84f)

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .graphicsLayer {
                scaleX = smoothDockScaleX
                scaleY = smoothDockScaleY
                translationX = smoothOverscrollPx
            },
        cornerRadius = 33.dp,
        tintColor = Color(0xFF101215),
        tintStrength = 0.72f,
        blurRadius = 10.dp,
        refractionHeight = 20.dp,
        refractionAmount = 36.dp,
        backdropOverride = scrollingContentBackdrop
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp)
                .pointerInput(tabs.size) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            overscrollPull = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDragEnd = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            overscrollPull = 0f
                            val snapped = animatedIndex.value.roundToInt().coerceIn(0, tabs.lastIndex)
                            currentOnSelectTab(snapped)
                            scope.launch {
                                animatedIndex.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.52f, stiffness = 360f)
                                )
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            overscrollPull = 0f
                            scope.launch {
                                animatedIndex.animateTo(currentSelectedIndex.toFloat())
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val tabWidthPx = size.width.toFloat() / tabs.size
                            if (tabWidthPx > 0f) {
                                dragVelocityStretch = (abs(dragAmount) / 28f).coerceIn(0f, 0.28f)
                                val rawNext = animatedIndex.value + dragAmount / tabWidthPx
                                val clamped = rawNext.coerceIn(0f, tabs.lastIndex.toFloat())
                                overscrollPull = when {
                                    rawNext < 0f -> (overscrollPull + dragAmount / (tabWidthPx * 2f)).coerceIn(-1f, 0f)
                                    rawNext > tabs.lastIndex.toFloat() -> (overscrollPull + dragAmount / (tabWidthPx * 2f)).coerceIn(0f, 1f)
                                    else -> 0f
                                }
                                scope.launch { animatedIndex.snapTo(clamped) }
                                val nearest = clamped.roundToInt().coerceIn(0, tabs.lastIndex)
                                if (nearest != currentSelectedIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelectTab(nearest)
                                }
                            }
                        }
                    )
                }
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorOffsetX = tabWidth * animatedIndex.value

            // Dynamic stretching Liquid Glass lens pill sliding between tabs
            LiquidGlassSurface(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetX.roundToPx(), 0) }
                    .width(tabWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    },
                cornerRadius = 28.dp,
                tintColor = Color(0xFF23272D),
                tintStrength = if (isDragging || distanceToTarget > 0.05f) 0.88f else 0.80f,
                blurRadius = 4.dp,
                refractionHeight = if (isDragging || distanceToTarget > 0.05f) 24.dp else 14.dp,
                refractionAmount = if (isDragging || distanceToTarget > 0.05f) 44.dp else 26.dp,
                showBorder = false,
                backdropOverride = scrollingContentBackdrop
            ) {}

            // Tab icons & labels sitting over the sliding liquid pill
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val proximity = (1f - abs(animatedIndex.value - idx)).coerceIn(0f, 1f)
                    val iconScale = 1f + proximity * 0.12f
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (idx in iconTriggers.indices) {
                                    lastTriggeredIndex = idx
                                    iconTriggers[idx] = iconTriggers[idx] + 1
                                }
                                if (selectedIndex != idx) {
                                    onSelectTab(idx)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        val iconTint = if (proximity > 0.5f) Color.White else NerdPalette.TextSecondary
                        if (tab.animatedKind != null) {
                            AnimatedDockIcon(
                                kind = tab.animatedKind,
                                trigger = iconTriggers.getOrElse(idx) { 0 },
                                tint = iconTint,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                modifier = Modifier
                                    .size(19.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                                tint = iconTint
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (proximity > 0.5f) Color.White else NerdPalette.TextSecondary,
                            maxLines = 1
                        )
                        if (proximity > 0.5f) {
                            Spacer(Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(NerdPalette.LimeAccent)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dynamic stretching Liquid Glass segmented pill selector matching [LiquidGlassBottomDock]:
 * supports both tap and horizontal drag with spring physics, liquid stretch, refractive lens
 * intensification in motion, and haptic ticks.
 */
@Composable
fun LiquidGlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val clampedSelected = selectedIndex.coerceIn(0, options.lastIndex)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val animatedIndex = remember { Animatable(clampedSelected.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityStretch by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(clampedSelected) {
        if (!isDragging) {
            animatedIndex.animateTo(
                targetValue = clampedSelected.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 340f
                )
            )
        }
    }

    val currentSelected by rememberUpdatedState(clampedSelected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val distanceToTarget = abs(animatedIndex.value - clampedSelected.toFloat())
    val stretchFactor = (distanceToTarget * 0.34f + if (isDragging) 0.14f else 0f + dragVelocityStretch)
        .coerceIn(0f, 0.32f)
    val lensScaleX = 1f + stretchFactor
    val lensScaleY = (1f - stretchFactor * 0.24f).coerceAtLeast(0.88f)
    val inMotion = isDragging || distanceToTarget > 0.05f

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        cornerRadius = 23.dp,
        tintColor = Color(0xFF0E1013),
        tintStrength = 0.78f,
        blurRadius = 10.dp,
        refractionHeight = 16.dp,
        refractionAmount = 32.dp,
        showBorder = false
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .pointerInput(options.size, enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDragEnd = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            val snapped = animatedIndex.value.roundToInt().coerceIn(0, options.lastIndex)
                            currentOnSelect(snapped)
                            scope.launch {
                                animatedIndex.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.58f, stiffness = 380f)
                                )
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            scope.launch {
                                animatedIndex.animateTo(currentSelected.toFloat())
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val segWidthPx = size.width.toFloat() / options.size
                            if (segWidthPx > 0f) {
                                dragVelocityStretch = (abs(dragAmount) / 35f).coerceIn(0f, 0.22f)
                                val nextVal = (animatedIndex.value + dragAmount / segWidthPx)
                                    .coerceIn(0f, options.lastIndex.toFloat())
                                scope.launch { animatedIndex.snapTo(nextVal) }
                                val nearest = nextVal.roundToInt().coerceIn(0, options.lastIndex)
                                if (nearest != currentSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(nearest)
                                }
                            }
                        }
                    )
                }
        ) {
            val segWidth = maxWidth / options.size
            val indicatorOffsetX = segWidth * animatedIndex.value

            // Dynamic stretching Liquid Glass lens pill sliding between modes
            LiquidGlassSurface(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetX.roundToPx(), 0) }
                    .width(segWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    },
                cornerRadius = 19.dp,
                tintColor = Color(0xFF262A30),
                tintStrength = if (inMotion) 0.90f else 0.82f,
                blurRadius = 4.dp,
                refractionHeight = if (inMotion) 22.dp else 12.dp,
                refractionAmount = if (inMotion) 42.dp else 24.dp,
                showBorder = false
            ) {}

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, label ->
                    val proximity = (1f - abs(animatedIndex.value - idx)).coerceIn(0f, 1f)
                    val labelScale = 1f + proximity * 0.06f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                enabled = enabled,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (clampedSelected != idx) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (proximity > 0.5f) NerdPalette.TextPrimary else NerdPalette.TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                scaleX = labelScale
                                scaleY = labelScale
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dynamic stretching Liquid Glass 7-day selector for the Weekly Timetable, matching
 * [LiquidGlassSegmentedControl] and [LiquidGlassBottomDock]: supports tap + horizontal
 * finger scrubbing with spring physics, liquid squash-and-stretch, refractive lens boost
 * in motion, proximity letter scaling, Today accenting, and class indicator dots.
 */
@Composable
fun LiquidGlassDayStrip(
    dayLetters: List<String>,
    selectedIndex: Int,
    todayIndex: Int,
    activeDotIndices: Set<Int>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (dayLetters.isEmpty()) return
    val clampedSelected = selectedIndex.coerceIn(0, dayLetters.lastIndex)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val animatedIndex = remember { Animatable(clampedSelected.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityStretch by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(clampedSelected) {
        if (!isDragging) {
            animatedIndex.animateTo(
                targetValue = clampedSelected.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 340f
                )
            )
        }
    }

    val currentSelected by rememberUpdatedState(clampedSelected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val distanceToTarget = abs(animatedIndex.value - clampedSelected.toFloat())
    val stretchFactor = (distanceToTarget * 0.22f + if (isDragging) 0.14f else 0f + dragVelocityStretch)
        .coerceIn(0f, 0.30f)
    val lensScaleX = 1f + stretchFactor
    val lensScaleY = (1f - stretchFactor * 0.22f).coerceAtLeast(0.88f)
    val inMotion = isDragging || distanceToTarget > 0.05f

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF0E1013),
        tintStrength = 0.78f,
        blurRadius = 10.dp,
        refractionHeight = 16.dp,
        refractionAmount = 32.dp,
        showBorder = false
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .pointerInput(dayLetters.size) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDragEnd = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            val snapped = animatedIndex.value.roundToInt().coerceIn(0, dayLetters.lastIndex)
                            currentOnSelect(snapped)
                            scope.launch {
                                animatedIndex.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.58f, stiffness = 380f)
                                )
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            dragVelocityStretch = 0f
                            scope.launch {
                                animatedIndex.animateTo(currentSelected.toFloat())
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val segWidthPx = size.width.toFloat() / dayLetters.size
                            if (segWidthPx > 0f) {
                                dragVelocityStretch = (abs(dragAmount) / 32f).coerceIn(0f, 0.22f)
                                val nextVal = (animatedIndex.value + dragAmount / segWidthPx)
                                    .coerceIn(0f, dayLetters.lastIndex.toFloat())
                                scope.launch { animatedIndex.snapTo(nextVal) }
                                val nearest = nextVal.roundToInt().coerceIn(0, dayLetters.lastIndex)
                                if (nearest != currentSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(nearest)
                                }
                            }
                        }
                    )
                }
        ) {
            val segWidth = maxWidth / dayLetters.size
            val indicatorOffsetX = segWidth * animatedIndex.value

            // Dynamic stretching refractive Liquid Glass lens pill sliding between days
            LiquidGlassSurface(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetX.roundToPx(), 0) }
                    .width(segWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    },
                cornerRadius = 18.dp,
                tintColor = Color(0xFF262A30),
                tintStrength = if (inMotion) 0.90f else 0.82f,
                blurRadius = 4.dp,
                refractionHeight = if (inMotion) 22.dp else 12.dp,
                refractionAmount = if (inMotion) 42.dp else 24.dp,
                showBorder = false
            ) {}

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dayLetters.forEachIndexed { idx, letter ->
                    val proximity = (1f - abs(animatedIndex.value - idx)).coerceIn(0f, 1f)
                    val labelScale = 1f + proximity * 0.08f
                    val isToday = idx == todayIndex
                    val hasClasses = idx in activeDotIndices
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (clampedSelected != idx) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                proximity > 0.5f -> NerdPalette.TextPrimary
                                isToday -> NerdPalette.LimeAccent
                                else -> NerdPalette.TextSecondary
                            },
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                scaleX = labelScale
                                scaleY = labelScale
                            }
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !hasClasses -> Color.Transparent
                                        proximity > 0.5f -> NerdPalette.LimeAccent
                                        else -> NerdPalette.LimeAccent.copy(alpha = 0.75f)
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}

/**
 * Glisse / iOS-style morphing Liquid Glass Menu that grows smoothly out of its anchor pill
 * with spring animation and real optical backdrop refraction (replacing static Material DropdownMenu).
 */
@Composable
fun <T> LiquidGlassMenuPopup(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<T>,
    selectedItem: T,
    itemLabel: (T) -> String,
    itemSublabel: ((T) -> String)? = null,
    onSelect: (T) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val contentBackdrop = LocalScrollingContentBackdrop.current ?: LocalNerdBackdrop.current

    if (expanded) {
        Popup(
            alignment = Alignment.TopEnd,
            offset = IntOffset(0, 118),
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)
        ) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.72f,
                    transformOrigin = TransformOrigin(0.85f, 0f),
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
                ) + expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f)
                ),
                exit = fadeOut() + scaleOut(
                    targetScale = 0.78f,
                    transformOrigin = TransformOrigin(0.85f, 0f)
                ) + shrinkVertically(shrinkTowards = Alignment.Top)
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.width(236.dp),
                    cornerRadius = 22.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.92f,
                    blurRadius = 30.dp,
                    refractionHeight = 14.dp,
                    refractionAmount = 24.dp,
                    backdropOverride = contentBackdrop
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xEB16181C), RoundedCornerShape(22.dp))
                            .padding(6.dp)
                    ) {
                        items.forEachIndexed { idx, item ->
                            val isSelected = item == selectedItem
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) Color(0xFF202327) else Color.Transparent)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(item)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = itemLabel(item),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) NerdPalette.LimeAccent else NerdPalette.TextPrimary
                                )
                                if (itemSublabel != null) {
                                    Text(
                                        text = itemSublabel(item),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                            }
                            if (idx < items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    color = Color(0xFF2F3336)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Nerd brand mark: the same double-struck "ℕ" as the launcher icon. The coordinates are copied from
 * `ic_launcher_foreground.xml` (glyph box x 36..72, y 35..73 of its 108 viewport) so the two can't drift.
 */
@Composable
fun NerdBrandMark(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier = modifier.size(size)) {
        val glyphW = 36f
        val glyphH = 38f
        val scale = minOf(this.size.width / glyphW, this.size.height / glyphH)
        val dx = (this.size.width - glyphW * scale) / 2f
        val dy = (this.size.height - glyphH * scale) / 2f
        fun x(v: Float) = dx + (v - 36f) * scale
        fun y(v: Float) = dy + (v - 35f) * scale

        val leftBar = Path().apply {
            moveTo(x(36f), y(35f)); lineTo(x(40f), y(35f)); lineTo(x(40f), y(73f)); lineTo(x(36f), y(73f)); close()
        }
        val rightBar = Path().apply {
            moveTo(x(68f), y(35f)); lineTo(x(72f), y(35f)); lineTo(x(72f), y(73f)); lineTo(x(68f), y(73f)); close()
        }
        val diagonal = Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            moveTo(x(36f), y(35f)); lineTo(x(47.5f), y(35f)); lineTo(x(72f), y(73f)); lineTo(x(60.5f), y(73f)); close()
            moveTo(x(41.0f), y(38.4f)); lineTo(x(46.9f), y(38.4f)); lineTo(x(67.0f), y(69.6f)); lineTo(x(61.1f), y(69.6f)); close()
        }
        drawPath(leftBar, color = NerdPalette.TextPrimary)
        drawPath(rightBar, color = NerdPalette.TextPrimary)
        drawPath(diagonal, color = NerdPalette.TextPrimary)
    }
}

/**
 * Glisse-style Liquid Glass Modal:
 * Centered translucent glass panel with title bar + circular glass close button,
 * scrollable body, and right-aligned pill footer actions (replaces legacy Material AlertDialog).
 */
@Composable
fun LiquidGlassModal(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    confirmEnabled: Boolean = true,
    confirmAccent: Boolean = true,
    onConfirm: () -> Unit,
    cancelText: String? = "Cancel",
    content: @Composable () -> Unit
) {
    val contentBackdrop = LocalScrollingContentBackdrop.current ?: LocalNerdBackdrop.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x8A000000))
                .imePadding()
                .navigationBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.88f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
                )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    cornerRadius = 26.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.88f,
                    blurRadius = 26.dp,
                    refractionHeight = 16.dp,
                    refractionAmount = 26.dp,
                    backdropOverride = contentBackdrop
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Title bar with dynamic stretching circular Liquid Glass close button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = NerdPalette.TextPrimary
                            )
                            LiquidGlassIconButton(
                                size = 34.dp,
                                onClick = onDismiss
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    modifier = Modifier.size(16.dp),
                                    tint = NerdPalette.TextPrimary
                                )
                            }
                        }

                        content()

                        Spacer(Modifier.height(2.dp))

                        // Right-aligned pill footer matching Glisse Modal
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (cancelText != null) {
                                GlassOutlinedPillButton(
                                    text = cancelText,
                                    onClick = onDismiss
                                )
                            }
                            GlassPillButton(
                                text = confirmText,
                                enabled = confirmEnabled,
                                accent = confirmAccent,
                                onClick = onConfirm
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tactile Liquid Glass selectable chip (for Focus presets, Expense categories, Duration presets)
 * with bouncy spring stretch on tap/press and haptic tick.
 */
@Composable
fun GlassStretchChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapPulse by remember { mutableStateOf(false) }
    val stretched = pressed || tapPulse

    val scaleX by animateFloatAsState(
        targetValue = if (stretched) 1.11f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "chipScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (stretched) 0.87f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
        label = "chipScaleY"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .height(height)
            .clip(CircleShape)
            .background(
                when {
                    selected -> Color(0x241D9BF0)
                    stretched -> Color(0xFF2B2F36)
                    else -> Color(0xFF202327)
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    tapPulse = true
                    delay(110L)
                    tapPulse = false
                }
                onClick()
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
            maxLines = 1
        )
    }
}

/**
 * Glisse-style compact Liquid Glass destructive confirmation dialog:
 * Title + concise warning + equal-width Cancel & coral-red Delete pills with bouncy liquid stretch.
 */
@Composable
fun LiquidGlassDestructiveDialog(
    title: String,
    description: String = "This item will be deleted immediately. You can't undo this action.",
    confirmText: String = "Delete",
    cancelText: String = "Cancel",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val contentBackdrop = LocalScrollingContentBackdrop.current ?: LocalNerdBackdrop.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x70000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.86f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)
                )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 316.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    cornerRadius = 26.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.90f,
                    blurRadius = 28.dp,
                    refractionHeight = 16.dp,
                    refractionAmount = 28.dp,
                    backdropOverride = contentBackdrop
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = NerdPalette.TextPrimary
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassOutlinedPillButton(
                                text = cancelText,
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            )
                            GlassPillButton(
                                text = confirmText,
                                destructive = true,
                                onClick = onConfirm,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Glisse-style compact rounded glass checkbox with spring stretch-pulse on toggle.
 */
@Composable
fun GlisseCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapPulse by remember { mutableStateOf(false) }
    val stretched = pressed || tapPulse

    val scaleX by animateFloatAsState(
        targetValue = if (stretched) 1.16f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 360f),
        label = "chkScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (stretched) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 360f),
        label = "chkScaleY"
    )

    Box(
        modifier = modifier
            .size(22.dp)
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .clip(RoundedCornerShape(6.dp))
            .background(if (checked) NerdPalette.LimeAccent else Color(0x28FFFFFF))
            .border(
                width = 1.dp,
                color = if (checked) Color(0x66FFFFFF) else Color(0x45FFFFFF),
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    tapPulse = true
                    delay(110L)
                    tapPulse = false
                }
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = NerdPalette.OnAccent
            )
        }
    }
}

/**
 * Triggers a rapid, high-frequency error vibration burst on the device when an incorrect passphrase is entered.
 */
fun triggerErrorVibration(context: Context) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        val timings = longArrayOf(0L, 35L, 25L, 35L, 25L, 35L, 25L, 40L, 25L, 55L)
        val effect = if (vibrator.hasAmplitudeControl()) {
            val amplitudes = intArrayOf(0, 255, 0, 255, 0, 255, 0, 255, 0, 255)
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
        vibrator.vibrate(effect)
    } catch (_: Exception) {
    }
}

/**
 * Glisse-style sleek pill glass text input field with focus ring, optional trailing icon slot,
 * and optional error highlight + horizontal shake animation with device vibration.
 */
@Composable
fun GlisseGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    shakeTrigger: Int = 0,
    trailingContent: (@Composable () -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            triggerErrorVibration(context)
            val offsets = listOf(-18f, 18f, -15f, 15f, -11f, 11f, -6f, 6f, 0f)
            for (target in offsets) {
                shakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 2600f)
                )
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shakeOffset.value }
            .height(48.dp)
            .clip(CircleShape)
            .background(if (focused) Color(0xFF292E35) else Color(0xFF202327))
            .let { base ->
                if (isError) {
                    base.border(
                        width = 1.2.dp,
                        color = NerdPalette.Danger,
                        shape = CircleShape
                    )
                } else {
                    base
                }
            }
            .padding(start = 16.dp, end = if (trailingContent != null) 8.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NerdPalette.TextSecondary,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NerdPalette.TextPrimary),
                cursorBrush = SolidColor(NerdPalette.TextPrimary),
                keyboardOptions = keyboardOptions,
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(6.dp))
            trailingContent()
        }
    }
}

/**
 * Glisse-style password glass field with built-in show/hide eye toggle, error ring, and shake animation.
 */
@Composable
fun GlissePasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    shakeTrigger: Int = 0
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    GlisseGlassTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (passwordVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        isError = isError,
        shakeTrigger = shakeTrigger,
        trailingContent = {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        passwordVisible = !passwordVisible
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (passwordVisible) "Hide passphrase" else "Show passphrase",
                    tint = if (passwordVisible) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    )
}

/**
 * Clean, crafted Liquid Glass empty state card used across all tabs.
 */
@Composable
fun NerdEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF16181C),
        tintStrength = 0.42f
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0x1EFFFFFF))
                    .border(1.dp, Color(0x2EFFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = NerdPalette.LimeAccent
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = NerdPalette.TextPrimary,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Dynamic camera-style scrolling ruler scrubber:
 * - Tick marks physically glide left/right under the fixed center lime indicator as you drag
 * - Plays crisp wheel-detent haptic vibration (CLOCK_TICK) + subtle mechanical click sound on every minute tick!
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
    val view = LocalView.current
    val accent = NerdPalette.LimeAccent
    val tickColor = Color(0x55FFFFFF)
    val majorTickColor = Color(0xAAFFFFFF)

    // Keep continuous float minutes locally so dragging glides at 120fps without restarting pointerInput
    var continuousMinutes by remember { mutableFloatStateOf(valueMinutes.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(valueMinutes, isDragging) {
        if (!isDragging) {
            continuousMinutes = valueMinutes.toFloat()
        }
    }

    val tickSpacingDp = 9.dp
    val displayMinutes = continuousMinutes.roundToInt().coerceIn(minMinutes, maxMinutes)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(enabled, minMinutes, maxMinutes) {
                if (!enabled) return@pointerInput
                val stepPx = tickSpacingDp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        val snapped = continuousMinutes.roundToInt().coerceIn(minMinutes, maxMinutes)
                        continuousMinutes = snapped.toFloat()
                        latestOnValueChange(snapped)
                    },
                    onDragCancel = {
                        isDragging = false
                        val snapped = continuousMinutes.roundToInt().coerceIn(minMinutes, maxMinutes)
                        continuousMinutes = snapped.toFloat()
                    }
                ) { change, dragAmount ->
                    change.consume()
                    val prevRounded = continuousMinutes.roundToInt().coerceIn(minMinutes, maxMinutes)
                    // 1.35x responsiveness for brisk, smooth camera-dial gliding
                    val nextFloat = (continuousMinutes - (dragAmount / stepPx) * 1.35f)
                        .coerceIn(minMinutes.toFloat(), maxMinutes.toFloat())
                    continuousMinutes = nextFloat
                    val nextRounded = nextFloat.roundToInt().coerceIn(minMinutes, maxMinutes)
                    if (nextRounded != prevRounded) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        view.playSoundEffect(SoundEffectConstants.CLICK)
                        latestOnValueChange(nextRounded)
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
        ) {
            val stepPx = tickSpacingDp.toPx()
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val visibleHalfTicks = (centerX / stepPx).toInt() + 2
            val baseMinute = continuousMinutes.roundToInt()
            val fracOffsetPx = (continuousMinutes - baseMinute) * stepPx

            for (offsetTick in -visibleHalfTicks..visibleHalfTicks) {
                val minuteAtTick = baseMinute + offsetTick
                if (minuteAtTick !in minMinutes..maxMinutes) continue
                val x = centerX + offsetTick * stepPx - fracOffsetPx
                if (x < 0f || x > size.width) continue

                val distFromCenter = abs(x - centerX) / centerX
                val alphaFade = (1f - distFromCenter * 0.72f).coerceIn(0.15f, 1f)
                val isMajor = minuteAtTick % 5 == 0
                val halfH = if (isMajor) 11.dp.toPx() else 6.dp.toPx()

                drawLine(
                    color = (if (isMajor) majorTickColor else tickColor).copy(alpha = alphaFade),
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = if (isMajor) 1.7.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Fixed center lime camera-dial needle
            drawLine(
                color = accent,
                start = Offset(centerX, centerY - 17.dp.toPx()),
                end = Offset(centerX, centerY + 17.dp.toPx()),
                strokeWidth = 2.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${(displayMinutes - 15).coerceAtLeast(minMinutes)}",
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextMuted
            )
            Text(
                text = "$displayMinutes",
                style = MaterialTheme.typography.labelMedium,
                color = NerdPalette.TextPrimary
            )
            Text(
                text = "${(displayMinutes + 15).coerceAtMost(maxMinutes)}",
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextMuted
            )
        }
    }
}

/**
 * Bold Barlow Condensed tabular display numeral renderer used across all watches,
 * countdowns, commitment day counters, Discipline Score, and onboarding cards.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    dotSize: Dp = 5.dp,
    dotGap: Dp = 2.5.dp,
    charGap: Dp = 8.dp,
    activeColor: Color = NerdPalette.TextPrimary,
    @Suppress("UNUSED_PARAMETER")
    inactiveColor: Color = Color(0x16FFFFFF)
) {
    val heightScale = dotSize.value * 7f + dotGap.value * 6f
    val displaySp = (heightScale * 1.68f).sp
    val lineHeightSp = (heightScale * 1.50f).sp
    val trackingSp = (charGap.value * 0.14f).sp

    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = activeColor,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = displaySp,
            lineHeight = lineHeightSp,
            letterSpacing = trackingSp,
            fontFeatureSettings = "tnum",
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
    )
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
    val maxVal = (bars.maxOfOrNull { it.second } ?: 0f).coerceAtLeast(30f)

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
            val minZeroHeight = 7.dp.toPx()

            bars.forEachIndexed { index, (_, value) ->
                val hasActivity = value >= 1f
                val barHeight = if (hasActivity) {
                    (size.height * (value / maxVal).coerceIn(0.14f, 1f))
                } else {
                    minZeroHeight
                }
                val left = index * slotWidth + (slotWidth - barWidth) / 2f
                val top = size.height - barHeight
                val barColor = when {
                    index == highlightIndex && hasActivity -> accent
                    index == highlightIndex -> accent.copy(alpha = 0.45f)
                    else -> neutral
                }
                drawRoundRect(
                    color = barColor,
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
