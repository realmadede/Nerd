package org.commitmentblocker.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.commitmentblocker.commitment.BedtimeConfig
import org.commitmentblocker.commitment.CapabilityCheckId
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.commitment.ValidationReport
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseCheckbox
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.usage.InstalledAppInfo
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun AppSelectionScreen(
    installedApps: List<InstalledAppInfo>,
    selectedPackages: Set<String>,
    onToggleApp: (String) -> Unit,
    onContinue: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.displayName.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 104.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Shield",
                style = MaterialTheme.typography.headlineLarge,
                color = NerdPalette.TextPrimary
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selectedPackages.isNotEmpty()) Color(0x30FFFFFF) else Color(0x16FFFFFF))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${selectedPackages.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedPackages.isNotEmpty()) NerdPalette.TextPrimary else NerdPalette.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Select apps to lock into your commitment",
            style = MaterialTheme.typography.bodyMedium,
            color = NerdPalette.TextSecondary
        )
        Spacer(Modifier.height(14.dp))

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            tintColor = Color(0xFF202327),
            tintStrength = 0.80f,
            showBorder = false
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NerdPalette.TextPrimary),
                placeholder = {
                    Text(
                        "Search apps",
                        style = MaterialTheme.typography.bodyLarge,
                        color = NerdPalette.TextSecondary
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = NerdPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    cursorColor = NerdPalette.TextPrimary
                )
            )
        }

        Spacer(Modifier.height(14.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                NerdEmptyStateCard(
                    icon = Icons.Default.Search,
                    title = if (searchQuery.isBlank()) "No eligible apps found" else "No matching apps",
                    subtitle = if (searchQuery.isBlank()) null else "Try a different app name"
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in selectedPackages
                    LiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleApp(app.packageName) },
                        cornerRadius = 18.dp,
                        tintColor = if (isSelected) NerdPalette.AmberGlassTint else Color(0xFF222428),
                        tintStrength = if (isSelected) 0.50f else 0.24f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(drawable = app.icon, contentDescription = app.displayName)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = NerdPalette.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (isSelected) NerdPalette.LimeAccent else NerdPalette.TextMuted
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        GlassPillButton(
            text = "Set daily limits (${selectedPackages.size})",
            onClick = onContinue,
            enabled = selectedPackages.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun LimitConfigScreen(
    draft: DraftCommitment,
    resolveLabel: (String) -> String,
    onUpdateLimit: (String, Int) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    val rules = remember(draft) { draft.toAppRules() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 104.dp)
    ) {
        Text(
            text = "Daily limits",
            style = MaterialTheme.typography.headlineLarge,
            color = NerdPalette.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Set an independent 30–120 minute daily allowance per app.",
            style = MaterialTheme.typography.bodyMedium,
            color = NerdPalette.TextSecondary
        )
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(rules, key = { it.packageName }) { rule ->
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
                            Text(
                                text = resolveLabel(rule.packageName),
                                style = MaterialTheme.typography.titleMedium,
                                color = NerdPalette.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${rule.dailyLimitMinutes} min",
                                style = MaterialTheme.typography.labelLarge,
                                color = NerdPalette.LimeAccent
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Slider(
                            value = rule.dailyLimitMinutes.toFloat(),
                            onValueChange = { value ->
                                onUpdateLimit(rule.packageName, value.roundToInt())
                            },
                            valueRange = CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES.toFloat()..
                                CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES.toFloat(),
                            steps = CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES -
                                CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES - 1,
                            colors = SliderDefaults.colors(
                                thumbColor = NerdPalette.LimeAccent,
                                activeTrackColor = NerdPalette.LimeAccent
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            GlassOutlinedPillButton(
                                text = "-1m",
                                onClick = {
                                    onUpdateLimit(
                                        rule.packageName,
                                        (rule.dailyLimitMinutes - 1).coerceAtLeast(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES)
                                    )
                                },
                                enabled = rule.dailyLimitMinutes > CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES
                            )
                            GlassOutlinedPillButton(
                                text = "+1m",
                                onClick = {
                                    onUpdateLimit(
                                        rule.packageName,
                                        (rule.dailyLimitMinutes + 1).coerceAtMost(CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES)
                                    )
                                },
                                enabled = rule.dailyLimitMinutes < CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassOutlinedPillButton(text = "Back", onClick = onBack, modifier = Modifier.weight(1f))
            GlassPillButton(text = "Duration", onClick = onContinue, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun DurationConfigScreen(
    durationDays: Int,
    blockedDomains: List<String>,
    schedules: List<ShieldTimeWindow>,
    bedtime: BedtimeConfig?,
    blockAppInstalls: Boolean = false,
    onUpdateDuration: (Int) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onAddSchedule: (ShieldTimeWindow) -> Unit,
    onRemoveSchedule: (ShieldTimeWindow) -> Unit,
    onSetBedtime: (BedtimeConfig?) -> Unit,
    onSetBlockAppInstalls: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    var customInput by remember(durationDays) { mutableStateOf(durationDays.toString()) }
    var domainInput by remember { mutableStateOf("") }
    var bedtimeInvalid by rememberSaveable { mutableStateOf(false) }
    val presets = listOf(14, 30, 60, 90, 180)
    val zone = remember { ZoneId.systemDefault() }
    val nowZoned = remember { ZonedDateTime.ofInstant(Instant.ofEpochMilli(System.currentTimeMillis()), zone) }
    val validDuration = durationDays in CommitmentConstraints.MIN_COMMITMENT_DAYS..CommitmentConstraints.MAX_TECHNICAL_COMMITMENT_DAYS
    val expiresZoned = if (validDuration) nowZoned.plusDays(durationDays.toLong()) else null
    val formatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 104.dp)
    ) {
        Text(
            text = "Duration",
            style = MaterialTheme.typography.headlineLarge,
            color = NerdPalette.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Minimum 14 days — cannot be shortened once active",
            style = MaterialTheme.typography.bodyMedium,
            color = NerdPalette.TextSecondary
        )
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                GlassStretchChip(
                    text = "${preset}d",
                    selected = durationDays == preset,
                    onClick = {
                        customInput = preset.toString()
                        onUpdateDuration(preset)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Clean Glisse pill input for custom days
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Custom days (min 14)",
                style = MaterialTheme.typography.labelLarge,
                color = NerdPalette.TextSecondary
            )
            GlisseGlassTextField(
                value = customInput,
                onValueChange = { raw ->
                    customInput = raw.filter { it.isDigit() }
                    customInput.toIntOrNull()?.let { onUpdateDuration(it) }
                },
                placeholder = "Enter days (e.g. 30)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            if (!validDuration) {
                Text(
                    text = if (durationDays > CommitmentConstraints.MAX_TECHNICAL_COMMITMENT_DAYS) {
                        "Maximum is ${CommitmentConstraints.MAX_TECHNICAL_COMMITMENT_DAYS} days"
                    } else {
                        "Minimum is 14 days"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.Danger
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        if (expiresZoned != null) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                tintColor = NerdPalette.IndigoGlassTint,
                tintStrength = 0.35f
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ends on", style = MaterialTheme.typography.titleSmall, color = NerdPalette.TextSecondary)
                    Text(expiresZoned.format(formatter), style = MaterialTheme.typography.labelLarge, color = NerdPalette.LimeAccent)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Blocked websites with sleek Glisse pill input
        LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Blocked websites", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlisseGlassTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        placeholder = "e.g. youtube.com",
                        modifier = Modifier.weight(1f)
                    )
                    GlassOutlinedPillButton(
                        text = "Add",
                        onClick = {
                            onAddBlockedDomain(domainInput)
                            domainInput = ""
                        }
                    )
                }
                blockedDomains.forEach { domain ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x16FFFFFF))
                            .border(0.8.dp, Color(0x24FFFFFF), RoundedCornerShape(14.dp))
                            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(domain, style = MaterialTheme.typography.bodyMedium, color = NerdPalette.TextPrimary)
                        LiquidGlassIconButton(
                            size = 30.dp,
                            onClick = { onRemoveBlockedDomain(domain) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove $domain",
                                modifier = Modifier.size(14.dp),
                                tint = NerdPalette.Danger
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Optional immutable daily lockdown time windows
        LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lockdown windows (optional)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassOutlinedPillButton(
                        text = "+ Sleep 22–07",
                        onClick = { onAddSchedule(ShieldTimeWindow("Sleep Shield", 22, 0, 7, 0)) }
                    )
                    GlassOutlinedPillButton(
                        text = "+ Morning 08–12",
                        onClick = { onAddSchedule(ShieldTimeWindow("Morning Deep Work", 8, 0, 12, 0)) }
                    )
                }
                schedules.forEach { win ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x16FFFFFF))
                            .border(0.8.dp, Color(0x24FFFFFF), RoundedCornerShape(14.dp))
                            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${win.label} · ${win.formattedRange()}", style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextPrimary)
                        LiquidGlassIconButton(
                            size = 30.dp,
                            onClick = { onRemoveSchedule(win) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove ${win.label}",
                                modifier = Modifier.size(14.dp),
                                tint = NerdPalette.Danger
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        BedtimeSetupCard(config = bedtime, onChange = onSetBedtime, onInvalidChange = { bedtimeInvalid = it })

        Spacer(Modifier.height(12.dp))

        // Optional immutable "Block new app installs" lock
        LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Block new app installs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Locks Play Store & APK installs until this commitment ends",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = blockAppInstalls,
                    onCheckedChange = onSetBlockAppInstalls,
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

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassOutlinedPillButton(text = "Back", onClick = onBack, modifier = Modifier.weight(1f))
            GlassPillButton(text = "Review", onClick = onContinue, enabled = validDuration && !bedtimeInvalid, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun ReviewAndConfirmScreen(
    draft: DraftCommitment,
    validationReport: ValidationReport?,
    errorMessage: String?,
    resolveLabel: (String) -> String,
    onRunChecks: () -> Unit,
    onActivate: () -> Unit,
    onBack: () -> Unit,
    blockedDomains: List<String> = emptyList(),
    schedules: List<ShieldTimeWindow> = emptyList(),
    bedtime: BedtimeConfig? = null,
    blockAppInstalls: Boolean = false,
    onEnableUsageAccess: () -> Unit = {},
    onEnableDeviceAdmin: () -> Unit = {},
    onEnableSettingsGuard: () -> Unit = {},
    onEnableDnd: () -> Unit = {},
    onEnableNotifications: () -> Unit = {}
) {
    var acknowledgedImmutability by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRunChecks()
    }
    // Automatically refresh capability checks on resume without needing a manual button
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRunChecks()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 104.dp)
    ) {
        Text(
            text = "Review",
            style = MaterialTheme.typography.headlineLarge,
            color = NerdPalette.TextPrimary
        )
        Spacer(Modifier.height(12.dp))

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            tintColor = Color(0xFF5A1E1E),
            tintStrength = 0.48f
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp), tint = NerdPalette.Danger)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Locked for ${draft.durationDays} days — limits can’t be edited until it ends",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextPrimary
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Selected apps (${draft.durationDays}d)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                draft.toAppRules().forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(resolveLabel(rule.packageName), style = MaterialTheme.typography.bodyMedium)
                        Text("${rule.dailyLimitMinutes} min / day", style = MaterialTheme.typography.labelLarge, color = NerdPalette.LimeAccent)
                    }
                }
            }
        }

        if (blockedDomains.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Blocked websites (${blockedDomains.size})", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = blockedDomains.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }

        if (schedules.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Lockdown windows (${schedules.size})", style = MaterialTheme.typography.titleMedium)
                    schedules.forEach { win ->
                        Text(
                            text = "${win.label} · ${win.formattedRange()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }

        if (bedtime != null) {
            Spacer(Modifier.height(12.dp))
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bedtime lock", style = MaterialTheme.typography.titleMedium)
                    Text(bedtime.formattedRange(), style = MaterialTheme.typography.labelLarge, color = NerdPalette.LimeAccent)
                }
            }
        }

        if (blockAppInstalls) {
            Spacer(Modifier.height(12.dp))
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Block new app installs", style = MaterialTheme.typography.titleMedium)
                    Text("On", style = MaterialTheme.typography.labelLarge, color = NerdPalette.LimeAccent)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Ready to activate", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (validationReport == null) {
                    Text("Checking readiness…", style = MaterialTheme.typography.bodyMedium, color = NerdPalette.TextSecondary)
                } else {
                    val userVisibleChecks = validationReport.checks.filter {
                        it.id != org.commitmentblocker.commitment.CapabilityCheckId.DEVICE_OWNER_ACTIVE &&
                            it.id != org.commitmentblocker.commitment.CapabilityCheckId.DEVICE_POLICIES_AVAILABLE
                    }
                    userVisibleChecks.forEach { check ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = if (check.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (check.passed) NerdPalette.LimeAccent else NerdPalette.Danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(text = check.summary, style = MaterialTheme.typography.bodyMedium)
                                if (check.failureReason != null) {
                                    Text(
                                        text = check.failureReason!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NerdPalette.Danger
                                    )
                                }
                                // The two protection permissions can't be on by default, so each failing
                                // check gets its own button that opens the right system screen.
                                val fixAction: (() -> Unit)? = when {
                                    check.passed -> null
                                    check.id == CapabilityCheckId.USAGE_MONITORING_OPERATIONAL -> onEnableUsageAccess
                                    check.id == CapabilityCheckId.DEVICE_ADMIN_PROTECTION -> onEnableDeviceAdmin
                                    check.id == CapabilityCheckId.SETTINGS_GUARD_ENABLED -> onEnableSettingsGuard
                                    check.id == CapabilityCheckId.DND_PERMISSION -> onEnableDnd
                                    check.id == CapabilityCheckId.NOTIFICATIONS_PERMISSION -> onEnableNotifications
                                    else -> null
                                }
                                if (fixAction != null) {
                                    Spacer(Modifier.height(6.dp))
                                    GlassOutlinedPillButton(text = "Turn on", onClick = fixAction)
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0x14FFFFFF))
                    }
                }
            }
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(10.dp))
            Text(text = errorMessage, color = NerdPalette.Danger, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { acknowledgedImmutability = !acknowledgedImmutability }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlisseCheckbox(
                checked = acknowledgedImmutability,
                onCheckedChange = { acknowledgedImmutability = it }
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "I accept that this ${draft.durationDays}-day lock cannot be edited",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassOutlinedPillButton(text = "Back", onClick = onBack, modifier = Modifier.weight(1f))
            GlassPillButton(
                text = "Activate",
                onClick = onActivate,
                enabled = acknowledgedImmutability && (validationReport?.allPassed == true),
                accent = true,
                modifier = Modifier.weight(1f),
                leading = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp)) }
            )
        }
    }
}

@Composable
private fun AppIconImage(drawable: Drawable?, contentDescription: String) {
    val bitmap = remember(drawable) { drawable?.toBitmapSafe() }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Spacer(Modifier.size(38.dp))
    }
}

private fun Drawable.toBitmapSafe(): Bitmap? = try {
    if (this is BitmapDrawable && this.bitmap != null) {
        this.bitmap
    } else {
        val width = intrinsicWidth.coerceAtLeast(1).coerceAtMost(128)
        val height = intrinsicHeight.coerceAtLeast(1).coerceAtMost(128)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        bmp
    }
} catch (_: Exception) {
    null
}
