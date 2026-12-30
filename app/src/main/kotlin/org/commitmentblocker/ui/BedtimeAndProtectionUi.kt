package org.commitmentblocker.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.commitmentblocker.commitment.BedtimeConfig
import org.commitmentblocker.commitment.BedtimeStatus
import org.commitmentblocker.security.PolicyVerifier
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.theme.NerdPalette

/** Launchers for the two permissions the uninstall / force-stop protection needs. */
object ProtectionActions {

    /** Opens Android's own "Activate device admin app?" screen for Nerd. */
    fun requestDeviceAdmin(context: Context) {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(
                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                ComponentName(context.packageName, PolicyVerifier.DEVICE_ADMIN_RECEIVER_CLASS)
            )
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                // Wording matters: the Settings guard blocks screens that show Nerd's name next to words like
                // "uninstall" or "disable", so this text must avoid them or re-enabling would be blocked.
                "Protects Nerd from removal and lets it turn the screen off during Bedtime until " +
                    "your commitment ends. Nerd lets go of this automatically when it finishes."
            )
        if (context.findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Some OEM builds hide the screen; fall back to the Security settings page.
            try {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    private fun Context.findActivity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}

internal fun formatMinutesCompact(totalMinutes: Int): String {
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

/**
 * Setup card: an optional daily Bedtime Lock. Times move in 30-minute steps; the window must be between
 * one and twelve hours long so the phone can never be locked all day.
 */
@Composable
fun BedtimeSetupCard(
    config: BedtimeConfig?,
    onChange: (BedtimeConfig?) -> Unit,
    onInvalidChange: (Boolean) -> Unit = {}
) {
    var enabled by rememberSaveable { mutableStateOf(config != null) }
    var start by rememberSaveable { mutableIntStateOf(config?.startMinutes ?: (21 * 60)) }
    var end by rememberSaveable { mutableIntStateOf(config?.endMinutes ?: (6 * 60)) }
    val validation = BedtimeConfig.validate(start, end)

    fun push() {
        val created = if (enabled) BedtimeConfig.create(start, end) else null
        onChange(created)
        // Enabled but not a valid window: the screen must not let the user continue and silently lose it.
        onInvalidChange(enabled && created == null)
    }

    LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Bedtime lock (optional)", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Screen turns off again if you wake it in these hours. Calls and alarms still work. " +
                    "Fixed until your commitment ends.",
                style = MaterialTheme.typography.bodySmall,
                color = NerdPalette.TextSecondary
            )

            if (!enabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassOutlinedPillButton(text = "+ 21:00–06:00", onClick = {
                        enabled = true; start = 21 * 60; end = 6 * 60; push()
                    })
                    GlassOutlinedPillButton(text = "+ 22:00–07:00", onClick = {
                        enabled = true; start = 22 * 60; end = 7 * 60; push()
                    })
                }
            } else {
                TimeStepperRow(label = "Locks at", minutes = start) { delta ->
                    start = Math.floorMod(start + delta, BedtimeConfig.MINUTES_PER_DAY); push()
                }
                TimeStepperRow(label = "Unlocks at", minutes = end) { delta ->
                    end = Math.floorMod(end + delta, BedtimeConfig.MINUTES_PER_DAY); push()
                }
                val summary = when (validation) {
                    BedtimeConfig.Validation.OK ->
                        "${formatMinutesCompact(BedtimeConfig(start, end).durationMinutes)} locked every night" to NerdPalette.LimeAccent
                    BedtimeConfig.Validation.TOO_SHORT -> "Must be at least 1 hour long" to NerdPalette.Danger
                    BedtimeConfig.Validation.TOO_LONG -> "Can be at most 12 hours long" to NerdPalette.Danger
                    BedtimeConfig.Validation.OUT_OF_RANGE -> "Pick a valid time" to NerdPalette.Danger
                }
                Text(summary.first, style = MaterialTheme.typography.labelLarge, color = summary.second)
                GlassOutlinedPillButton(text = "Remove bedtime lock", onClick = { enabled = false; push() })
            }
        }
    }
}

@Composable
private fun TimeStepperRow(label: String, minutes: Int, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = NerdPalette.TextPrimary, modifier = Modifier.weight(1f))
        LiquidGlassIconButton(size = 32.dp, onClick = { onStep(-30) }) {
            Icon(Icons.Default.Remove, contentDescription = "$label earlier", modifier = Modifier.size(14.dp), tint = NerdPalette.TextPrimary)
        }
        Text(
            text = BedtimeConfig.formatMinutes(minutes),
            style = MaterialTheme.typography.titleMedium,
            color = NerdPalette.LimeAccent,
            modifier = Modifier.width(64.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        LiquidGlassIconButton(size = 32.dp, onClick = { onStep(30) }) {
            Icon(Icons.Default.Add, contentDescription = "$label later", modifier = Modifier.size(14.dp), tint = NerdPalette.TextPrimary)
        }
    }
}

/** Active commitment Bedtime Lock card matching Shield's unified Liquid Glass geometry. */
@Composable
fun BedtimeStatusCard(
    status: BedtimeStatus,
    onFixAdmin: (() -> Unit)? = null
) {
    val broken = !status.adminActive
    val accent = when {
        broken -> NerdPalette.Danger
        status.insideWindow -> NerdPalette.Success
        else -> NerdPalette.LimeAccent
    }
    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = if (broken) Color(0xFF471A1A) else Color(0xFF16181C),
        tintStrength = if (broken) 0.52f else 0.42f
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E222A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.NightlightRound,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Bedtime Lock",
                            style = MaterialTheme.typography.titleMedium,
                            color = NerdPalette.TextPrimary
                        )
                        Text(
                            text = "${status.config.formattedRange()} · ${formatMinutesCompact(status.config.durationMinutes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            broken -> "Admin off"
                            status.insideWindow -> "On · ${formatMinutesCompact(status.minutesUntilChange)}"
                            else -> "In ${formatMinutesCompact(status.minutesUntilChange)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
            }
            if (broken) {
                Text(
                    text = "Screen lock unavailable — re-enable device admin to activate Bedtime Lock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.Danger
                )
                if (onFixAdmin != null) {
                    GlassOutlinedPillButton(text = "Re-enable admin", onClick = onFixAdmin)
                }
            }
        }
    }
}

/** Shown when the uninstall lock (Device Admin) is missing during an active commitment. */
@Composable
fun UninstallLockLapsedCard(onEnable: () -> Unit) {
    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        tintColor = Color(0xFF471A1A),
        tintStrength = 0.55f
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = NerdPalette.Danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Uninstall lock is off", style = MaterialTheme.typography.titleSmall, color = NerdPalette.TextPrimary)
            }
            Text(
                text = "Nerd is no longer a device admin, so it can be uninstalled and Bedtime can't lock the screen. " +
                    "Turn it back on to restore full protection.",
                style = MaterialTheme.typography.bodySmall,
                color = NerdPalette.TextSecondary
            )
            GlassPillButton(text = "Turn on", accent = true, onClick = onEnable)
        }
    }
}
