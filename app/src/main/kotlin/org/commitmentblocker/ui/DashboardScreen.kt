package org.commitmentblocker.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Strictly READ-ONLY glassy Shield dashboard shown while a commitment is ACTIVE.
 * Displays ONLY clean app display names (never raw package IDs).
 */
@Composable
fun ActiveCommitmentDashboard(
    userDisplayName: String,
    commitment: Commitment,
    todayUsage: List<DailyAppUsage>,
    blockedDomains: List<String>,
    schedules: List<ShieldTimeWindow>,
    protectionStatus: DeviceProtectionStatus?,
    trustedNowEpochMs: Long,
    resolveLabel: (String) -> String
) {
    val context = LocalContext.current
    val usageByPkg = remember(todayUsage) { todayUsage.associateBy { it.packageName } }
    val remainingMs = commitment.remainingMillisAt(trustedNowEpochMs)
    val remainingDays = remainingMs / 86_400_000L
    val remainingHours = (remainingMs % 86_400_000L) / 3_600_000L
    val elapsedDays = commitment.elapsedDaysAt(trustedNowEpochMs)
    val formatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    val expiresFormatted = remember(commitment) {
        Instant.ofEpochMilli(commitment.expiresAtEpochMs)
            .atZone(commitment.zoneId())
            .format(formatter)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            val initial = userDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "N"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Shield",
                        style = MaterialTheme.typography.headlineLarge,
                        color = NerdPalette.TextPrimary
                    )
                    Text(
                        text = "Day ${elapsedDays + 1} of ${commitment.originalDurationDays}",
                        style = MaterialTheme.typography.labelMedium,
                        color = NerdPalette.TextSecondary
                    )
                }

                LiquidGlassSurface(
                    modifier = Modifier.size(40.dp),
                    cornerRadius = 20.dp,
                    tintColor = Color(0xFF1F2230),
                    tintStrength = 0.45f
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .border(1.dp, Color(0x45FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initial,
                            style = MaterialTheme.typography.titleMedium,
                            color = NerdPalette.LimeAccent
                        )
                    }
                }
            }
        }

        // Prominent warning if standard-mode Accessibility blocker is OFF
        if (protectionStatus != null && !protectionStatus.isDeviceOwner && !protectionStatus.isAccessibilityEnabled) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    tintColor = Color(0xFF471A1A),
                    tintStrength = 0.55f
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = NerdPalette.Danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "App-blocking service is off",
                                style = MaterialTheme.typography.titleSmall,
                                color = NerdPalette.TextPrimary
                            )
                        }
                        Text(
                            text = "Turn on Nerd in Accessibility so Android lets Nerd automatically close apps the moment they hit their daily limit.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        GlassPillButton(
                            text = "Enable Accessibility",
                            accent = true,
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        )
                    }
                }
            }
        }

        // Dot-matrix remaining days Liquid Glass hero card
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                tintColor = NerdPalette.PlumGlassTint,
                tintStrength = 0.48f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Immutable commitment",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextSecondary
                        )
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = NerdPalette.LimeAccent
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    DotMatrixText(
                        text = "${remainingDays}D",
                        dotSize = 5.5.dp,
                        dotGap = 2.5.dp,
                        charGap = 8.dp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "$remainingDays days, ${remainingHours}h left",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Ends $expiresFormatted · Resets at midnight",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }

        if (protectionStatus != null) {
            item {
                val isDeviceOwner = protectionStatus.isFullEnforcementConfirmed
                val isAccessibilityActive = protectionStatus.isUsageStatsGranted && protectionStatus.isAccessibilityEnabled
                val isUsageOnly = protectionStatus.isUsageStatsGranted
                val cardTint = when {
                    isDeviceOwner || isAccessibilityActive -> Color(0xFF1F3824)
                    isUsageOnly -> Color(0xFF3A2D18)
                    else -> Color(0xFF4D1F1F)
                }
                val iconTint = when {
                    isDeviceOwner || isAccessibilityActive -> NerdPalette.LimeAccent
                    isUsageOnly -> Color(0xFFFBBF24)
                    else -> NerdPalette.Danger
                }
                val statusTitle = when {
                    isDeviceOwner -> "OS-level Shield active"
                    isAccessibilityActive -> "Active Shield protection"
                    isUsageOnly -> "Usage tracking active"
                    else -> "Usage Access needed"
                }
                val statusSubtitle = when {
                    isDeviceOwner -> "Suspension, uninstall lock, and usage tracking confirmed"
                    isAccessibilityActive -> "Daily limits, lockdown windows, and website blocking active"
                    isUsageOnly -> "Enable Accessibility in System for instant app & website blocking"
                    else -> "Enable Usage Access in System to track daily limits"
                }
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tintColor = cardTint,
                    tintStrength = 0.42f
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isDeviceOwner || isAccessibilityActive) Icons.Default.Shield else Icons.Default.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = iconTint
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(text = statusTitle, style = MaterialTheme.typography.titleSmall)
                            Text(text = statusSubtitle, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                        }
                    }
                }
            }
        }

        item {
            Text(text = "Daily allowances", style = MaterialTheme.typography.titleMedium)
        }

        items(commitment.apps, key = { it.packageName }) { rule ->
            val usage = usageByPkg[rule.packageName]
            val usedMinutes = ((usage?.usedMillis ?: 0L) / 60_000L).toInt()
            val limitMinutes = rule.dailyLimitMinutes
            val progress = (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
            val isBlocked = usage?.isSuspended == true || usage?.isLimitReached == true

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // ONLY display app name — no package IDs
                        Text(
                            text = resolveLabel(rule.packageName),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isBlocked) Icons.Default.Block else Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (isBlocked) NerdPalette.Danger else NerdPalette.LimeAccent
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isBlocked) "Suspended" else "Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBlocked) NerdPalette.Danger else NerdPalette.TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = if (isBlocked) NerdPalette.Danger else NerdPalette.LimeAccent,
                        trackColor = Color(0x1EFFFFFF)
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "$usedMinutes / $limitMinutes min", style = MaterialTheme.typography.labelMedium)
                        val remainingMin = (limitMinutes - usedMinutes).coerceAtLeast(0)
                        Text(
                            text = if (isBlocked) "Locked until midnight" else "$remainingMin min left",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBlocked) NerdPalette.Danger else NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }

        if (blockedDomains.isNotEmpty()) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Blocked websites", style = MaterialTheme.typography.titleSmall)
                        blockedDomains.forEach { domain ->
                            Text(domain, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                        }
                    }
                }
            }
        }

        if (schedules.isNotEmpty()) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Lockdown windows", style = MaterialTheme.typography.titleSmall)
                        schedules.forEach { win ->
                            Text(
                                "${win.label} · ${win.formattedRange()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
