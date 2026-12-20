package org.commitmentblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.SingleAccentBarChart
import org.commitmentblocker.update.UpdateCheckResult
import java.time.DayOfWeek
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
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Insights",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        // Single-accent weekly focus chart (Unslop second moment)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Focus time (7 days)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${totalFocusMinutes / 60}h ${totalFocusMinutes % 60}m total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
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
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Text(
                        text = "No commitment usage data recorded yet.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@LazyColumn
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Insights,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Adaptive observational analysis",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (adaptiveReport == null || !adaptiveReport.isUnlocked) {
                        val remaining = adaptiveReport?.daysUntilUnlock ?: 14L
                        Text(
                            text = "Observational recommendations unlock after 14 elapsed days ($remaining days remaining). Active restrictions are never weakened.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Unlocked (Day ${adaptiveReport.elapsedDays}). Strictly observational; active restrictions remain unchanged until expiration.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (adaptiveReport.overallPeakHours.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Peak distraction hours: ${adaptiveReport.overallPeakHours.joinToString { "%02d:00".format(it) }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        adaptiveReport.perAppAnalytics.forEach { stats ->
                            Text(
                                text = "${resolveLabel(stats.packageName)}: avg ${stats.averageDailyMinutes.toInt()}m/day · " +
                                    "exhausted ${stats.limitExhaustedDays}/${stats.daysTracked}d · " +
                                    "${stats.totalOpenCount} opens · ${stats.totalSuspendedAttempts} blocked",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        item {
            Text(text = "Daily usage history", style = MaterialTheme.typography.titleMedium)
        }

        val grouped = historicalUsage.groupBy { it.localDateIso }.entries.sortedByDescending { it.key }
        items(grouped, key = { it.key }) { (dateIso, records) ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Commitment completed",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your ${expiredCommitment.originalDurationDays}-day commitment has reached its expiration timestamp. All application suspensions and uninstall locks have been lifted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (adaptiveReport != null && adaptiveReport.recommendations.isNotEmpty()) {
            item {
                Text(
                    text = "Recommendations for your next commitment",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(adaptiveReport.recommendations, key = { it.packageName }) { rec ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "${resolveLabel(rec.packageName)} · Suggested ${rec.suggestedNextCommitmentLimitMinutes} min/day",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = rec.rationale,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = onStartNewCommitment,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Configure new commitment")
            }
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
    onCheckForUpdates: () -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = "System", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${userDisplayName.ifBlank { "Local profile" }} · Nerd v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onRefresh, shape = RoundedCornerShape(10.dp)) {
                    Text("Verify")
                }
            }
        }

        // Verified Android Policy State
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Verified Android policy state", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    StatusRow("Device Owner active", protectionStatus?.isDeviceOwner == true)
                    StatusRow("DeviceAdminReceiver active", protectionStatus?.isAdminActive == true)
                    StatusRow("Self uninstall block confirmed", protectionStatus?.isSelfUninstallBlocked == true)
                    StatusRow("Usage Access granted", protectionStatus?.isUsageStatsGranted == true)
                    StatusRow("Do Not Disturb access (Focus)", hasDndPermission)
                    StatusRow("Accessibility detector (optional)", protectionStatus?.isAccessibilityEnabled == true)

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Usage")
                        }
                        OutlinedButton(onClick = onOpenDndSettings, shape = RoundedCornerShape(10.dp)) {
                            Text("DND")
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Accessibility")
                        }
                    }
                }
            }
        }

        // Opt-in GitHub Releases Update Handler
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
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
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Software updates", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onCheckForUpdates,
                            enabled = !isCheckingUpdates,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isCheckingUpdates) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Check")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Manual check against GitHub Releases only. Zero background requests and zero telemetry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    when (updateCheckResult) {
                        is UpdateCheckResult.UpToDate -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Up to date (v${updateCheckResult.currentVersion})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        is UpdateCheckResult.UpdateAvailable -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Update available: ${updateCheckResult.latestVersion} (current v${updateCheckResult.currentVersion})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            if (updateCheckResult.releaseUrl.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(updateCheckResult.releaseUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Open release page")
                                }
                            }
                        }
                        is UpdateCheckResult.Failed -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = updateCheckResult.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }

        // Device Owner Provisioning Reference
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Device Owner provisioning", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "adb shell dpm set-device-owner ${protectionStatus?.adminComponentName ?: "org.commitmentblocker/org.commitmentblocker.enforcement.CommitmentDeviceAdminReceiver"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (auditEvents.isNotEmpty()) {
            item {
                Text("Enforcement audit log", style = MaterialTheme.typography.titleMedium)
            }
            items(auditEvents.take(12), key = { it.id }) { event ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${event.eventType}${event.packageName?.let { " · $it" } ?: ""}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = event.details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            tint = if (passed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}
