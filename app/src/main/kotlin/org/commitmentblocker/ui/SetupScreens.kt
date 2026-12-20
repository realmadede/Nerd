package org.commitmentblocker.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.ValidationReport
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
    onContinue: () -> Unit,
    onRefreshApps: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.displayName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "1. Select Applications",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Choose any eligible installed applications to include in your commitment. Essential system, phone, settings, and launcher apps are automatically excluded.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search installed apps or package IDs") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${selectedPackages.size} selected",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedButton(onClick = onRefreshApps) {
                Text("Refresh List")
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val isSelected = app.packageName in selectedPackages
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleApp(app.packageName) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(drawable = app.icon, contentDescription = app.displayName)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleApp(app.packageName) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onContinue,
            enabled = selectedPackages.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Configure Daily Limits (${selectedPackages.size})")
        }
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
            .padding(16.dp)
    ) {
        Text(
            text = "2. Independent Daily Limits",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Set an independent daily allowance (30–120 minutes, 1-minute precision) for each selected app. Unused time expires at midnight and never accumulates.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(rules, key = { it.packageName }) { rule ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resolveLabel(rule.packageName),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = rule.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${rule.dailyLimitMinutes} min / day",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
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
                                CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES - 1
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateLimit(
                                        rule.packageName,
                                        (rule.dailyLimitMinutes - 1).coerceAtLeast(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES)
                                    )
                                },
                                enabled = rule.dailyLimitMinutes > CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES
                            ) {
                                Text("-1 min")
                            }
                            OutlinedButton(
                                onClick = {
                                    onUpdateLimit(
                                        rule.packageName,
                                        (rule.dailyLimitMinutes + 1).coerceAtMost(CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES)
                                    )
                                },
                                enabled = rule.dailyLimitMinutes < CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES
                            ) {
                                Text("+1 min")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("Back")
            }
            Button(onClick = onContinue, modifier = Modifier.weight(1f)) {
                Text("Set Duration")
            }
        }
    }
}

@Composable
fun DurationConfigScreen(
    durationDays: Int,
    onUpdateDuration: (Int) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    var customInput by remember(durationDays) { mutableStateOf(durationDays.toString()) }
    val presets = listOf(14, 30, 60, 90, 180)
    val zone = remember { ZoneId.systemDefault() }
    val nowZoned = remember { ZonedDateTime.ofInstant(Instant.ofEpochMilli(System.currentTimeMillis()), zone) }
    val validDuration = durationDays >= CommitmentConstraints.MIN_COMMITMENT_DAYS
    val expiresZoned = if (validDuration) nowZoned.plusDays(durationDays.toLong()) else null
    val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "3. Commitment Duration",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Choose how many consecutive days this commitment will remain locked. Minimum is 14 days; 30 days is recommended. Once activated, the expiration date cannot be shortened or cancelled.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = durationDays == preset,
                    onClick = {
                        customInput = preset.toString()
                        onUpdateDuration(preset)
                    },
                    label = { Text("${preset}d") }
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = customInput,
            onValueChange = { raw ->
                customInput = raw.filter { it.isDigit() }
                customInput.toIntOrNull()?.let { onUpdateDuration(it) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Custom duration (days, minimum 14)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = !validDuration,
            supportingText = {
                if (!validDuration) {
                    Text("Must be at least ${CommitmentConstraints.MIN_COMMITMENT_DAYS} consecutive days.")
                } else {
                    Text("Daily resets will use your activation timezone: ${zone.id}")
                }
            },
            singleLine = true
        )

        Spacer(Modifier.height(16.dp))

        if (expiresZoned != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Projected Schedule", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Timezone (frozen at activation): ${zone.id}", style = MaterialTheme.typography.bodyMedium)
                    Text("Duration: $durationDays consecutive days", style = MaterialTheme.typography.bodyMedium)
                    Text("Expires: ${expiresZoned.format(formatter)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("Back")
            }
            Button(
                onClick = onContinue,
                enabled = validDuration,
                modifier = Modifier.weight(1f)
            ) {
                Text("Review & Verify")
            }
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
    onBack: () -> Unit
) {
    var acknowledgedImmutability by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRunChecks()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "4. Review & Activate",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "IMMUTABLE COMMITMENT: Once activated, you cannot edit limits, add or remove apps, pause, cancel, add extra minutes, or reset usage until the full ${draft.durationDays}-day period expires.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Commitment Summary (${draft.durationDays} days)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                draft.toAppRules().forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(resolveLabel(rule.packageName), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${rule.dailyLimitMinutes} min / day",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Enforcement Verification",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(onClick = onRunChecks) {
                        Text("Re-check")
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (validationReport == null) {
                    Text("Running system capability checks…", style = MaterialTheme.typography.bodyMedium)
                } else {
                    validationReport.checks.forEach { check ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = if (check.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (check.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = check.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                if (check.failureReason != null) {
                                    Text(
                                        text = check.failureReason!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
            }
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { acknowledgedImmutability = !acknowledgedImmutability },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = acknowledgedImmutability,
                onCheckedChange = { acknowledgedImmutability = it }
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "I understand this commitment is immutable and cannot be cancelled or weakened for ${draft.durationDays} days.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("Back")
            }
            Button(
                onClick = onActivate,
                enabled = acknowledgedImmutability && (validationReport?.allPassed == true),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Activate")
            }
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
            modifier = Modifier.size(40.dp)
        )
    } else {
        Spacer(Modifier.size(40.dp))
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
