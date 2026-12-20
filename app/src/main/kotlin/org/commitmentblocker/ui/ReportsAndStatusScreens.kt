package org.commitmentblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.analytics.DisciplineScoreBreakdown
import org.commitmentblocker.backup.BackupResult
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdEmptyStateCard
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
    disciplineScore: DisciplineScoreBreakdown?,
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

        // Unified Daily Discipline Score Hero Card (matches reference dot-matrix score)
        if (disciplineScore != null) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 26.dp,
                    tintColor = NerdPalette.PlumGlassTint,
                    tintStrength = 0.46f
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Discipline score", style = MaterialTheme.typography.titleMedium)
                            Text("Today", style = MaterialTheme.typography.labelMedium, color = NerdPalette.LimeAccent)
                        }
                        Spacer(Modifier.height(16.dp))
                        DotMatrixText(
                            text = "%02d".format(disciplineScore.totalScore),
                            dotSize = 6.dp,
                            dotGap = 2.5.dp,
                            charGap = 10.dp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = disciplineScore.summaryInsight,
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            ScorePill("Shield", "${disciplineScore.shieldPoints}/40")
                            ScorePill("Focus", "${disciplineScore.focusPoints}/35")
                            ScorePill("Budget", "${disciplineScore.budgetPoints}/25")
                        }
                    }
                }
            }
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
                NerdEmptyStateCard(
                    icon = Icons.Default.Insights,
                    title = "No commitment data yet",
                    subtitle = "Activate a commitment on Shield to track daily app usage"
                )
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
    grayscaleDuringFocus: Boolean,
    focusSuspendTrackedApps: Boolean,
    mindfulFrictionEnabled: Boolean,
    biometricLockEnabled: Boolean,
    lastBackupResult: BackupResult?,
    isCheckingUpdates: Boolean,
    updateCheckResult: UpdateCheckResult?,
    updateDownloadProgress: Float?,
    updateDownloadStatus: String?,
    onToggleGrayscale: (Boolean) -> Unit,
    onToggleFocusSuspendApps: (Boolean) -> Unit,
    onToggleMindfulFriction: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onExportBackup: (String) -> Unit,
    onImportBackup: (String, String) -> Unit,
    onOpenDndSettings: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdateInApp: () -> Unit
) {
    val context = LocalContext.current
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var pendingRestoreContent by remember { mutableStateOf<String?>(null) }
    var activeLegalDoc by remember { mutableStateOf<String?>(null) }

    val openBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val content = try {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
            if (!content.isNullOrBlank()) {
                pendingRestoreContent = content
            }
        }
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

        // Discipline, Privacy & Offline Automation Toggles
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Controls & privacy", style = MaterialTheme.typography.titleMedium)
                    ToggleRow("Grayscale during Focus (Device Owner)", grayscaleDuringFocus, onToggleGrayscale)
                    ToggleRow("Lock tracked apps during Focus", focusSuspendTrackedApps, onToggleFocusSuspendApps)
                    ToggleRow("10s Mindful Friction pause", mindfulFrictionEnabled, onToggleMindfulFriction)
                    ToggleRow("Device PIN / Biometric lock (Expenses)", biometricLockEnabled, onToggleBiometricLock)
                }
            }
        }

        // Password-Encrypted Local Backup (.nerdbackup)
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted local backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "AES-256-GCM .nerdbackup for Expenses, Tasks, Habits, and Focus logs. Never overrides an active commitment.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassOutlinedPillButton(text = "Export backup", onClick = { showBackupExportDialog = true })
                        GlassOutlinedPillButton(text = "Restore", onClick = { openBackupLauncher.launch(arrayOf("*/*")) })
                    }
                    if (lastBackupResult != null) {
                        Text(
                            text = lastBackupResult.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (lastBackupResult.succeeded) NerdPalette.LimeAccent else NerdPalette.Danger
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
                            if (updateDownloadProgress != null) {
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { updateDownloadProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp),
                                    color = NerdPalette.LimeAccent,
                                    trackColor = Color(0x22FFFFFF)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Downloading… ${(updateDownloadProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                            } else if (updateCheckResult.releaseUrl.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                GlassPillButton(
                                    text = "Install update in-app",
                                    accent = true,
                                    onClick = onInstallUpdateInApp
                                )
                            }
                            if (!updateDownloadStatus.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = updateDownloadStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NerdPalette.TextSecondary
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

        // Open Source, Star on GitHub, Privacy Policy & Terms of Service
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Open source & legal", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Licensed under GPL-3.0-or-later. 100% local storage with zero telemetry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                    GlassPillButton(
                        text = "Star Nerd on GitHub",
                        accent = true,
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/realmadede/Nerd"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassOutlinedPillButton(text = "Privacy Policy", onClick = { activeLegalDoc = "privacy" })
                        GlassOutlinedPillButton(text = "Terms of Service", onClick = { activeLegalDoc = "terms" })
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

    if (showBackupExportDialog) {
        var pass by remember { mutableStateOf("") }
        LiquidGlassModal(
            title = "Encrypt backup",
            onDismiss = { showBackupExportDialog = false },
            confirmText = "Export",
            confirmEnabled = pass.length >= 6,
            onConfirm = {
                onExportBackup(pass)
                showBackupExportDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = pass,
                onValueChange = { pass = it },
                placeholder = "Passphrase (min 6 chars)",
                visualTransformation = PasswordVisualTransformation()
            )
        }
    }

    if (pendingRestoreContent != null) {
        var pass by remember { mutableStateOf("") }
        LiquidGlassModal(
            title = "Restore backup",
            onDismiss = { pendingRestoreContent = null },
            confirmText = "Restore",
            confirmEnabled = pass.length >= 6,
            onConfirm = {
                onImportBackup(pendingRestoreContent!!, pass)
                pendingRestoreContent = null
            }
        ) {
            GlisseGlassTextField(
                value = pass,
                onValueChange = { pass = it },
                placeholder = "Backup passphrase",
                visualTransformation = PasswordVisualTransformation()
            )
        }
    }

    if (activeLegalDoc != null) {
        val isPrivacy = activeLegalDoc == "privacy"
        LiquidGlassModal(
            title = if (isPrivacy) "Privacy Policy" else "Terms of Service",
            onDismiss = { activeLegalDoc = null },
            confirmText = "Done",
            cancelText = "Close",
            onConfirm = { activeLegalDoc = null }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isPrivacy) PRIVACY_POLICY_SUMMARY else TERMS_OF_SERVICE_SUMMARY,
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
            }
        }
    }
}

private const val PRIVACY_POLICY_SUMMARY =
    "Nerd is 100% open-source and local-first.\n\n" +
        "1. Local-Only Data: Your display name, commitment rules, usage counters, Focus sessions, Tasks, Habits, and Expenses stay strictly on your Android device in local Room and DataStore storage.\n\n" +
        "2. Zero Accounts & Zero Telemetry: Nerd never requires sign-in, collects zero analytics or crash reports, and includes zero ad or tracking SDKs. Cloud backup is disabled.\n\n" +
        "3. Manual Updates Only: Network access is used exclusively when you manually tap Check or Install update in-app to query GitHub Releases (realmadede/Nerd).\n\n" +
        "4. Full Control: Export encrypted .nerdbackup files or PDF reports anytime, or remove all data by uninstalling Nerd."

private const val TERMS_OF_SERVICE_SUMMARY =
    "Nerd is free open-source software licensed under GPL-3.0-or-later.\n\n" +
        "1. Immutable Commitments: You choose the apps, daily limits (30–120 min), and commitment duration (minimum 14 days). Once activated, restrictions cannot be edited, paused, or cancelled until expiration.\n\n" +
        "2. Device Owner & Recovery: Device Owner enforces OS-level suspension and uninstall protection while keeping emergency calling and Android Settings accessible. Factory reset via Android Recovery always remains an OS-level fallback.\n\n" +
        "3. No Warranty: Provided AS IS without warranty under GPL-3.0. Expenses tracking is a personal local ledger and not financial advice."

@Composable
private fun ScorePill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = NerdPalette.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = NerdPalette.ObsidianBg, checkedTrackColor = NerdPalette.LimeAccent)
        )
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
