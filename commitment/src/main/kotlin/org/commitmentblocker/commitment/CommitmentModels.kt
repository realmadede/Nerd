package org.commitmentblocker.commitment

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object CommitmentConstraints {
    const val MIN_DAILY_LIMIT_MINUTES: Int = 30
    const val MAX_DAILY_LIMIT_MINUTES: Int = 120
    const val DAILY_LIMIT_STEP_MINUTES: Int = 1

    const val MIN_COMMITMENT_DAYS: Int = 14
    const val DEFAULT_COMMITMENT_DAYS: Int = 30

    /**
     * Technical upper bound only to prevent 64-bit millisecond overflow and
     * java.time.Instant arithmetic limits (~100 years). Not an arbitrary product cap.
     */
    const val MAX_TECHNICAL_COMMITMENT_DAYS: Int = 36_500

    const val ADAPTIVE_ANALYSIS_UNLOCK_DAYS: Int = 14
    const val MILLIS_PER_MINUTE: Long = 60_000L
    const val MILLIS_PER_DAY: Long = 86_400_000L
}

enum class CommitmentStatus {
    DRAFT,
    VALIDATION,
    ACTIVE,
    EXPIRED
}

data class CommitmentAppRule(
    val packageName: String,
    val dailyLimitMinutes: Int,
    val expiresAtEpochMs: Long? = null
) {
    val dailyLimitMillis: Long
        get() = dailyLimitMinutes.toLong() * CommitmentConstraints.MILLIS_PER_MINUTE

    fun effectiveExpiresAt(commitmentExpiresAt: Long): Long =
        expiresAtEpochMs ?: commitmentExpiresAt

    fun isExpiredAt(trustedNowEpochMs: Long, commitmentExpiresAt: Long): Boolean =
        trustedNowEpochMs >= effectiveExpiresAt(commitmentExpiresAt)

    fun remainingMillisAt(trustedNowEpochMs: Long, commitmentExpiresAt: Long): Long =
        (effectiveExpiresAt(commitmentExpiresAt) - trustedNowEpochMs).coerceAtLeast(0L)
}

data class Commitment(
    val id: String,
    val startEpochMs: Long,
    val expiresAtEpochMs: Long,
    val originalDurationDays: Int,
    val timezoneId: String,
    val status: CommitmentStatus,
    val apps: List<CommitmentAppRule>,
    val createdAtEpochMs: Long,
    val activatedAtEpochMs: Long?,
    val lastReconciledEpochMs: Long?,
    val integrityHmac: String = ""
) {
    fun zoneId(): ZoneId = ZoneId.of(timezoneId)

    fun startLocalDate(): LocalDate =
        Instant.ofEpochMilli(startEpochMs).atZone(zoneId()).toLocalDate()

    fun expirationLocalDate(): LocalDate =
        Instant.ofEpochMilli(expiresAtEpochMs).atZone(zoneId()).toLocalDate()

    fun elapsedDaysAt(trustedNowEpochMs: Long): Long {
        if (trustedNowEpochMs <= startEpochMs) return 0L
        return (trustedNowEpochMs - startEpochMs) / CommitmentConstraints.MILLIS_PER_DAY
    }

    fun remainingMillisAt(trustedNowEpochMs: Long): Long =
        (expiresAtEpochMs - trustedNowEpochMs).coerceAtLeast(0L)

    fun isAdaptiveAnalysisEnabledAt(trustedNowEpochMs: Long): Boolean =
        status == CommitmentStatus.ACTIVE &&
            elapsedDaysAt(trustedNowEpochMs) >= CommitmentConstraints.ADAPTIVE_ANALYSIS_UNLOCK_DAYS

    fun canonicalPayloadForIntegrity(): String {
        val sortedApps = apps
            .sortedBy { it.packageName }
            .joinToString(separator = ",") {
                if (it.expiresAtEpochMs != null) {
                    "${it.packageName}:${it.dailyLimitMinutes}:${it.expiresAtEpochMs}"
                } else {
                    "${it.packageName}:${it.dailyLimitMinutes}"
                }
            }
        return listOf(
            id,
            startEpochMs.toString(),
            expiresAtEpochMs.toString(),
            originalDurationDays.toString(),
            timezoneId,
            status.name,
            sortedApps
        ).joinToString(separator = "|")
    }
}

data class DraftCommitment(
    val apps: Map<String, Int> = emptyMap(),
    val durationDays: Int = CommitmentConstraints.DEFAULT_COMMITMENT_DAYS
) {
    fun toAppRules(): List<CommitmentAppRule> =
        apps.entries
            .sortedBy { it.key }
            .map { (pkg, limit) -> CommitmentAppRule(pkg, limit) }
}

data class DailyAppUsage(
    val commitmentId: String,
    val packageName: String,
    val localDateIso: String,
    val usedMillis: Long,
    val limitMinutes: Int,
    val openCount: Int = 0,
    val suspendedAttempts: Int = 0,
    val isSuspended: Boolean = false,
    val lastUpdatedEpochMs: Long = 0L,
    val lastResetLocalDateIso: String = localDateIso
) {
    val limitMillis: Long
        get() = limitMinutes.toLong() * CommitmentConstraints.MILLIS_PER_MINUTE

    val remainingMillis: Long
        get() = (limitMillis - usedMillis).coerceAtLeast(0L)

    val isLimitReached: Boolean
        get() = usedMillis >= limitMillis
}

enum class CapabilityCheckId {
    DEVICE_OWNER_ACTIVE,
    DEVICE_POLICIES_AVAILABLE,
    PACKAGES_ELIGIBLE_FOR_SUSPENSION,
    USAGE_MONITORING_OPERATIONAL,
    PERSISTENT_STORAGE_OPERATIONAL,
    RECOVERY_AND_REBOOT_CONFIGURED,

    /** Uninstall lock: Nerd is an active Device Admin (or Device Owner), so Android greys out Uninstall. */
    DEVICE_ADMIN_PROTECTION,

    /** Force-stop / admin-deactivation guard & live app/sibling/web blocking via Accessibility service. */
    SETTINGS_GUARD_ENABLED,

    /** Do Not Disturb access so Focus Mode silences distractions reliably. */
    DND_PERMISSION,

    /** Notification permission so monitoring & renewal alerts stay active. */
    NOTIFICATIONS_PERMISSION
}

data class CapabilityCheckResult(
    val id: CapabilityCheckId,
    val passed: Boolean,
    val summary: String,
    val failureReason: String? = null
)

data class ValidationReport(
    val checks: List<CapabilityCheckResult>
) {
    val allPassed: Boolean
        get() = checks.isNotEmpty() && checks.all { it.passed }

    val failedChecks: List<CapabilityCheckResult>
        get() = checks.filterNot { it.passed }
}
