package org.commitmentblocker.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseCheckbox
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassMenuPopup
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.usage.InstalledAppInfo
import java.time.Instant
import java.time.ZonedDateTime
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
    installedApps: List<InstalledAppInfo> = emptyList(),
    resolveLabel: (String) -> String,
    onAddAppsToActive: (Map<String, Int>, Int) -> Unit = { _, _ -> },
    onAddBlockedDomainToActive: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val usageByPkg = remember(todayUsage) { todayUsage.associateBy { it.packageName } }
    val remainingMs = commitment.remainingMillisAt(trustedNowEpochMs)
    val remainingDays = if (remainingMs <= 0L) 0L else (remainingMs + 86_399_999L) / 86_400_000L
    val remainingHours = (remainingMs % 86_400_000L) / 3_600_000L
    val elapsedDays = commitment.elapsedDaysAt(trustedNowEpochMs)
    val totalDays = commitment.originalDurationDays.coerceAtLeast(1)
    val commitmentProgress = ((elapsedDays + 1).toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)
    val formatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    val expiresFormatted = remember(commitment) {
        Instant.ofEpochMilli(commitment.expiresAtEpochMs)
            .atZone(commitment.zoneId())
            .format(formatter)
    }
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var addAppsFlowStep by remember { mutableIntStateOf(0) } // 0 = dashboard, 1 = pick apps, 2 = limits & duration
    var pendingSelectedApps by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var pendingDurationDays by remember { mutableIntStateOf(CommitmentConstraints.DEFAULT_COMMITMENT_DAYS) }
    var showAddDomainModal by remember { mutableStateOf(false) }
    val lockedPackages = remember(commitment.apps) { commitment.apps.map { it.packageName }.toSet() }
    val availableAppsToAdd = remember(installedApps, lockedPackages) {
        installedApps
            .filter { it.isEligible && it.packageName !in lockedPackages }
            .sortedBy { it.displayName.lowercase() }
    }

    if (addAppsFlowStep == 1) {
        AddAppsSelectionScreen(
            availableApps = availableAppsToAdd,
            selectedLimits = pendingSelectedApps,
            onToggleApp = { pkg ->
                pendingSelectedApps = if (pendingSelectedApps.containsKey(pkg)) {
                    pendingSelectedApps - pkg
                } else {
                    pendingSelectedApps + (pkg to 45)
                }
            },
            onBack = {
                addAppsFlowStep = 0
                pendingSelectedApps = emptyMap()
            },
            onNext = { addAppsFlowStep = 2 }
        )
        return
    }

    if (addAppsFlowStep == 2) {
        AddAppsLimitsAndDurationScreen(
            selectedLimits = pendingSelectedApps,
            durationDays = pendingDurationDays,
            zoneId = commitment.zoneId(),
            resolveLabel = resolveLabel,
            onUpdateLimit = { pkg, mins ->
                pendingSelectedApps = pendingSelectedApps + (pkg to mins)
            },
            onUpdateDuration = { days ->
                pendingDurationDays = days.coerceAtLeast(CommitmentConstraints.MIN_COMMITMENT_DAYS)
            },
            onBack = { addAppsFlowStep = 1 },
            onConfirmLock = {
                onAddAppsToActive(pendingSelectedApps, pendingDurationDays)
                addAppsFlowStep = 0
                pendingSelectedApps = emptyMap()
                pendingDurationDays = CommitmentConstraints.DEFAULT_COMMITMENT_DAYS
            }
        )
        return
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
            val displayName = userDisplayName.trim().ifBlank { "NERD" }
            val initial = displayName.first().uppercaseChar().toString()
            val profileRows = remember(displayName, elapsedDays, totalDays, expiresFormatted) {
                listOf(
                    displayName to "Profile",
                    "Day ${elapsedDays + 1} of $totalDays" to "Commitment",
                    "Ends $expiresFormatted" to "Locked"
                )
            }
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
                        text = "Day ${elapsedDays + 1} of $totalDays",
                        style = MaterialTheme.typography.labelMedium,
                        color = NerdPalette.TextSecondary
                    )
                }

                Box {
                    LiquidGlassIconButton(
                        size = 42.dp,
                        onClick = { profileMenuExpanded = !profileMenuExpanded }
                    ) {
                        Text(
                            text = initial,
                            style = MaterialTheme.typography.titleMedium,
                            color = NerdPalette.TextPrimary
                        )
                    }
                    LiquidGlassMenuPopup(
                        expanded = profileMenuExpanded,
                        onDismiss = { profileMenuExpanded = false },
                        items = profileRows,
                        selectedItem = profileRows.first(),
                        itemLabel = { it.first },
                        itemSublabel = { it.second },
                        onSelect = { profileMenuExpanded = false }
                    )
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

        // Balanced architectural Commitment hero card with ticked-ruler progress meter
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tintColor = NerdPalette.PlumGlassTint,
                tintStrength = 0.44f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Locked commitment",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0x1EFFFFFF))
                                    .border(0.8.dp, Color(0x2EFFFFFF), CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Day ${elapsedDays + 1} / $totalDays",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = NerdPalette.TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        DotMatrixText(
                            text = "${remainingDays}D",
                            dotSize = 6.2.dp,
                            dotGap = 2.5.dp,
                            charGap = 8.dp
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${remainingHours}h left today",
                                style = MaterialTheme.typography.titleMedium,
                                color = NerdPalette.TextPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Ends $expiresFormatted",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                            Text(
                                text = "Resets at midnight",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextMuted
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Precision ticked-ruler progress bar (architectural hardware meter)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                    ) {
                        val barH = 6.dp.toPx()
                        val barRadius = CornerRadius(barH / 2f, barH / 2f)
                        val barTop = 2.dp.toPx()
                        drawRoundRect(
                            color = Color(0x22FFFFFF),
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barH),
                            cornerRadius = barRadius
                        )
                        val fillW = (size.width * commitmentProgress).coerceAtLeast(barH)
                        drawRoundRect(
                            color = NerdPalette.LimeAccent,
                            topLeft = Offset(0f, barTop),
                            size = Size(fillW, barH),
                            cornerRadius = barRadius
                        )
                        // Crisp white vertical indicator needle
                        val needleW = 2.5.dp.toPx()
                        val needleX = (size.width * commitmentProgress).coerceIn(needleW, size.width - needleW)
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(needleX - needleW / 2f, barTop - 1.5.dp.toPx()),
                            size = Size(needleW, barH + 3.dp.toPx()),
                            cornerRadius = CornerRadius(needleW / 2f, needleW / 2f)
                        )
                        // Subtle architectural ruler ticks below the bar
                        val ticks = 30
                        val tickTop = barTop + barH + 4.dp.toPx()
                        for (i in 0..ticks) {
                            val x = size.width * (i / ticks.toFloat())
                            val major = i % 5 == 0
                            val len = if (major) 6.dp.toPx() else 3.5.dp.toPx()
                            drawLine(
                                color = if (major) Color(0x46FFFFFF) else Color(0x20FFFFFF),
                                start = Offset(x, tickTop),
                                end = Offset(x, tickTop + len),
                                strokeWidth = if (major) 1.2.dp.toPx() else 0.9.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        }

        if (protectionStatus != null) {
            item {
                val isDeviceOwner = protectionStatus.isFullEnforcementConfirmed
                val isAccessibilityActive = protectionStatus.isUsageStatsGranted && protectionStatus.isAccessibilityEnabled
                val isUsageOnly = protectionStatus.isUsageStatsGranted
                if (isDeviceOwner || isAccessibilityActive) {
                    // Slim single-line status bar when healthy (no bulky extra card)
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        tintColor = Color(0xFF222428),
                        tintStrength = 0.34f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(NerdPalette.Success)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (isDeviceOwner) {
                                    "OS-level Shield active · Limits & uninstall locked"
                                } else {
                                    "Shield active · Limits, schedules & websites protected"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                } else {
                    val cardTint = if (isUsageOnly) Color(0xFF3A2D18) else Color(0xFF4D1F1F)
                    val iconTint = if (isUsageOnly) Color(0xFFFBBF24) else NerdPalette.Danger
                    val statusTitle = if (isUsageOnly) "Usage tracking active" else "Usage Access needed"
                    val statusSubtitle = if (isUsageOnly) {
                        "Enable Accessibility in System for instant app & website blocking"
                    } else {
                        "Enable Usage Access in System to track daily limits"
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
                                imageVector = Icons.Default.Warning,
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
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Daily allowances", style = MaterialTheme.typography.titleMedium)
                if (availableAppsToAdd.isNotEmpty()) {
                    LiquidGlassIconButton(
                        size = 32.dp,
                        onClick = {
                            pendingSelectedApps = emptyMap()
                            pendingDurationDays = CommitmentConstraints.DEFAULT_COMMITMENT_DAYS
                            addAppsFlowStep = 1
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add apps to Shield",
                            tint = NerdPalette.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        items(commitment.apps, key = { it.packageName }) { rule ->
            val usage = usageByPkg[rule.packageName]
            val usedMinutes = ((usage?.usedMillis ?: 0L) / 60_000L).toInt()
            val limitMinutes = rule.dailyLimitMinutes
            val progress = (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
            val isRuleCompleted = rule.isExpiredAt(trustedNowEpochMs, commitment.expiresAtEpochMs)
            val ruleRemainingMs = rule.remainingMillisAt(trustedNowEpochMs, commitment.expiresAtEpochMs)
            val ruleRemainingDays = if (ruleRemainingMs <= 0L) 0L else (ruleRemainingMs + 86_399_999L) / 86_400_000L
            val isBlocked = !isRuleCompleted && (usage?.isSuspended == true || usage?.isLimitReached == true)
            val appName = resolveLabel(rule.packageName)
            val appInitial = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            val appIconBitmap = remember(rule.packageName) {
                try {
                    val drawable = context.packageManager.getApplicationIcon(rule.packageName)
                    drawable.toBitmap(width = 96, height = 96).asImageBitmap()
                } catch (_: Exception) {
                    null
                }
            }

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF202327))
                                    .border(0.8.dp, Color(0xFF2F3336), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (appIconBitmap != null) {
                                    Image(
                                        bitmap = appIconBitmap,
                                        contentDescription = appName,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                    )
                                } else {
                                    Text(
                                        text = appInitial,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = NerdPalette.TextPrimary
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = appName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isRuleCompleted) "Unlocked" else "${ruleRemainingDays}d left",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isRuleCompleted) NerdPalette.Success else NerdPalette.TextSecondary
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isBlocked) Icons.Default.Block else Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (isBlocked) NerdPalette.Danger else NerdPalette.Success
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when {
                                    isRuleCompleted -> "Completed"
                                    isBlocked -> "Locked"
                                    else -> "Active"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    isRuleCompleted -> NerdPalette.Success
                                    isBlocked -> NerdPalette.Danger
                                    else -> NerdPalette.TextSecondary
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    LinearProgressIndicator(
                        progress = { if (isRuleCompleted) 1f else progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                        color = when {
                            isRuleCompleted -> NerdPalette.Success
                            isBlocked -> NerdPalette.Danger
                            else -> NerdPalette.LimeAccent
                        },
                        trackColor = Color(0x1EFFFFFF),
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "$usedMinutes / $limitMinutes min", style = MaterialTheme.typography.labelMedium)
                        val remainingMin = (limitMinutes - usedMinutes).coerceAtLeast(0)
                        Text(
                            text = when {
                                isRuleCompleted -> "Commitment finished"
                                isBlocked -> "Locked until midnight"
                                else -> "$remainingMin min left"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isRuleCompleted -> NerdPalette.Success
                                isBlocked -> NerdPalette.Danger
                                else -> NerdPalette.TextSecondary
                            }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Blocked websites", style = MaterialTheme.typography.titleMedium)
                LiquidGlassIconButton(
                    size = 32.dp,
                    onClick = { showAddDomainModal = true }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add blocked website",
                        tint = NerdPalette.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (blockedDomains.isEmpty()) {
                        Text(
                            text = "No websites blocked yet · tap + to add",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    } else {
                        blockedDomains.forEach { domain ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = NerdPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NerdPalette.TextPrimary
                                )
                            }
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

    if (showAddDomainModal) {
        var domainInput by remember { mutableStateOf("") }
        val normalizedPreview = domainInput.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
        val isValidDomain = normalizedPreview.length >= 3 && normalizedPreview.contains('.')

        LiquidGlassModal(
            title = "Block website",
            onDismiss = { showAddDomainModal = false },
            confirmText = "Lock site",
            confirmEnabled = isValidDomain,
            onConfirm = {
                onAddBlockedDomainToActive(domainInput)
                showAddDomainModal = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Once added, this website stays blocked across supported browsers until $expiresFormatted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlisseGlassTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    placeholder = "e.g. instagram.com"
                )
            }
        }
    }
}

@Composable
private fun AddAppsSelectionScreen(
    availableApps: List<InstalledAppInfo>,
    selectedLimits: Map<String, Int>,
    onToggleApp: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(availableApps, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) availableApps
        else availableApps.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .padding(bottom = 96.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassIconButton(size = 38.dp, onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Add apps to Shield", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${selectedLimits.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = NerdPalette.TextSecondary
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        GlisseGlassTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search apps"
        )

        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val isSelected = selectedLimits.containsKey(app.packageName)
                val iconBitmap = remember(app.packageName) {
                    app.icon?.toBitmap(width = 84, height = 84)?.asImageBitmap()
                }
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleApp(app.packageName) },
                    cornerRadius = 18.dp,
                    tintColor = if (isSelected) Color(0xFF122638) else Color(0xFF16181C),
                    tintStrength = if (isSelected) 0.62f else 0.50f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF202327)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (iconBitmap != null) {
                                Image(
                                    bitmap = iconBitmap,
                                    contentDescription = app.displayName,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                )
                            } else {
                                Text(
                                    text = app.displayName.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                        Text(
                            text = app.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        GlisseCheckbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleApp(app.packageName) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        GlassPillButton(
            text = if (selectedLimits.isEmpty()) "Select at least 1 app" else "Set limits & days (${selectedLimits.size})",
            enabled = selectedLimits.isNotEmpty(),
            accent = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = onNext
        )
    }
}

@Composable
private fun AddAppsLimitsAndDurationScreen(
    selectedLimits: Map<String, Int>,
    durationDays: Int,
    zoneId: java.time.ZoneId,
    resolveLabel: (String) -> String,
    onUpdateLimit: (String, Int) -> Unit,
    onUpdateDuration: (Int) -> Unit,
    onBack: () -> Unit,
    onConfirmLock: () -> Unit
) {
    val formatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    val projectedEndDate = remember(durationDays, zoneId) {
        ZonedDateTime.now(zoneId).plusDays(durationDays.toLong()).format(formatter)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .padding(bottom = 96.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassIconButton(size = 38.dp, onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Limits & duration", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Locks until $projectedEndDate",
                    style = MaterialTheme.typography.labelMedium,
                    color = NerdPalette.LimeAccent
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Commitment duration", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "These new apps stay locked for $durationDays days (until $projectedEndDate) and cannot be removed early.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidGlassIconButton(
                                size = 34.dp,
                                onClick = { onUpdateDuration(durationDays - 1) }
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease days", modifier = Modifier.size(16.dp))
                            }
                            listOf(14, 30, 60, 90).forEach { preset ->
                                GlassStretchChip(
                                    text = "${preset}d",
                                    selected = durationDays == preset,
                                    onClick = { onUpdateDuration(preset) }
                                )
                            }
                            LiquidGlassIconButton(
                                size = 34.dp,
                                onClick = { onUpdateDuration(durationDays + 1) }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase days", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            items(selectedLimits.entries.sortedBy { resolveLabel(it.key).lowercase() }, key = { it.key }) { (pkg, limitMin) ->
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(resolveLabel(pkg), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "$limitMin min/day",
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.LimeAccent
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidGlassIconButton(
                                size = 34.dp,
                                onClick = {
                                    onUpdateLimit(
                                        pkg,
                                        (limitMin - 5).coerceAtLeast(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES)
                                    )
                                }
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease limit", modifier = Modifier.size(16.dp))
                            }
                            listOf(30, 45, 60, 90, 120).forEach { preset ->
                                GlassStretchChip(
                                    text = "${preset}m",
                                    selected = limitMin == preset,
                                    onClick = { onUpdateLimit(pkg, preset) }
                                )
                            }
                            LiquidGlassIconButton(
                                size = 34.dp,
                                onClick = {
                                    onUpdateLimit(
                                        pkg,
                                        (limitMin + 5).coerceAtMost(CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES)
                                    )
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase limit", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        GlassPillButton(
            text = "Lock ${selectedLimits.size} ${if (selectedLimits.size == 1) "app" else "apps"} for ${durationDays}d",
            accent = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = onConfirmLock
        )
    }
}
