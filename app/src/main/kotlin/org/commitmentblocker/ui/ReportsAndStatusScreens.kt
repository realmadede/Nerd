package org.commitmentblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.analytics.DisciplineScoreBreakdown
import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.backup.AutoSyncInterval
import org.commitmentblocker.backup.BackupResult
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.CircadianActivityCard
import org.commitmentblocker.ui.components.DisciplineHeatmapCard
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.FinancialPulseInsightsCard
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.GlissePasswordTextField
import org.commitmentblocker.ui.components.HabitStreaksInsightsCard
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSegmentedControl
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.components.SingleAccentBarChart
import org.commitmentblocker.ui.components.TrackedAppUsageInsightsCard
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.update.UpdateCheckResult
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun UsageReportsScreen(
    commitment: Commitment?,
    todayUsage: List<DailyAppUsage>,
    historicalUsage: List<DailyAppUsage>,
    usageSessions: List<UsageSessionSummary>,
    focusSessions: List<FocusSessionEntity>,
    habits: List<DailyHabitEntity>,
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    incomes: List<IncomeEntity>,
    budgets: List<ExpenseBudgetEntity>,
    subscriptions: List<RecurringExpenseEntity>,
    adaptiveReport: AdaptiveAnalysisReport?,
    disciplineScore: DisciplineScoreBreakdown?,
    usageTrackingAvailable: Boolean,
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
            .liquidVerticalOverscrollStretch()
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
                            Text("Today", style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextSecondary)
                        }
                        Spacer(Modifier.height(10.dp))
                        DotMatrixText(
                            text = "%02d".format(disciplineScore.totalScore),
                            dotSize = 6.dp,
                            dotGap = 2.5.dp,
                            charGap = 10.dp
                        )
                        Spacer(Modifier.height(8.dp))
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
                            color = NerdPalette.TextPrimary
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

        // 1. Tracked App Usage & Opens + 7-Day Screen-Time Trend
        if (commitment != null) {
            item {
                TrackedAppUsageInsightsCard(
                    commitment = commitment,
                    todayUsage = todayUsage,
                    historicalUsage = historicalUsage,
                    resolveLabel = resolveLabel
                )
            }
        }

        // 2. 28-Day Discipline & Habit Consistency Heatmap
        item {
            DisciplineHeatmapCard(
                focusSessions = focusSessions,
                historicalUsage = historicalUsage,
                habits = habits
            )
        }

        // 3. 24-Hour Circadian Rhythm (Focus vs. Tracked Apps)
        item {
            CircadianActivityCard(
                focusSessions = focusSessions,
                usageSessions = usageSessions,
                historicalUsage = historicalUsage,
                timezoneId = commitment?.timezoneId ?: ZoneId.systemDefault().id,
                usageTrackingAvailable = usageTrackingAvailable
            )
        }

        // 4. Habit Streaks & Today's Progress
        item {
            HabitStreaksInsightsCard(habits = habits)
        }

        // 5. Financial Pulse Snapshot
        item {
            FinancialPulseInsightsCard(
                selectedCurrency = selectedCurrency,
                expenses = expenses,
                incomes = incomes,
                budgets = budgets,
                subscriptions = subscriptions
            )
        }

        if (commitment == null) {
            item {
                NerdEmptyStateCard(
                    icon = Icons.Default.Insights,
                    title = "No commitment data yet",
                    subtitle = "Activate a commitment on Shield to unlock Adaptive analysis"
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
            .liquidVerticalOverscrollStretch()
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
    onUpdateUserName: (String) -> Unit,
    protectionStatus: DeviceProtectionStatus?,
    hasDndPermission: Boolean,
    auditEvents: List<EnforcementAuditEntity>,
    grayscaleDuringFocus: Boolean,
    isSystemGrayscaleActive: Boolean,
    focusSuspendTrackedApps: Boolean,
    mindfulFrictionEnabled: Boolean,
    suppressBlockedNotifications: Boolean,
    hasNotificationListenerPermission: Boolean,
    trackedApps: List<Pair<String, String>> = emptyList(),
    biometricLockEnabled: Boolean,
    lastBackupResult: BackupResult?,
    cloudSyncUri: String,
    cloudSyncProviderName: String,
    cloudSyncFileName: String,
    lastCloudSyncEpochMs: Long,
    lastCloudSyncError: String,
    autoSyncInterval: AutoSyncInterval,
    hasAutoSyncPassphrase: Boolean,
    isCheckingUpdates: Boolean,
    updateCheckResult: UpdateCheckResult?,
    updateDownloadProgress: Float?,
    updateDownloadStatus: String?,
    isUpdateApkReadyToInstall: Boolean,
    onToggleGrayscale: (Boolean) -> Unit,
    onToggleFocusSuspendApps: (Boolean) -> Unit,
    onToggleMindfulFriction: (Boolean) -> Unit,
    onToggleSuppressBlockedNotifications: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onExportBackup: (String) -> Unit,
    onImportBackup: (String, String, (BackupResult) -> Unit) -> Unit,
    onLinkCloudSyncUri: (Uri) -> Unit,
    onSyncToDrive: (Uri, String, (BackupResult) -> Unit) -> Unit,
    onUpdateAutoSyncInterval: (AutoSyncInterval, String?, (BackupResult) -> Unit) -> Unit,
    onClearBackupResult: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdateInApp: () -> Unit,
    onClearUpdateStatus: () -> Unit
) {
    val context = LocalContext.current
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var pendingDriveSyncUri by remember { mutableStateOf<Uri?>(null) }
    var pendingAutoSyncInterval by remember { mutableStateOf<AutoSyncInterval?>(null) }
    var pendingRestoreContent by remember { mutableStateOf<String?>(null) }
    var activeLegalDoc by remember { mutableStateOf<String?>(null) }
    var showBannerFlashAppsModal by remember { mutableStateOf(false) }

    fun openAppNotificationSettings(pkg: String) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }

    // Auto-dismiss transient backup status after 4 seconds
    LaunchedEffect(lastBackupResult) {
        if (lastBackupResult != null) {
            kotlinx.coroutines.delay(4_000L)
            onClearBackupResult()
        }
    }

    val createDriveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            onLinkCloudSyncUri(uri)
            pendingDriveSyncUri = uri
        }
    }

    // Auto-dismiss transient update status messages after 3 seconds
    LaunchedEffect(updateCheckResult, updateDownloadStatus) {
        val isTransient = updateCheckResult is UpdateCheckResult.UpToDate ||
            updateCheckResult is UpdateCheckResult.Failed ||
            !updateDownloadStatus.isNullOrBlank()
        if (isTransient) {
            kotlinx.coroutines.delay(3_000L)
            onClearUpdateStatus()
        }
    }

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
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "System",
                    style = MaterialTheme.typography.headlineLarge,
                    color = NerdPalette.TextPrimary
                )

                LiquidGlassSurface(
                    modifier = Modifier
                        .widthIn(max = 232.dp)
                        .clickable { showEditProfileDialog = true },
                    cornerRadius = 22.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.72f
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF202327)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = "Profile",
                                tint = NerdPalette.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = userDisplayName.ifBlank { "NERD" }.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Private local profile",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LiquidGlassIconButton(
                            size = 28.dp,
                            onClick = { showEditProfileDialog = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit profile name",
                                tint = NerdPalette.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // Clean user-friendly Permissions card (replaced raw developer Android policy diagnostics)
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Permissions", style = MaterialTheme.typography.titleMedium)
                    StatusRow("Usage Access (app limits)", protectionStatus?.isUsageStatsGranted == true)
                    StatusRow("Do Not Disturb (Focus Mode)", hasDndPermission)
                    StatusRow("Accessibility (optional friction)", protectionStatus?.isAccessibilityEnabled == true)

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = "Usage",
                            modifier = Modifier.weight(0.95f),
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        )
                        GlassOutlinedPillButton(
                            text = "DND",
                            modifier = Modifier.weight(0.85f),
                            onClick = onOpenDndSettings
                        )
                        GlassOutlinedPillButton(
                            text = "Accessibility",
                            modifier = Modifier.weight(1.25f),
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
                    if (protectionStatus?.isDeviceOwner == true) {
                        ToggleRow("Grayscale screen during Focus", grayscaleDuringFocus, onToggleGrayscale)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Grayscale screen", style = MaterialTheme.typography.bodyMedium)
                                    if (isSystemGrayscaleActive) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Grayscale active",
                                            tint = NerdPalette.LimeAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isSystemGrayscaleActive) "Active on this device" else "Off · tap to open color settings",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSystemGrayscaleActive) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            GlassOutlinedPillButton(
                                text = if (isSystemGrayscaleActive) "Manage" else "Open",
                                onClick = {
                                    val colorIntent = Intent("com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    val fallback = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    try {
                                        context.startActivity(colorIntent)
                                    } catch (_: Exception) {
                                        context.startActivity(fallback)
                                    }
                                }
                            )
                        }
                    }
                    ToggleRow("Lock tracked apps during Focus", focusSuspendTrackedApps, onToggleFocusSuspendApps)
                    ToggleRow("10s pause before tracked apps", mindfulFrictionEnabled, onToggleMindfulFriction)
                    ToggleRow(
                        label = if (hasNotificationListenerPermission) {
                            "Hide notifications from locked apps"
                        } else {
                            "Hide notifications from locked apps (tap to allow)"
                        },
                        checked = suppressBlockedNotifications && hasNotificationListenerPermission,
                        onCheckedChange = { enable ->
                            if (enable && !hasNotificationListenerPermission) {
                                onToggleSuppressBlockedNotifications(true)
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                }
                            } else {
                                onToggleSuppressBlockedNotifications(enable)
                            }
                        }
                    )
                    if (suppressBlockedNotifications && hasNotificationListenerPermission && trackedApps.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Stop banner flash", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Turn off Pop on screen for locked apps",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            GlassOutlinedPillButton(
                                text = if (trackedApps.size == 1) "Open" else "Apps",
                                onClick = {
                                    if (trackedApps.size == 1) {
                                        openAppNotificationSettings(trackedApps.first().first)
                                    } else {
                                        showBannerFlashAppsModal = true
                                    }
                                }
                            )
                        }
                    }
                    ToggleRow("Lock Expenses with PIN or Biometrics", biometricLockEnabled, onToggleBiometricLock)
                }
            }
        }

        // Password-Encrypted Local Backup & Universal Cloud Drive Sync (Google Drive, OneDrive, Samsung, Nextcloud, etc.)
        item {
            val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }
            val autoSyncOptions = remember { AutoSyncInterval.entries }
            val selectedAutoSyncIndex = autoSyncOptions.indexOf(autoSyncInterval).coerceAtLeast(0)

            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted backup & Drive sync", style = MaterialTheme.typography.titleMedium)

                    if (cloudSyncUri.isNotBlank()) {
                        val hasError = lastCloudSyncError.isNotBlank()
                        val hasSynced = lastCloudSyncEpochMs > 0L
                        val statusTitle = when {
                            hasError -> "$driveLabel sync paused"
                            hasSynced -> "Synced to $driveLabel"
                            else -> "Connected to $driveLabel"
                        }
                        val statusSub = when {
                            hasError -> lastCloudSyncError
                            hasSynced -> "Last synced ${formatSyncTimestamp(lastCloudSyncEpochMs)}"
                            else -> "Ready to sync"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (hasError) Icons.Default.Error else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = when {
                                    hasError -> NerdPalette.Danger
                                    hasSynced -> NerdPalette.LimeAccent
                                    else -> NerdPalette.TextSecondary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = statusTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        hasError -> NerdPalette.Danger
                                        hasSynced -> NerdPalette.LimeAccent
                                        else -> NerdPalette.TextPrimary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = statusSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Back up locally or sync an encrypted file to Google Drive, OneDrive, Nextcloud, or any Drive on your phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = if (cloudSyncUri.isNotBlank()) "Sync Drive" else "Link Drive",
                            modifier = Modifier.weight(1.15f),
                            onClick = {
                                if (cloudSyncUri.isNotBlank()) {
                                    pendingDriveSyncUri = Uri.parse(cloudSyncUri)
                                } else {
                                    createDriveBackupLauncher.launch("Nerd-Sync.nerdbackup")
                                }
                            }
                        )
                        GlassOutlinedPillButton(
                            text = "Local",
                            modifier = Modifier.weight(0.9f),
                            onClick = { showBackupExportDialog = true }
                        )
                        GlassOutlinedPillButton(
                            text = "Restore",
                            modifier = Modifier.weight(0.95f),
                            onClick = { openBackupLauncher.launch(arrayOf("*/*")) }
                        )
                    }

                    if (cloudSyncUri.isNotBlank()) {
                        HorizontalDivider(color = Color(0xFF2F3336))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Auto-sync", style = MaterialTheme.typography.labelLarge, color = NerdPalette.TextPrimary)
                            Text(
                                text = if (autoSyncInterval == AutoSyncInterval.OFF) "Off"
                                else "${autoSyncInterval.description} · $driveLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (autoSyncInterval == AutoSyncInterval.OFF) NerdPalette.TextSecondary else NerdPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LiquidGlassSegmentedControl(
                            options = autoSyncOptions.map { it.shortLabel },
                            selectedIndex = selectedAutoSyncIndex,
                            onSelect = { idx ->
                                val chosen = autoSyncOptions[idx]
                                if (chosen == autoSyncInterval) return@LiquidGlassSegmentedControl
                                if (chosen == AutoSyncInterval.OFF || hasAutoSyncPassphrase) {
                                    onUpdateAutoSyncInterval(chosen, null) {}
                                } else {
                                    pendingAutoSyncInterval = chosen
                                }
                            }
                        )
                        GlassOutlinedPillButton(
                            text = "Change Drive",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { createDriveBackupLauncher.launch("Nerd-Sync.nerdbackup") }
                        )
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
                        text = "Check for the latest Nerd release",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                    when (updateCheckResult) {
                        is UpdateCheckResult.UpToDate -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Up to date",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.LimeAccent
                            )
                        }
                        is UpdateCheckResult.UpdateAvailable -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Update ready: ${updateCheckResult.latestVersion}",
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.LimeAccent
                            )
                            if (updateDownloadProgress != null) {
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { updateDownloadProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape),
                                    color = NerdPalette.LimeAccent,
                                    trackColor = Color(0x22FFFFFF),
                                    gapSize = 0.dp,
                                    drawStopIndicator = {}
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
                                    text = if (isUpdateApkReadyToInstall) "Install update" else "Download update",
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
                                text = "Couldn't check for updates",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.Danger
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }

        // Dedicated About Nerd card with all app metadata
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("About Nerd", style = MaterialTheme.typography.titleMedium)
                    AboutInfoRow("Version", "v${BuildConfig.VERSION_NAME}")
                    AboutInfoRow("Built by", "Bagomwa Raphael")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "License",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary,
                            modifier = Modifier.width(72.dp)
                        )
                        Text(
                            text = "PolyForm Noncommercial License 1.0.0",
                            style = MaterialTheme.typography.labelMedium.copy(
                                textDecoration = TextDecoration.Underline
                            ),
                            color = NerdPalette.LimeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .weight(1f)
                                .basicMarquee()
                                .clickable {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://polyformproject.org/licenses/noncommercial/1.0.0")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                        )
                    }
                    HorizontalDivider(color = Color(0xFF2F3336))
                    AboutInfoRow("Privacy", "100% Local · Zero Telemetry")
                    Spacer(Modifier.height(6.dp))
                    GlassPillButton(
                        text = "Star Nerd on GitHub",
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/realmadede/Nerd"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassOutlinedPillButton(
                            text = "Privacy Policy",
                            onClick = { activeLegalDoc = "privacy" },
                            modifier = Modifier.weight(1f)
                        )
                        GlassOutlinedPillButton(
                            text = "Terms of Service",
                            onClick = { activeLegalDoc = "terms" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Email the developer",
                            style = MaterialTheme.typography.labelMedium.copy(textDecoration = TextDecoration.Underline),
                            color = NerdPalette.LimeAccent,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .clickable {
                                    val mailIntent = Intent(
                                        Intent.ACTION_SENDTO,
                                        Uri.parse("mailto:bagomwaraphael@gmail.com?subject=Nerd%20App%20Feedback")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    try {
                                        context.startActivity(mailIntent)
                                    } catch (_: Exception) {
                                    }
                                }
                        )
                    }
                }
            }
        }
    }

    if (pendingDriveSyncUri != null) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }
        val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }

        LiquidGlassModal(
            title = "Sync to $driveLabel",
            onDismiss = { if (!isVerifying) pendingDriveSyncUri = null },
            confirmText = if (isVerifying) "Syncing…" else "Sync",
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Passphrase must be at least 6 characters"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onSyncToDrive(pendingDriveSyncUri!!, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        pendingDriveSyncUri = null
                    } else {
                        inlineError = result.message.ifBlank { "Incorrect passphrase" }
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (pendingAutoSyncInterval != null) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }
        val chosen = pendingAutoSyncInterval!!
        val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }

        LiquidGlassModal(
            title = "Auto-sync (${chosen.shortLabel})",
            onDismiss = { if (!isVerifying) pendingAutoSyncInterval = null },
            confirmText = if (isVerifying) "Checking…" else "Enable",
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Passphrase must be at least 6 characters"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onUpdateAutoSyncInterval(chosen, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        pendingAutoSyncInterval = null
                    } else {
                        inlineError = result.message.ifBlank { "Incorrect passphrase" }
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Syncs to $driveLabel ${chosen.description.lowercase()}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (showBackupExportDialog) {
        var pass by remember { mutableStateOf("") }
        var confirmPass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        val passphrasesMatch = pass.length >= 6 && pass == confirmPass
        val mismatchVisible = confirmPass.isNotEmpty() && pass != confirmPass

        LiquidGlassModal(
            title = "Local backup",
            onDismiss = { showBackupExportDialog = false },
            confirmText = "Export",
            confirmEnabled = pass.isNotEmpty() && confirmPass.isNotEmpty(),
            onConfirm = {
                when {
                    pass.length < 6 -> {
                        inlineError = "Passphrase must be at least 6 characters"
                        shakeTrigger++
                    }
                    pass != confirmPass -> {
                        inlineError = "Passphrases don't match"
                        shakeTrigger++
                    }
                    else -> {
                        onExportBackup(pass)
                        showBackupExportDialog = false
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null && pass.length < 6,
                    shakeTrigger = if (pass.length < 6) shakeTrigger else 0
                )
                GlissePasswordTextField(
                    value = confirmPass,
                    onValueChange = {
                        confirmPass = it
                        inlineError = null
                    },
                    placeholder = "Confirm passphrase",
                    isError = mismatchVisible || (inlineError != null && pass != confirmPass),
                    shakeTrigger = if (pass != confirmPass) shakeTrigger else 0
                )
                PassphraseMatchFeedbackRow(
                    matched = passphrasesMatch,
                    errorText = inlineError ?: if (mismatchVisible) "Passphrases don't match" else null
                )
            }
        }
    }

    if (pendingRestoreContent != null) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }

        LiquidGlassModal(
            title = "Restore backup",
            onDismiss = { if (!isVerifying) pendingRestoreContent = null },
            confirmText = if (isVerifying) "Checking…" else "Restore",
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Incorrect passphrase"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onImportBackup(pendingRestoreContent!!, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        pendingRestoreContent = null
                    } else {
                        inlineError = "Incorrect passphrase"
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Backup passphrase",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (showEditProfileDialog) {
        var nameDraft by remember(userDisplayName) { mutableStateOf(userDisplayName) }
        LiquidGlassModal(
            title = "Edit profile",
            onDismiss = { showEditProfileDialog = false },
            confirmText = "Save",
            confirmAccent = true,
            confirmEnabled = nameDraft.trim().isNotEmpty(),
            onConfirm = {
                onUpdateUserName(nameDraft)
                showEditProfileDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlisseGlassTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Your name"
                )
                Text(
                    text = "Stored locally on this device in uppercase.",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.TextSecondary
                )
            }
        }
    }

    if (showBannerFlashAppsModal) {
        LiquidGlassModal(
            title = "Stop banner flash",
            onDismiss = { showBannerFlashAppsModal = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showBannerFlashAppsModal = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Turn off \"Pop on screen\" or \"Floating notifications\" for each locked app so banners never flash before Nerd clears them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                trackedApps.forEach { (pkg, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NerdPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(10.dp))
                        GlassOutlinedPillButton(
                            text = "Open",
                            onClick = { openAppNotificationSettings(pkg) }
                        )
                    }
                }
            }
        }
    }

    if (activeLegalDoc != null) {
        val isPrivacy = activeLegalDoc == "privacy"
        LiquidGlassModal(
            title = if (isPrivacy) "Privacy Policy" else "Terms of Service",
            onDismiss = { activeLegalDoc = null },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { activeLegalDoc = null }
        ) {
            Text(
                text = if (isPrivacy) PRIVACY_POLICY_SUMMARY else TERMS_OF_SERVICE_SUMMARY,
                style = MaterialTheme.typography.bodySmall,
                color = NerdPalette.TextSecondary
            )
        }
    }
}

private const val PRIVACY_POLICY_SUMMARY =
    "Your data belongs to you.\n\n" +
        "1. Stays on your phone: Your profile name, app limits, Focus sessions, and expenses are saved privately on your device.\n\n" +
        "2. No accounts, no tracking: Nerd does not require sign-in, shows no ads, and never collects analytics or personal information.\n\n" +
        "3. Optional backups & updates: Nerd only uses the internet when you manually check for app updates, or if you choose to save an encrypted backup to your own cloud drive (locked with your passphrase).\n\n" +
        "4. You're in control: Export your backups or PDF statements anytime, or delete everything simply by uninstalling Nerd."

private const val TERMS_OF_SERVICE_SUMMARY =
    "Simple, fair terms for using Nerd.\n\n" +
        "1. Locked commitments: You choose which apps to limit, your daily allowances, and how long your commitment lasts. Once started, a commitment cannot be edited, paused, or cancelled until it ends.\n\n" +
        "2. Safety first: Phone calls, emergency calling, and your device Settings always remain accessible.\n\n" +
        "3. Personal use: Nerd is provided as-is to help with personal focus and budgeting. The Expenses tab is a personal tracker and does not provide financial advice."

@Composable
private fun PassphraseMatchFeedbackRow(
    matched: Boolean,
    errorText: String?
) {
    when {
        !errorText.isNullOrBlank() -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Error,
                    contentDescription = null,
                    tint = NerdPalette.Danger,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.Danger
                )
            }
        }
        matched -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = NerdPalette.LimeAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Passphrases match",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.LimeAccent
                )
            }
        }
    }
}

private fun formatSyncTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val zoned = Instant.ofEpochMilli(epochMs).atZone(zone)
    val today = LocalDate.now(zone)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val dateFmt = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
    return when (zoned.toLocalDate()) {
        today -> "Today, ${zoned.format(timeFmt)}"
        today.minusDays(1) -> "Yesterday, ${zoned.format(timeFmt)}"
        else -> zoned.format(dateFmt)
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextPrimary)
    }
    HorizontalDivider(color = Color(0xFF2F3336))
}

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
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NerdPalette.LimeAccent,
                checkedBorderColor = NerdPalette.LimeAccent,
                uncheckedThumbColor = Color(0xFF71767B),
                uncheckedTrackColor = Color(0xFF16181C),
                uncheckedBorderColor = Color(0xFF2F3336)
            )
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
    HorizontalDivider(color = Color(0xFF2F3336))
}
