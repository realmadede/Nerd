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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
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
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassMenuPopup
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.usage.InstalledAppInfo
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
    installedApps: List<InstalledAppInfo> = emptyList(),
    resolveLabel: (String) -> String,
    onAddAppToActive: (String, Int) -> Unit = { _, _ -> },
    onAddBlockedDomainToActive: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val usageByPkg = remember(todayUsage) { todayUsage.associateBy { it.packageName } }
    val remainingMs = commitment.remainingMillisAt(trustedNowEpochMs)
    val remainingDays = remainingMs / 86_400_000L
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
    var showAddAppModal by remember { mutableStateOf(false) }
    var showAddDomainModal by remember { mutableStateOf(false) }
    val lockedPackages = remember(commitment.apps) { commitment.apps.map { it.packageName }.toSet() }
    val availableAppsToAdd = remember(installedApps, lockedPackages) {
        installedApps
            .filter { it.isEligible && it.packageName !in lockedPackages }
            .sortedBy { it.displayName.lowercase() }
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
                            text = "Immutable commitment",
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
                    GlassOutlinedPillButton(
                        text = "+ Add app",
                        onClick = { showAddAppModal = true }
                    )
                }
            }
        }

        items(commitment.apps, key = { it.packageName }) { rule ->
            val usage = usageByPkg[rule.packageName]
            val usedMinutes = ((usage?.usedMillis ?: 0L) / 60_000L).toInt()
            val limitMinutes = rule.dailyLimitMinutes
            val progress = (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
            val isBlocked = usage?.isSuspended == true || usage?.isLimitReached == true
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
                            Text(
                                text = appName,
                                style = MaterialTheme.typography.titleMedium
                            )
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
                                text = if (isBlocked) "Locked" else "Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBlocked) NerdPalette.Danger else NerdPalette.TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                        color = if (isBlocked) NerdPalette.Danger else NerdPalette.LimeAccent,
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
                            text = if (isBlocked) "Locked until midnight" else "$remainingMin min left",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBlocked) NerdPalette.Danger else NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }

        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Blocked websites", style = MaterialTheme.typography.titleSmall)
                        GlassOutlinedPillButton(
                            text = "+ Add site",
                            onClick = { showAddDomainModal = true }
                        )
                    }
                    if (blockedDomains.isEmpty()) {
                        Text(
                            text = "No websites blocked yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    } else {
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

    if (showAddAppModal) {
        var searchQuery by remember { mutableStateOf("") }
        var selectedPkg by remember { mutableStateOf<String?>(null) }
        var limitMinutes by remember { mutableIntStateOf(45) }
        val filteredApps = remember(availableAppsToAdd, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) availableAppsToAdd
            else availableAppsToAdd.filter { it.displayName.contains(q, ignoreCase = true) }
        }

        LiquidGlassModal(
            title = "Add app to Shield",
            onDismiss = { showAddAppModal = false },
            confirmText = "Lock app",
            confirmEnabled = selectedPkg != null,
            onConfirm = {
                selectedPkg?.let { pkg ->
                    onAddAppToActive(pkg, limitMinutes)
                    showAddAppModal = false
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Once added, this app stays locked until $expiresFormatted and cannot be removed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlisseGlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search installed apps"
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredApps.take(8).forEach { app ->
                        val isSelected = selectedPkg == app.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) Color(0x241D9BF0) else Color(0xFF202327))
                                .clickable { selectedPkg = app.packageName }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isSelected) NerdPalette.LimeAccent else NerdPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = NerdPalette.LimeAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (filteredApps.isEmpty()) {
                        Text(
                            text = "No matching apps found",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }

                Text(
                    text = "Daily limit: $limitMinutes min",
                    style = MaterialTheme.typography.labelLarge,
                    color = NerdPalette.TextPrimary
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
                        onClick = {
                            limitMinutes = (limitMinutes - 5).coerceAtLeast(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES)
                        }
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease limit", modifier = Modifier.size(16.dp))
                    }
                    listOf(30, 45, 60, 90, 120).forEach { preset ->
                        GlassStretchChip(
                            text = "${preset}m",
                            selected = limitMinutes == preset,
                            onClick = { limitMinutes = preset }
                        )
                    }
                    LiquidGlassIconButton(
                        size = 34.dp,
                        onClick = {
                            limitMinutes = (limitMinutes + 5).coerceAtMost(CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES)
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase limit", modifier = Modifier.size(16.dp))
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
