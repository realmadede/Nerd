package org.commitmentblocker.ui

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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.LiquidGlassSurface
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Strictly READ-ONLY Shield dashboard shown while a commitment is ACTIVE.
 * Zero controls to edit limits, add/remove apps, pause, cancel, add minutes, or reset usage.
 */
@Composable
fun ActiveCommitmentDashboard(
    userDisplayName: String,
    commitment: Commitment,
    todayUsage: List<DailyAppUsage>,
    protectionStatus: DeviceProtectionStatus?,
    trustedNowEpochMs: Long,
    resolveLabel: (String) -> String,
    onRefresh: () -> Unit
) {
    val usageByPkg = remember(todayUsage) { todayUsage.associateBy { it.packageName } }
    val remainingMs = commitment.remainingMillisAt(trustedNowEpochMs)
    val remainingDays = remainingMs / 86_400_000L
    val remainingHours = (remainingMs % 86_400_000L) / 3_600_000L
    val elapsedDays = commitment.elapsedDaysAt(trustedNowEpochMs)
    val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z") }
    val expiresFormatted = remember(commitment) {
        Instant.ofEpochMilli(commitment.expiresAtEpochMs)
            .atZone(commitment.zoneId())
            .format(formatter)
    }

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
                    Text(
                        text = "Shield",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (userDisplayName.isNotBlank()) {
                        Text(
                            text = "$userDisplayName · Day ${elapsedDays + 1} of ${commitment.originalDurationDays}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh status",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Dot-matrix remaining days hero card (Unslop signature detail)
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Immutable commitment",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    DotMatrixText(
                        text = "${remainingDays}D",
                        dotSize = 5.dp,
                        dotGap = 2.5.dp,
                        charGap = 8.dp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "$remainingDays days, $remainingHours hours remaining",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Locked until $expiresFormatted · Resets at midnight (${commitment.timezoneId})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Verified policy status row
        item {
            val verified = protectionStatus?.isFullEnforcementConfirmed == true
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (verified) Icons.Default.Shield else Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (verified) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (verified) "Device Owner verified" else "Policy verification needed",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (verified) {
                                "Package suspension, uninstall lock, and usage tracking confirmed by Android."
                            } else {
                                "Open the System tab to inspect policy status."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Daily allowances",
                style = MaterialTheme.typography.titleMedium
            )
        }

        items(commitment.apps, key = { it.packageName }) { rule ->
            val usage = usageByPkg[rule.packageName]
            val usedMinutes = ((usage?.usedMillis ?: 0L) / 60_000L).toInt()
            val limitMinutes = rule.dailyLimitMinutes
            val progress = (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
            val isBlocked = usage?.isSuspended == true || usage?.isLimitReached == true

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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resolveLabel(rule.packageName),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = rule.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isBlocked) Icons.Default.Block else Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isBlocked) "Suspended" else "Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$usedMinutes / $limitMinutes min",
                            style = MaterialTheme.typography.labelMedium
                        )
                        val remainingMin = (limitMinutes - usedMinutes).coerceAtLeast(0)
                        Text(
                            text = if (isBlocked) "Locked until midnight" else "$remainingMin min left",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
