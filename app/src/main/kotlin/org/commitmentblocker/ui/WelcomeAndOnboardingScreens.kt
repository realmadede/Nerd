package org.commitmentblocker.ui

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdBrandMark
import org.commitmentblocker.ui.theme.NerdPalette

/**
 * 5-screen Liquid Glass Welcome & Onboarding flow for Nerd:
 * 0: Welcome (stacked glass hero card, dot-matrix timer)
 * 1: Immutable Shield overview
 * 2: Focus DND + To-Do + Local Expenses overview
 * 3: Local Name entry (zero accounts, zero telemetry)
 * 4: System Permissions (auto-refreshes checkmarks on ON_RESUME, no Re-check button)
 */
@Composable
fun WelcomeAndOnboardingFlow(
    protectionStatus: DeviceProtectionStatus?,
    hasDndPermission: Boolean,
    onOpenDndSettings: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onCompleteOnboarding: (String) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) {
        step -= 1
    }
    var nameInput by remember { mutableStateOf("") }
    val context = LocalContext.current

    // Immediately re-check Usage Access, DND, and Device Owner whenever user returns from Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Brand Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NerdBrandMark(size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Nerd",
                    style = MaterialTheme.typography.titleLarge,
                    color = NerdPalette.TextPrimary
                )
            }
            if (step < 3) {
                GlassOutlinedPillButton(
                    text = "Skip",
                    onClick = { step = 3 }
                )
            }
        }

        // Step Body
        when (step) {
            0 -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Interactive swipeable 3-card Liquid Glass showcase deck
                    SwipeableWelcomeCardDeck()

                    Spacer(Modifier.height(24.dp))

                    Text(
                        text = "Block the noise.\nOwn your time.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = NerdPalette.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Swipe the cards above to explore Nerd's immutable shield, DND focus timer, and private expenses tracker.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            1 -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 26.dp,
                        tintColor = NerdPalette.IndigoGlassTint,
                        tintStrength = 0.42f
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = NerdPalette.LimeAccent
                            )
                            DotMatrixText(
                                text = "30D",
                                dotSize = 5.dp,
                                dotGap = 2.5.dp,
                                charGap = 7.dp
                            )
                            Text(
                                text = "Once activated, your daily limits and apps cannot be edited, paused, or cancelled until the commitment expires.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = "Commitments that hold",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NerdPalette.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Backed by Android Device Owner suspension so temptation cannot override decisions made with a clear head.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            2 -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 26.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.38f
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.DoNotDisturbOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                    tint = NerdPalette.LimeAccent
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Focus + To-Do with auto DND", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Attach tasks to a timer; notifications stay silent until you finish.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                    tint = NerdPalette.LimeAccent
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Private Expenses Tracker", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Track spending across TZS, USD, EUR, GBP, KES, and UGX strictly offline.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = "100% local, zero telemetry",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NerdPalette.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "No accounts, no cloud servers, and no tracking. Your data never leaves your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            3 -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "What should Nerd call you",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NerdPalette.TextPrimary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Saved locally on this device only. No account required.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                    Spacer(Modifier.height(20.dp))
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tintColor = Color(0xFF202327),
                        tintStrength = 0.80f,
                        showBorder = false
                    ) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { raw ->
                                nameInput = raw.uppercase()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = NerdPalette.TextPrimary),
                            placeholder = {
                                Text(
                                    "Enter your name",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = NerdPalette.TextSecondary
                                )
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = NerdPalette.TextPrimary
                            )
                        )
                    }
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Grant access",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NerdPalette.TextPrimary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Enable Usage Access and Do Not Disturb below. Checkmarks appear automatically the moment you return.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                    Spacer(Modifier.height(20.dp))

                    PermissionGlassRow(
                        title = "Usage Access",
                        subtitle = "Measures active foreground app time",
                        granted = protectionStatus?.isUsageStatsGranted == true,
                        onGrant = {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    PermissionGlassRow(
                        title = "Do Not Disturb Policy",
                        subtitle = "Automatically silences notifications during Focus Mode",
                        granted = hasDndPermission,
                        onGrant = onOpenDndSettings
                    )
                }
            }
        }

        // Bottom indicators + sleek pill controls
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(5) { idx ->
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (idx == step) 22.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (idx == step) NerdPalette.LimeAccent else Color(0x38FFFFFF))
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            when (step) {
                0 -> {
                    GlassPillButton(
                        text = "Get started",
                        onClick = { step = 1 },
                        modifier = Modifier.fillMaxWidth(),
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
                1, 2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = "Back",
                            onClick = { step -= 1 },
                            modifier = Modifier.weight(1f)
                        )
                        GlassPillButton(
                            text = "Next",
                            onClick = { step += 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                3 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = "Back",
                            onClick = { step = 2 },
                            modifier = Modifier.weight(1f)
                        )
                        GlassPillButton(
                            text = "Continue",
                            onClick = { step = 4 },
                            enabled = nameInput.trim().isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = "Back",
                            onClick = { step = 3 },
                            modifier = Modifier.weight(1f)
                        )
                        GlassPillButton(
                            text = "Enter Nerd",
                            onClick = { onCompleteOnboarding(nameInput) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeableWelcomeCardDeck() {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var frontIndex by remember { mutableIntStateOf(0) }
    val dragX = remember { Animatable(0f) }

    val cards = remember {
        listOf(
            WelcomeDeckCardData(
                header = "Deep Focus",
                dotValue = "25:00",
                subtitle = "minutes",
                badge = "Auto DND · Tasks · Habits",
                tint = NerdPalette.PlumGlassTint
            ),
            WelcomeDeckCardData(
                header = "Immutable Shield",
                dotValue = "30D",
                subtitle = "locked commitment",
                badge = "Device Owner · Zero Overrides",
                tint = NerdPalette.IndigoGlassTint
            ),
            WelcomeDeckCardData(
                header = "Private Expenses",
                dotValue = "06",
                subtitle = "currencies (TZS default)",
                badge = "Budgets · PDF Reports · Local",
                tint = NerdPalette.AmberGlassTint
            )
        )
    }

    fun advanceCard(direction: Float) {
        scope.launch {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            dragX.animateTo(direction * 420f, spring(dampingRatio = 0.8f, stiffness = 420f))
            frontIndex = (frontIndex + 1) % cards.size
            dragX.snapTo(0f)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(254.dp),
            contentAlignment = Alignment.Center
        ) {
            // Draw back cards first, front card last
            val drawOrder = listOf(
                (frontIndex + 2) % cards.size to 2,
                (frontIndex + 1) % cards.size to 1,
                frontIndex to 0
            )

            drawOrder.forEach { (cardIdx, stackPos) ->
                val data = cards[cardIdx]
                val isFront = stackPos == 0
                val dragProgress = (abs(dragX.value) / 260f).coerceIn(0f, 1f)

                val targetOffsetX = when (stackPos) {
                    0 -> 0.dp
                    1 -> (-32).dp * (1f - dragProgress * 0.55f)
                    else -> 32.dp * (1f - dragProgress * 0.35f)
                }
                val targetOffsetY = when (stackPos) {
                    0 -> 0.dp
                    1 -> 10.dp * (1f - dragProgress)
                    else -> 12.dp
                }
                val targetRotation = when (stackPos) {
                    0 -> dragX.value / 24f
                    1 -> -7f * (1f - dragProgress)
                    else -> 7f
                }
                val targetScale = when (stackPos) {
                    0 -> 1f
                    1 -> 0.92f + 0.08f * dragProgress
                    else -> 0.88f + 0.04f * dragProgress
                }

                val animatedX by animateDpAsState(targetOffsetX, spring(dampingRatio = 0.72f, stiffness = 360f), label = "cardX")
                val animatedY by animateDpAsState(targetOffsetY, spring(dampingRatio = 0.72f, stiffness = 360f), label = "cardY")
                val animatedScale by animateFloatAsState(targetScale, spring(dampingRatio = 0.72f, stiffness = 360f), label = "cardScale")

                val dragModifier = if (isFront) {
                    Modifier
                        .offset { IntOffset(dragX.value.roundToInt(), 0) }
                        .pointerInput(frontIndex) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (abs(dragX.value) > 130f) {
                                        advanceCard(if (dragX.value > 0f) 1f else -1f)
                                    } else {
                                        scope.launch {
                                            dragX.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 380f))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { dragX.animateTo(0f) }
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                scope.launch { dragX.snapTo(dragX.value + dragAmount) }
                            }
                        }
                        .clickable { advanceCard(-1f) }
                } else {
                    Modifier
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .zIndex((3 - stackPos).toFloat())
                        .offset(x = animatedX, y = animatedY)
                        .then(dragModifier)
                        .size(width = 244.dp, height = 228.dp)
                        .graphicsLayer {
                            scaleX = animatedScale
                            scaleY = animatedScale
                            rotationZ = targetRotation
                        },
                    cornerRadius = 28.dp,
                    tintColor = data.tint,
                    tintStrength = if (isFront) 0.54f else 0.44f
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = data.header,
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.TextSecondary
                            )
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = NerdPalette.TextPrimary
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DotMatrixText(
                                text = data.dotValue,
                                dotSize = 4.5.dp,
                                dotGap = 2.dp,
                                charGap = 6.dp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = data.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x28FFFFFF))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = data.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Swipe card (${frontIndex + 1}/3)",
            style = MaterialTheme.typography.labelSmall,
            color = NerdPalette.TextMuted
        )
    }
}

private data class WelcomeDeckCardData(
    val header: String,
    val dotValue: String,
    val subtitle: String,
    val badge: String,
    val tint: Color
)

@Composable
private fun PermissionGlassRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrant: (() -> Unit)?
) {
    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        tintColor = if (granted) Color(0xFF1F3824) else Color(0xFF1D1E26),
        tintStrength = if (granted) 0.45f else 0.25f
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (granted) NerdPalette.LimeAccent else NerdPalette.TextMuted
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
            }
            if (!granted && onGrant != null) {
                Spacer(Modifier.width(8.dp))
                GlassOutlinedPillButton(text = "Allow", onClick = onGrant)
            }
        }
    }
}
