package org.commitmentblocker.focus

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commitmentblocker.MainActivity
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.WidgetFocusConfig
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.usage.CommitmentAccessibilityService
import javax.inject.Inject

/**
 * Unified full-screen Nerd Liquid Glass block screen used for EVERY enforcement event:
 * daily app limits, Focus mode locks, blocked websites, scheduled lockdowns, Settings guard,
 * and fail-closed verification — sharing the exact same real Compose Liquid Glass template
 * as [MindfulFrictionActivity].
 */
@AndroidEntryPoint
class AppBlockOverlayActivity : ComponentActivity() {

    @Inject lateinit var focusTimerController: FocusTimerController
    @Inject lateinit var preferences: AppPreferencesDataStore

    private var titleState by mutableStateOf("Blocked by Nerd")
    private var subtitleState by mutableStateOf("")
    private var blockKindState by mutableStateOf(KIND_LIMIT)
    private var heroValueState by mutableStateOf("LOCKED")
    private var captionState by mutableStateOf("")
    private var focusConfigState by mutableStateOf(WidgetFocusConfig())
    private var updateNonce by mutableIntStateOf(0)

    private fun readExtras(src: Intent?) {
        titleState = src?.getStringExtra(EXTRA_TITLE) ?: "Blocked by Nerd"
        val target = src?.getStringExtra(EXTRA_TARGET) ?: "This app"
        subtitleState = src?.getStringExtra(EXTRA_SUBTITLE)
            ?: "$target has reached its limit for today. Stay focused until the next reset."
        blockKindState = src?.getStringExtra(EXTRA_BLOCK_KIND) ?: inferKind(titleState)
        heroValueState = src?.getStringExtra(EXTRA_HERO_VALUE)
            ?.takeIf { it.isNotBlank() }
            ?: defaultHeroFor(blockKindState)
        captionState = src?.getStringExtra(EXTRA_COUNTDOWN_CAPTION)
            ?.takeIf { it.isNotBlank() }
            ?: defaultCaptionFor(blockKindState)
        updateNonce++
    }

    private fun goHome() {
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
        CommitmentAccessibilityService.dismissInstantCurtain()
    }

    override fun onResume() {
        super.onResume()
        CommitmentAccessibilityService.dismissInstantCurtain()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        readExtras(intent)

        setContent {
            BackHandler { goHome() }

            val focusState by focusTimerController.state.collectAsStateWithLifecycle()

            LaunchedEffect(updateNonce) {
                focusConfigState = withContext(Dispatchers.IO) {
                    runCatching { preferences.getWidgetFocusConfig() }.getOrDefault(WidgetFocusConfig())
                }
            }

            val kind = blockKindState
            val displayHero = when {
                kind == KIND_FOCUS && focusState.isRunning -> focusState.formattedRemaining
                else -> heroValueState
            }
            val showStartFocusAction = kind == KIND_LIMIT || kind == KIND_WEBSITE || kind == KIND_LOCKDOWN
            val showOpenNerdAction = kind == KIND_VERIFY
            val focusCfg = focusConfigState
            val focusButtonLabel = when (focusCfg.mode) {
                WidgetFocusConfig.MODE_STOPWATCH -> "Start Stopwatch Focus"
                WidgetFocusConfig.MODE_POMODORO -> "Start ${focusCfg.pomodoroMinutes}m Pomodoro"
                else -> "Start ${focusCfg.timerMinutes}m Focus"
            }

            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 28.dp,
                            tintColor = NerdPalette.IndigoGlassTint,
                            tintStrength = 0.45f
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = titleState,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = NerdPalette.TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = subtitleState,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NerdPalette.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                DotMatrixText(
                                    text = displayHero,
                                    dotSize = 6.dp,
                                    dotGap = 3.dp,
                                    charGap = 8.dp
                                )
                                if (captionState.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = captionState,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NerdPalette.TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                Spacer(Modifier.height(22.dp))
                                GlassPillButton(
                                    text = "Return home",
                                    accent = true,
                                    onClick = { goHome() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (showStartFocusAction) {
                                    Spacer(Modifier.height(12.dp))
                                    GlassOutlinedPillButton(
                                        text = focusButtonLabel,
                                        onClick = {
                                            val minutes = focusCfg.minutesForMode
                                                .takeIf { it > 0 }
                                                ?: WidgetFocusConfig.DEFAULT_MINUTES
                                            FocusTimerService.start(
                                                context = this@AppBlockOverlayActivity,
                                                mode = focusCfg.mode,
                                                plannedMinutes = minutes,
                                                title = "Deep Focus",
                                                category = "",
                                                taskId = null,
                                                shortBreakMinutes = focusCfg.shortBreakMinutes,
                                                longBreakMinutes = focusCfg.longBreakMinutes
                                            )
                                            goHome()
                                        }
                                    )
                                } else if (showOpenNerdAction) {
                                    Spacer(Modifier.height(12.dp))
                                    GlassOutlinedPillButton(
                                        text = "Open Nerd",
                                        onClick = {
                                            try {
                                                startActivity(
                                                    Intent(this@AppBlockOverlayActivity, MainActivity::class.java)
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                                )
                                            } catch (_: Exception) {
                                            }
                                            finish()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_BLOCK_KIND = "extra_block_kind"
        const val EXTRA_HERO_VALUE = "extra_hero_value"
        const val EXTRA_COUNTDOWN_CAPTION = "extra_countdown_caption"

        const val KIND_LIMIT = "limit"
        const val KIND_FOCUS = "focus"
        const val KIND_WEBSITE = "website"
        const val KIND_LOCKDOWN = "lockdown"
        const val KIND_SETTINGS = "settings"
        const val KIND_VERIFY = "verify"

        private fun inferKind(title: String): String = when {
            title.contains("Focus", ignoreCase = true) -> KIND_FOCUS
            title.contains("Website", ignoreCase = true) -> KIND_WEBSITE
            title.contains("Lockdown", ignoreCase = true) -> KIND_LOCKDOWN
            title.contains("Protected", ignoreCase = true) -> KIND_SETTINGS
            title.contains("check", ignoreCase = true) -> KIND_VERIFY
            else -> KIND_LIMIT
        }

        private fun defaultHeroFor(kind: String): String = when (kind) {
            KIND_FOCUS -> "FOCUS"
            KIND_WEBSITE -> "BLOCKED"
            else -> "LOCKED"
        }

        private fun defaultCaptionFor(kind: String): String = when (kind) {
            KIND_FOCUS -> "Unlocks when Focus ends"
            KIND_WEBSITE -> "Locked for this commitment"
            KIND_LOCKDOWN -> "Locked during scheduled window"
            KIND_SETTINGS -> "Protected until commitment ends"
            KIND_VERIFY -> "Open Nerd to verify your commitment"
            else -> "Unlocks at 00:00"
        }
    }
}
