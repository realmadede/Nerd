package org.commitmentblocker.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

/**
 * Optional 10-second mindful pause screen triggered before opening a tracked app
 * to break autopilot habit loops.
 */
class MindfulFrictionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "this app"
        val targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE)

        setContent {
            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    var secondsLeft by remember { mutableIntStateOf(10) }

                    LaunchedEffect(Unit) {
                        while (secondsLeft > 0) {
                            delay(1_000L)
                            secondsLeft--
                        }
                    }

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
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Take a breath",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = NerdPalette.TextPrimary
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Do you intentionally want to open $appName right now?",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NerdPalette.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                DotMatrixText(
                                    text = "%02d".format(secondsLeft),
                                    dotSize = 6.dp,
                                    dotGap = 3.dp,
                                    charGap = 8.dp
                                )
                                Spacer(Modifier.height(18.dp))
                                GlassPillButton(
                                    text = "Close and stay focused",
                                    onClick = {
                                        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                            addCategory(Intent.CATEGORY_HOME)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        try {
                                            startActivity(homeIntent)
                                        } catch (_: Exception) {
                                        }
                                        finish()
                                    },
                                    accent = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(12.dp))
                                GlassOutlinedPillButton(
                                    text = if (secondsLeft > 0) "Wait ${secondsLeft}s" else "Continue to $appName",
                                    enabled = secondsLeft == 0,
                                    onClick = {
                                        val launchIntent = targetPackage?.let {
                                            packageManager.getLaunchIntentForPackage(it)
                                        }?.apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                                        }
                                        if (launchIntent != null) {
                                            try {
                                                startActivity(launchIntent)
                                            } catch (_: Exception) {
                                            }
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

    companion object {
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    }
}
