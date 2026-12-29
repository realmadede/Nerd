package org.commitmentblocker.focus

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

/**
 * Unified Liquid Glass 10-minute / 5-minute time warning popup for both Focus sessions
 * and Shield daily app limits. Matches [AppBlockOverlayActivity] and [MindfulFrictionActivity].
 */
class TimeWarningOverlayActivity : ComponentActivity() {

    private var kindState by mutableStateOf(KIND_FOCUS)
    private var minutesLeftState by mutableIntStateOf(5)
    private var subtitleState by mutableStateOf("")

    private fun readExtras(src: Intent?) {
        kindState = src?.getStringExtra(EXTRA_KIND) ?: KIND_FOCUS
        minutesLeftState = (src?.getIntExtra(EXTRA_MINUTES_LEFT, 5) ?: 5).coerceAtLeast(1)
        subtitleState = src?.getStringExtra(EXTRA_SUBTITLE).orEmpty()
    }

    private fun triggerGentleHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(20L, 120))
        } catch (_: Exception) {
        }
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
        triggerGentleHaptic()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        readExtras(intent)
        triggerGentleHaptic()

        setContent {
            BackHandler { finish() }

            val isFocus = kindState == KIND_FOCUS
            val mins = minutesLeftState
            val eyebrow = if (isFocus) "NERD FOCUS" else "NERD SHIELD"
            val accentColor = if (mins <= 5) AMBER_ACCENT else NerdPalette.LimeAccent
            val heroText = "%02dM".format(mins)
            val titleText = if (mins == 1) "1 minute left" else "$mins minutes left"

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
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(accentColor.copy(alpha = 0.14f))
                                        .border(0.75.dp, accentColor.copy(alpha = 0.35f), CircleShape)
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = eyebrow,
                                        color = accentColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.1.sp
                                    )
                                }

                                Spacer(Modifier.height(14.dp))

                                Text(
                                    text = titleText,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = NerdPalette.TextPrimary,
                                    textAlign = TextAlign.Center
                                )

                                if (subtitleState.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = subtitleState,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = NerdPalette.TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                Spacer(Modifier.height(18.dp))

                                DotMatrixText(
                                    text = heroText,
                                    dotSize = 6.dp,
                                    dotGap = 3.dp,
                                    charGap = 8.dp
                                )

                                Spacer(Modifier.height(24.dp))

                                if (isFocus) {
                                    GlassPillButton(
                                        text = "Keep focusing",
                                        accent = true,
                                        onClick = { finish() },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    GlassOutlinedPillButton(
                                        text = "+5 min",
                                        onClick = {
                                            FocusTimerService.extendFiveMinutes(this@TimeWarningOverlayActivity)
                                            finish()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    GlassPillButton(
                                        text = "Close app",
                                        accent = true,
                                        onClick = { goHome() },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    GlassOutlinedPillButton(
                                        text = "Continue (${mins}m left)",
                                        onClick = { finish() },
                                        modifier = Modifier.fillMaxWidth()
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
        const val EXTRA_KIND = "extra_kind"
        const val EXTRA_MINUTES_LEFT = "extra_minutes_left"
        const val EXTRA_SUBTITLE = "extra_subtitle"

        const val KIND_FOCUS = "focus"
        const val KIND_LIMIT = "limit"

        private val AMBER_ACCENT = Color(0xFFF59E0B)

        fun launch(
            context: Context,
            kind: String,
            minutesLeft: Int,
            subtitle: String
        ) {
            val intent = Intent(context, TimeWarningOverlayActivity::class.java).apply {
                putExtra(EXTRA_KIND, kind)
                putExtra(EXTRA_MINUTES_LEFT, minutesLeft)
                putExtra(EXTRA_SUBTITLE, subtitle)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }
}
