package org.commitmentblocker.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

/**
 * Full-screen Liquid Glass block screen shown when a tracked app reaches its daily limit,
 * during an active Lockdown Window, or when a blocked website is opened on standard installs.
 */
class AppBlockOverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Blocked by Nerd"
        val target = intent.getStringExtra(EXTRA_TARGET) ?: "This app"
        val subtitle = intent.getStringExtra(EXTRA_SUBTITLE)
            ?: "$target has reached its limit for today. Stay focused until the next reset."

        fun goHome() {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            finish()
        }

        setContent {
            BackHandler { goHome() }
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
                            tintColor = NerdPalette.PlumGlassTint,
                            tintStrength = 0.50f
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = NerdPalette.LimeAccent,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = NerdPalette.TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NerdPalette.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(24.dp))
                                GlassPillButton(
                                    text = "Return home",
                                    accent = true,
                                    onClick = { goHome() },
                                    modifier = Modifier.fillMaxWidth()
                                )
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
    }
}
