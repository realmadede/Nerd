package org.commitmentblocker.enforcement

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.commitmentblocker.commitment.AppFamilyPolicy
import org.commitmentblocker.commitment.ClockTamperType
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.commitment.TimeIntegrityEngine
import org.commitmentblocker.persistence.AppPreferencesDataStore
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
    private val preferences: AppPreferencesDataStore,
    private val policyController: PackagePolicyController,
    private val timeIntegrityEngine: TimeIntegrityEngine,
    private val dailyResetEvaluator: DailyResetEvaluator
) {

    private val clockMutex = Mutex()
    private val failedSuspendAuditLogged = mutableSetOf<String>()
    @Volatile private var lastAppliedDoUrlBlocklist: List<String>? = null
    @Volatile private var lastAppliedInstallLock: Boolean? = null

    fun currentBootCount(): Long =
        try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0).toLong()
        } catch (_: Exception) {
            0L
        }

    suspend fun evaluateTrustedClock(
        nowElapsedRealtimeMs: Long? = null,
        nowWallClockMs: Long? = null,
        bootId: Long = currentBootCount()
    ): Pair<Long, ClockTamperType> = clockMutex.withLock {
        val elapsed = nowElapsedRealtimeMs ?: SystemClock.elapsedRealtime()
        val wall = nowWallClockMs ?: System.currentTimeMillis()
        val previousAnchor = repository.getTimeAnchor()
        val evaluation = timeIntegrityEngine.evaluate(
            previousAnchor = previousAnchor,
            currentBootId = bootId,
            nowElapsedRealtimeMs = elapsed,
            nowWallClockMs = wall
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
        evaluation.trustedNowEpochMs to evaluation.tamperType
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
        val domains = focusAndTodoDao.getBlockedDomains(commitment.id).map { it.domain }.distinct().sorted()
        if (domains.isNotEmpty()) {
            val urlRes = policyController.applyBrowserUrlBlocklist(domains)
            lastAppliedDoUrlBlocklist = domains
            repository.recordAuditEvent(
                commitmentId = commitment.id,
                timestampEpochMs = nowEpochMs,
                eventType = "BROWSER_URL_BLOCKLIST",
                packageName = null,
                details = urlRes.message,
                policyVerified = urlRes.verifiedBySystem
            )
        }
        val installLock = preferences.isInstallLockEnabled(commitment.id)
        if (installLock) {
            policyController.setInstallAppsDisallowed(true)
            lastAppliedInstallLock = true
        }
        failedSuspendAuditLogged.clear()
        return selfBlock.verifiedBySystem
    }

    /**
     * Runs a full enforcement reconciliation pass.
     */
    suspend fun reconcile(
        nowElapsedRealtimeMs: Long? = null,
        nowWallClockMs: Long? = null,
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
                    val installedLauncherApps = queryInstalledLauncherApps()
                    val allTracked = evaluated.apps.map { it.packageName }.toSet()
                    evaluated.apps.forEach { rule ->
                        policyController.unsuspendPackage(rule.packageName)
                        policyController.setPackageUninstallBlocked(rule.packageName, false)
                        AppFamilyPolicy.findInstalledSiblings(
                            rule,
                            resolveAppLabel(rule.packageName),
                            installedLauncherApps,
                            allTrackedPackages = allTracked
                        ).forEach { sibling -> policyController.unsuspendPackage(sibling) }
                    }
                    policyController.clearBrowserUrlBlocklist()
                    policyController.setGrayscaleEnabled(false)
                    policyController.setInstallAppsDisallowed(false)
                    policyController.setSelfUninstallBlocked(false)
                    lastAppliedDoUrlBlocklist = null
                    lastAppliedInstallLock = null
                    failedSuspendAuditLogged.clear()
                    // Standard-mode uninstall lock: drop the Device Admin as soon as the commitment ends,
                    // so Nerd can be removed normally (a Device Owner is never touched here).
                    DeviceAdminGate.releaseIfStandardAdmin(context)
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

                // Still ACTIVE: ensure self-protection only when Device Owner is active
                if (policyController.isDeviceOwner()) {
                    policyController.setSelfUninstallBlocked(true)
                }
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
                val focusLocked = preferences.isFocusLockActiveNow()

                val (suspended, active) = enforcePerAppState(
                    commitment = evaluated,
                    todayUsages = todayUsages,
                    trustedNowEpochMs = trustedNow,
                    forceLockAll = inScheduledLockdown || focusLocked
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
        val rulesByPkg = commitment.apps.associateBy { it.packageName }
        val allTrackedPackages = rulesByPkg.keys
        val isDeviceOwner = policyController.isDeviceOwner()
        val installedLauncherApps = if (isDeviceOwner) queryInstalledLauncherApps() else emptyList()
        if (isDeviceOwner) {
            val wantInstallLock = preferences.isInstallLockEnabled(commitment.id)
            if (lastAppliedInstallLock != wantInstallLock) {
                policyController.setInstallAppsDisallowed(wantInstallLock)
                lastAppliedInstallLock = wantInstallLock
            }
        }
        val suspended = mutableSetOf<String>()
        val active = mutableSetOf<String>()
        val lockedRulesForDomains = mutableListOf<org.commitmentblocker.commitment.CommitmentAppRule>()

        todayUsages.forEach { usage ->
            val rule = rulesByPkg[usage.packageName]
            val appExpired = rule == null || rule.isExpiredAt(trustedNowEpochMs, commitment.expiresAtEpochMs)
            val siblings = if (isDeviceOwner && rule != null) {
                AppFamilyPolicy.findInstalledSiblings(
                    rule = rule,
                    ruleLabel = resolveAppLabel(rule.packageName),
                    installedApps = installedLauncherApps,
                    allTrackedPackages = allTrackedPackages
                )
            } else {
                emptySet()
            }

            if (appExpired) {
                if (isDeviceOwner) {
                    if (policyController.isPackageSuspended(usage.packageName) || usage.isSuspended) {
                        val res = policyController.unsuspendPackage(usage.packageName)
                        if (res.verifiedBySystem) {
                            repository.updatePackageSuspendedFlag(
                                commitment = commitment,
                                packageName = usage.packageName,
                                localDateIso = todayIso,
                                isSuspended = false,
                                trustedNowEpochMs = trustedNowEpochMs
                            )
                        }
                    }
                    siblings.forEach { policyController.unsuspendPackage(it) }
                    policyController.setPackageUninstallBlocked(usage.packageName, false)
                }
                active += usage.packageName
                return@forEach
            }

            if (forceLockAll || usage.isLimitReached) {
                if (rule != null) lockedRulesForDomains += rule
                if (!isDeviceOwner) {
                    // Standard Android installs enforce blocking via CommitmentAccessibilityService;
                    // do not call Device Owner DPM APIs or spam APP_SUSPEND_FAILED audit rows every 5s.
                    suspended += usage.packageName
                    return@forEach
                }
                val result = policyController.suspendPackage(usage.packageName)
                siblings.forEach { policyController.suspendPackage(it) }
                if (result.verifiedBySystem) {
                    failedSuspendAuditLogged.remove(usage.packageName)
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
                } else if (failedSuspendAuditLogged.add(usage.packageName)) {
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
                if (isDeviceOwner) {
                    siblings.forEach { sibling ->
                        if (policyController.isPackageSuspended(sibling)) {
                            policyController.unsuspendPackage(sibling)
                        }
                    }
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
                }
                active += usage.packageName
            }
        }

        // Sync Device Owner browser URLBlocklist dynamically: manual blocked domains + companion domains
        // ONLY for apps that are currently locked (never blocking companion sites while allowance remains!)
        if (isDeviceOwner) {
            val manualDomains = focusAndTodoDao.getBlockedDomains(commitment.id).map { it.domain }
            val trackedLabels = lockedRulesForDomains.mapNotNull { r ->
                resolveAppLabel(r.packageName)?.let { r.packageName to it }
            }.toMap()
            val companionDomains = AppFamilyPolicy.companionDomainsFor(lockedRulesForDomains, trackedLabels)
            val desiredDomains = (manualDomains + companionDomains).distinct().sorted()
            if (desiredDomains != lastAppliedDoUrlBlocklist) {
                policyController.applyBrowserUrlBlocklist(desiredDomains)
                lastAppliedDoUrlBlocklist = desiredDomains
            }
        }

        return suspended to active
    }

    private fun queryInstalledLauncherApps(): List<Pair<String, String>> = try {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(pm)?.toString().orEmpty()
                pkg to label
            }
            .distinctBy { it.first }
    } catch (_: Exception) {
        emptyList()
    }

    private fun resolveAppLabel(pkg: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        null
    }
}
