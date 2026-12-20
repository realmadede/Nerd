package org.commitmentblocker.enforcement

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import org.commitmentblocker.commitment.ClockTamperType
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.commitment.TimeIntegrityEngine
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import javax.inject.Inject
import javax.inject.Singleton

data class ReconciliationOutcome(
    val trustedNowEpochMs: Long,
    val commitmentStatus: CommitmentStatus?,
    val dailyResetPerformed: Boolean,
    val expiredNow: Boolean,
    val failClosedTriggered: Boolean,
    val suspendedPackages: Set<String>,
    val activePackages: Set<String>,
    val clockTamperType: ClockTamperType
)

/**
 * Coordinates trusted time evaluation, expiration, daily resets, and exact
 * per-package Device Owner suspension/unsuspension.
 *
 * Independent of UI state: all decisions are derived from verified persisted state
 * and confirmed against Android's DevicePolicyManager.
 */
@Singleton
class EnforcementCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: CommitmentRepository,
    private val focusAndTodoDao: FocusAndTodoDao,
    private val policyController: PackagePolicyController,
    private val timeIntegrityEngine: TimeIntegrityEngine,
    private val dailyResetEvaluator: DailyResetEvaluator
) {

    fun currentBootCount(): Long =
        try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0).toLong()
        } catch (_: Exception) {
            0L
        }

    suspend fun evaluateTrustedClock(
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        nowWallClockMs: Long = System.currentTimeMillis(),
        bootId: Long = currentBootCount()
    ): Pair<Long, ClockTamperType> {
        val previousAnchor = repository.getTimeAnchor()
        val evaluation = timeIntegrityEngine.evaluate(
            previousAnchor = previousAnchor,
            currentBootId = bootId,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            nowWallClockMs = nowWallClockMs
        )
        repository.saveTimeAnchor(evaluation.updatedAnchor, evaluation.trustedNowEpochMs)

        if (evaluation.tamperType != ClockTamperType.NONE) {
            repository.recordAuditEvent(
                commitmentId = null,
                timestampEpochMs = evaluation.trustedNowEpochMs,
                eventType = "CLOCK_TAMPER_${evaluation.tamperType.name}",
                packageName = null,
                details = "Wall clock anomaly detected (reboot=${evaluation.rebootDetected}). Using monotonic trusted time ${evaluation.trustedNowEpochMs}.",
                policyVerified = true
            )
        }
        return evaluation.trustedNowEpochMs to evaluation.tamperType
    }

    /**
     * Applies initial Device Owner protections immediately after commitment activation
     * and re-anchors trusted time cleanly for the newly activated commitment.
     */
    suspend fun applyActivationProtections(commitment: Commitment, nowEpochMs: Long): Boolean {
        val freshAnchor = timeIntegrityEngine.initializeAnchor(
            bootId = currentBootCount(),
            nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
            nowWallClockMs = nowEpochMs
        )
        repository.saveTimeAnchor(freshAnchor, nowEpochMs)

        val selfBlock = policyController.setSelfUninstallBlocked(true)
        repository.recordAuditEvent(
            commitmentId = commitment.id,
            timestampEpochMs = nowEpochMs,
            eventType = "SELF_UNINSTALL_BLOCK",
            packageName = context.packageName,
            details = selfBlock.message,
            policyVerified = selfBlock.verifiedBySystem
        )
        // Also prevent bypassing limits by uninstalling/reinstalling selected apps
        commitment.apps.forEach { rule ->
            val pkgBlock = policyController.setPackageUninstallBlocked(rule.packageName, true)
            repository.recordAuditEvent(
                commitmentId = commitment.id,
                timestampEpochMs = nowEpochMs,
                eventType = "TARGET_UNINSTALL_BLOCK",
                packageName = rule.packageName,
                details = pkgBlock.message,
                policyVerified = pkgBlock.verifiedBySystem
            )
        }
        val domains = focusAndTodoDao.getBlockedDomains(commitment.id).map { it.domain }
        if (domains.isNotEmpty()) {
            val urlRes = policyController.applyBrowserUrlBlocklist(domains)
            repository.recordAuditEvent(
                commitmentId = commitment.id,
                timestampEpochMs = nowEpochMs,
                eventType = "BROWSER_URL_BLOCKLIST",
                packageName = null,
                details = urlRes.message,
                policyVerified = urlRes.verifiedBySystem
            )
        }
        return selfBlock.verifiedBySystem
    }

    /**
     * Runs a full enforcement reconciliation pass.
     */
    suspend fun reconcile(
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        nowWallClockMs: Long = System.currentTimeMillis(),
        bootId: Long = currentBootCount()
    ): ReconciliationOutcome {
        val (trustedNow, tamperType) = evaluateTrustedClock(
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            nowWallClockMs = nowWallClockMs,
            bootId = bootId
        )

        return when (val loadResult = repository.loadVerifiedActiveCommitment()) {
            is CommitmentLoadResult.None -> {
                ReconciliationOutcome(
                    trustedNowEpochMs = trustedNow,
                    commitmentStatus = null,
                    dailyResetPerformed = false,
                    expiredNow = false,
                    failClosedTriggered = false,
                    suspendedPackages = emptySet(),
                    activePackages = emptySet(),
                    clockTamperType = tamperType
                )
            }

            is CommitmentLoadResult.CorruptedOrMissing -> {
                // FAIL CLOSED: never silently unlock selected apps when integrity fails
                policyController.setSelfUninstallBlocked(true)
                val suspended = mutableSetOf<String>()
                loadResult.fallbackProtectedPackages.forEach { pkg ->
                    val res = policyController.suspendPackage(pkg)
                    if (res.verifiedBySystem) suspended += pkg
                }
                repository.recordAuditEvent(
                    commitmentId = null,
                    timestampEpochMs = trustedNow,
                    eventType = "INTEGRITY_FAIL_CLOSED",
                    packageName = null,
                    details = loadResult.reason,
                    policyVerified = suspended.size == loadResult.fallbackProtectedPackages.size
                )
                ReconciliationOutcome(
                    trustedNowEpochMs = trustedNow,
                    commitmentStatus = CommitmentStatus.ACTIVE,
                    dailyResetPerformed = false,
                    expiredNow = false,
                    failClosedTriggered = true,
                    suspendedPackages = suspended,
                    activePackages = emptySet(),
                    clockTamperType = tamperType
                )
            }

            is CommitmentLoadResult.Valid -> {
                val commitment = loadResult.commitment
                val evaluated = repository.markExpiredIfReached(commitment, trustedNow)

                if (evaluated.status == CommitmentStatus.EXPIRED) {
                    // Commitment expired legitimately: lift all suspensions & uninstall blocks
                    evaluated.apps.forEach { rule ->
                        policyController.unsuspendPackage(rule.packageName)
                        policyController.setPackageUninstallBlocked(rule.packageName, false)
                    }
                    policyController.clearBrowserUrlBlocklist()
                    policyController.setGrayscaleEnabled(false)
                    policyController.setSelfUninstallBlocked(false)
                    return ReconciliationOutcome(
                        trustedNowEpochMs = trustedNow,
                        commitmentStatus = CommitmentStatus.EXPIRED,
                        dailyResetPerformed = false,
                        expiredNow = true,
                        failClosedTriggered = false,
                        suspendedPackages = emptySet(),
                        activePackages = evaluated.apps.map { it.packageName }.toSet(),
                        clockTamperType = tamperType
                    )
                }

                // Still ACTIVE: ensure self-protection and exact per-package suspension state
                policyController.setSelfUninstallBlocked(true)
                val (resetPerformed, todayUsages) = repository.ensureDailyUsageInitializedForDate(
                    commitment = evaluated,
                    trustedNowEpochMs = trustedNow
                )

                val schedules = focusAndTodoDao.getShieldSchedules(evaluated.id).map {
                    ShieldTimeWindow(it.label, it.startHour, it.startMinute, it.endHour, it.endMinute)
                }
                val inScheduledLockdown = ScheduleEvaluator.isAnyWindowActive(
                    windows = schedules,
                    trustedNowEpochMs = trustedNow,
                    commitmentTimezoneId = evaluated.timezoneId
                )

                val (suspended, active) = enforcePerAppState(
                    commitment = evaluated,
                    todayUsages = todayUsages,
                    trustedNowEpochMs = trustedNow,
                    forceLockAll = inScheduledLockdown
                )

                ReconciliationOutcome(
                    trustedNowEpochMs = trustedNow,
                    commitmentStatus = CommitmentStatus.ACTIVE,
                    dailyResetPerformed = resetPerformed,
                    expiredNow = false,
                    failClosedTriggered = false,
                    suspendedPackages = suspended,
                    activePackages = active,
                    clockTamperType = tamperType
                )
            }
        }
    }

    /**
     * Enforces each selected package independently:
     * - If package reached its daily limit -> suspend ONLY that package.
     * - If package has remaining allowance -> ensure it is unsuspended.
     */
    suspend fun enforcePerAppState(
        commitment: Commitment,
        todayUsages: List<DailyAppUsage>,
        trustedNowEpochMs: Long,
        forceLockAll: Boolean = false
    ): Pair<Set<String>, Set<String>> {
        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNowEpochMs, commitment.timezoneId).toString()
        val suspended = mutableSetOf<String>()
        val active = mutableSetOf<String>()

        todayUsages.forEach { usage ->
            if (forceLockAll || usage.isLimitReached) {
                val result = policyController.suspendPackage(usage.packageName)
                if (result.verifiedBySystem) {
                    suspended += usage.packageName
                    if (!usage.isSuspended) {
                        repository.updatePackageSuspendedFlag(
                            commitment = commitment,
                            packageName = usage.packageName,
                            localDateIso = todayIso,
                            isSuspended = true,
                            trustedNowEpochMs = trustedNowEpochMs
                        )
                        repository.recordAuditEvent(
                            commitmentId = commitment.id,
                            timestampEpochMs = trustedNowEpochMs,
                            eventType = "APP_SUSPENDED_LIMIT_REACHED",
                            packageName = usage.packageName,
                            details = "Reached ${usage.limitMinutes}m daily limit. ${result.message}",
                            policyVerified = true
                        )
                    }
                } else {
                    repository.recordAuditEvent(
                        commitmentId = commitment.id,
                        timestampEpochMs = trustedNowEpochMs,
                        eventType = "APP_SUSPEND_FAILED",
                        packageName = usage.packageName,
                        details = result.message,
                        policyVerified = false
                    )
                }
            } else {
                val currentlySuspended = policyController.isPackageSuspended(usage.packageName)
                if (currentlySuspended || usage.isSuspended) {
                    val result = policyController.unsuspendPackage(usage.packageName)
                    if (result.verifiedBySystem) {
                        repository.updatePackageSuspendedFlag(
                            commitment = commitment,
                            packageName = usage.packageName,
                            localDateIso = todayIso,
                            isSuspended = false,
                            trustedNowEpochMs = trustedNowEpochMs
                        )
                        repository.recordAuditEvent(
                            commitmentId = commitment.id,
                            timestampEpochMs = trustedNowEpochMs,
                            eventType = "APP_UNSUSPENDED_ALLOWANCE_AVAILABLE",
                            packageName = usage.packageName,
                            details = result.message,
                            policyVerified = true
                        )
                    }
                }
                active += usage.packageName
            }
        }

        return suspended to active
    }
}
