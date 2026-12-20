package org.commitmentblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.SingleAccentBarChart
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.update.UpdateCheckResult
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun UsageReportsScreen(
    commitment: Commitment?,
    historicalUsage: List<DailyAppUsage>,
    focusSessions: List<FocusSessionEntity>,
    adaptiveReport: AdaptiveAnalysisReport?,
    resolveLabel: (String) -> String
) {
    val weeklyFocusBars = remember(focusSessions) {
        val today = LocalDate.now()
        val last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }
        last7.map { date ->
            val iso = date.toString()
            val minutes = focusSessions
                .filter { it.localDateIso == iso }
                .sumOf { it.completedMillis } / 60_000f
            val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
            label to minutes
        }
    }
    val totalFocusMinutes = remember(focusSessions) {
        (focusSessions.sumOf { it.completedMillis } / 60_000L).toInt()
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
            Text(
                text = "Insights",
                style = MaterialTheme.typography.headlineLarge,
                color = NerdPalette.TextPrimary
            )
        }

        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tintColor = NerdPalette.IndigoGlassTint,
                tintStrength = 0.36f
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Focus time (7 days)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${totalFocusMinutes / 60}h ${totalFocusMinutes % 60}m",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.LimeAccent
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SingleAccentBarChart(
                        bars = weeklyFocusBars,
                        highlightIndex = weeklyFocusBars.lastIndex
                    )
                }
            }
        }

        if (commitment == null) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Text(
                        text = "No commitment usage data recorded yet.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
            return@LazyColumn
        }

        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Insights,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = NerdPalette.LimeAccent
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = "Adaptive analysis", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (adaptiveReport == null || !adaptiveReport.isUnlocked) {
                        val remaining = adaptiveReport?.daysUntilUnlock ?: 14L
                        Text(
                            text = "Unlocks after 14 elapsed days ($remaining days remaining). Never weakens an active commitment.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NerdPalette.TextSecondary
                        )
                    } else {
                        Text(
                            text = "Unlocked (Day ${adaptiveReport.elapsedDays}). Strictly observational.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (adaptiveReport.overallPeakHours.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Peak hours: ${adaptiveReport.overallPeakHours.joinToString { "%02d:00".format(it) }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.LimeAccent
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        adaptiveReport.perAppAnalytics.forEach { stats ->
                            Text(
                                text = "${resolveLabel(stats.packageName)}: avg ${stats.averageDailyMinutes.toInt()}m/day · " +
                                    "exhausted ${stats.limitExhaustedDays}/${stats.daysTracked}d · " +
                                    "${stats.totalOpenCount} opens",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        item {
            Text(text = "Daily history", style = MaterialTheme.typography.titleMedium)
        }

        val grouped = historicalUsage.groupBy { it.localDateIso }.entries.sortedByDescending { it.key }
        items(grouped, key = { it.key }) { (dateIso, records) ->
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(dateIso, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    records.forEach { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(resolveLabel(rec.packageName), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${rec.usedMillis / 60_000L} / ${rec.limitMinutes} min",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpirationScreen(
    expiredCommitment: Commitment,
    adaptiveReport: AdaptiveAnalysisReport?,
    resolveLabel: (String) -> String,
    onStartNewCommitment: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tintColor = Color(0xFF1F3824),
                tintStrength = 0.45f
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = NerdPalette.LimeAccent
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = "Commitment completed", style = MaterialTheme.typography.headlineSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your ${expiredCommitment.originalDurationDays}-day commitment has expired. All suspensions and uninstall locks have been lifted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }

        if (adaptiveReport != null && adaptiveReport.recommendations.isNotEmpty()) {
            item {
                Text(text = "Next commitment recommendations", style = MaterialTheme.typography.titleMedium)
            }
            items(adaptiveReport.recommendations, key = { it.packageName }) { rec ->
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "${resolveLabel(rec.packageName)} · ${rec.suggestedNextCommitmentLimitMinutes} min/day",
                            style = MaterialTheme.typography.titleSmall,
                            color = NerdPalette.LimeAccent
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(text = rec.rationale, style = MaterialTheme.typography.bodyMedium, color = NerdPalette.TextSecondary)
                    }
                }
            }
        }

        item {
            GlassPillButton(
                text = "Configure new commitment",
                onClick = onStartNewCommitment,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ProtectionStatusScreen(
    userDisplayName: String,
    protectionStatus: DeviceProtectionStatus?,
    hasDndPermission: Boolean,
    auditEvents: List<EnforcementAuditEntity>,
    isCheckingUpdates: Boolean,
    updateCheckResult: UpdateCheckResult?,
    onOpenDndSettings: () -> Unit,
    onCheckForUpdates: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(text = "System", style = MaterialTheme.typography.headlineLarge, color = NerdPalette.TextPrimary)
                Text(
                    text = "${userDisplayName.ifBlank { "Local profile" }} · Nerd v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NerdPalette.TextSecondary
                )
            }
        }

        // Verified Android Policy State (auto-updates on ON_RESUME, no manual Re-check button)
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Android policy state", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    StatusRow("Device Owner active", protectionStatus?.isDeviceOwner == true)
                    StatusRow("DeviceAdminReceiver active", protectionStatus?.isAdminActive == true)
                    StatusRow("Self uninstall block confirmed", protectionStatus?.isSelfUninstallBlocked == true)
                    StatusRow("Usage Access granted", protectionStatus?.isUsageStatsGranted == true)
                    StatusRow("Do Not Disturb policy", hasDndPermission)
                    StatusRow("Accessibility detector (optional)", protectionStatus?.isAccessibilityEnabled == true)

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassOutlinedPillButton(
                            text = "Usage",
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        )
                        GlassOutlinedPillButton(text = "DND", onClick = onOpenDndSettings)
                        GlassOutlinedPillButton(
                            text = "Accessibility",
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

        // Opt-in GitHub Releases Update Handler
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = NerdPalette.TextSecondary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Software updates", style = MaterialTheme.typography.titleMedium)
                        }
                        if (isCheckingUpdates) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            GlassOutlinedPillButton(text = "Check", onClick = onCheckForUpdates)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Manual check against GitHub Releases. Zero telemetry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                    when (updateCheckResult) {
                        is UpdateCheckResult.UpToDate -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Up to date (v${updateCheckResult.currentVersion})",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.LimeAccent
                            )
                        }
                        is UpdateCheckResult.UpdateAvailable -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Update available: ${updateCheckResult.latestVersion}",
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.LimeAccent
                            )
                            if (updateCheckResult.releaseUrl.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                GlassPillButton(
                                    text = "Download APK",
                                    accent = true,
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(updateCheckResult.releaseUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                )
                            }
                        }
                        is UpdateCheckResult.Failed -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = updateCheckResult.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.Danger
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }

        // Device Owner Provisioning Reference
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Device Owner provisioning", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "adb shell dpm set-device-owner ${protectionStatus?.adminComponentName ?: "org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }

        if (auditEvents.isNotEmpty()) {
            item {
                Text("Enforcement audit log", style = MaterialTheme.typography.titleMedium)
            }
            items(auditEvents.take(12), key = { it.id }) { event ->
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = event.eventType,
                            style = MaterialTheme.typography.labelMedium,
                            color = NerdPalette.LimeAccent
                        )
                        Text(
                            text = event.details,
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, passed: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Error,
            contentDescription = null,
            tint = if (passed) NerdPalette.LimeAccent else NerdPalette.Danger,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = Color(0x14FFFFFF))
}
