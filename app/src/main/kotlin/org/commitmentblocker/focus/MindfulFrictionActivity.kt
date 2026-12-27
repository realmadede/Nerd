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
import androidx.compose.runtime.saveable.rememberSaveable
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

    private var appNameState by mutableStateOf("this app")
    private var targetPackageState by mutableStateOf<String?>(null)
    private var sessionNonce by mutableIntStateOf(0)

    private fun readExtras(src: Intent?) {
        appNameState = src?.getStringExtra(EXTRA_APP_NAME) ?: "this app"
        targetPackageState = src?.getStringExtra(EXTRA_TARGET_PACKAGE)
        sessionNonce++
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            startActivity(homeIntent)
        } catch (_: Exception) {
        }
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        readExtras(intent)

        setContent {
            // Back must route Home rather than bypassing the 10-second pause back into the tracked app.
            BackHandler { goHome() }

            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    val appName = appNameState
                    val targetPackage = targetPackageState
                    val nonce = sessionNonce
                    var secondsLeft by rememberSaveable(nonce) { mutableIntStateOf(10) }

                    LaunchedEffect(nonce) {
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
                                    onClick = { goHome() },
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
