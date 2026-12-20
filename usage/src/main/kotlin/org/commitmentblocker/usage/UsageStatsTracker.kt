package org.commitmentblocker.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.UsageSessionEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconciles active foreground usage from Android's UsageStatsManager into
 * persistent Room daily counters, then triggers immediate enforcement checks —
 * including mid-session Accessibility kick-out on standard Android phones without ADB.
 */
@Singleton
class UsageStatsTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: CommitmentRepository,
    private val focusAndTodoDao: FocusAndTodoDao,
    private val preferences: AppPreferencesDataStore,
    private val enforcementCoordinator: EnforcementCoordinator,
    private val dailyResetEvaluator: DailyResetEvaluator
) {
    private val accumulator = UsageSessionAccumulator()

    @Volatile
    private var lastObservedForegroundPackage: String? = null

    suspend fun reconcileUsageAndEnforce() {
        val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
        val loadResult = repository.loadVerifiedActiveCommitment()
        if (loadResult !is CommitmentLoadResult.Valid) {
            CommitmentAccessibilityService.clearAllBlockedPackages()
            enforcementCoordinator.reconcile()
            return
        }

        val commitment = loadResult.commitment
        // First ensure daily reset / expiration is up-to-date
        val outcome = enforcementCoordinator.reconcile()
        if (outcome.expiredNow) {
            CommitmentAccessibilityService.clearAllBlockedPackages()
            return
        }
        if (outcome.failClosedTriggered) {
            return
        }

        val trackedPackages = commitment.apps.map { it.packageName }.toSet()
        val nowWall = System.currentTimeMillis()
        val lastQueryWall = preferences.getLastUsageQueryEpochMs()
        val windowStart = when {
            lastQueryWall <= 0L -> maxOf(commitment.startEpochMs, nowWall - INITIAL_LOOKBACK_MS)
            lastQueryWall > nowWall -> nowWall - 5_000L // Wall clock jumped backward; avoid negative window
            else -> lastQueryWall
        }

        // Seed foreground package from live AccessibilityService if our in-memory state was reset
        // (e.g. after service restart while user is already scrolling inside Instagram).
        if (lastObservedForegroundPackage == null) {
            val liveFg = CommitmentAccessibilityService.currentForegroundPackage
            if (liveFg != null && liveFg in trackedPackages) {
                lastObservedForegroundPackage = liveFg
            }
        }

        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()

        if (nowWall > windowStart) {
            val events = queryUsageEvents(windowStart, nowWall)
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val isScreenInteractive = powerManager.isInteractive

            val result = accumulator.computeUsage(
                events = events,
                trackedPackages = trackedPackages,
                commitmentTimezoneId = commitment.timezoneId,
                windowStartEpochMs = windowStart,
                windowEndEpochMs = nowWall,
                initialForegroundPackage = lastObservedForegroundPackage,
                screenInteractiveAtEnd = isScreenInteractive
            )

            lastObservedForegroundPackage = result.activeForegroundPackageAtEnd
            preferences.setLastUsageQueryEpochMs(nowWall)

            val nowElapsed = SystemClock.elapsedRealtime()
            result.sessions.forEach { session ->
                repository.insertUsageSession(
                    UsageSessionEntity(
                        commitmentId = commitment.id,
                        packageName = session.packageName,
                        localDateIso = todayIso,
                        startEpochMs = session.startEpochMs,
                        endEpochMs = session.endEpochMs,
                        durationMillis = session.durationMillis,
                        startElapsedMs = (nowElapsed - session.durationMillis).coerceAtLeast(0L),
                        endElapsedMs = nowElapsed,
                        hourOfDay = session.hourOfDay
                    )
                )
            }

            var anyReachedLimit = false
            val packagesToUpdate = result.perPackageDurationMillis.keys + result.perPackageOpenCount.keys
            packagesToUpdate.forEach { pkg ->
                val deltaMs = result.perPackageDurationMillis[pkg] ?: 0L
                val opens = result.perPackageOpenCount[pkg] ?: 0
                if (deltaMs > 0L || opens > 0) {
                    val updated = repository.recordUsageDelta(
                        commitment = commitment,
                        packageName = pkg,
                        localDateIso = todayIso,
                        deltaMillis = deltaMs,
                        incrementOpens = opens,
                        trustedNowEpochMs = trustedNow
                    )
                    if (updated.isLimitReached) {
                        anyReachedLimit = true
                    }
                }
            }

            if (anyReachedLimit) {
                enforcementCoordinator.reconcile()
            }
        } else {
            preferences.setLastUsageQueryEpochMs(nowWall)
        }

        // Enforce live mid-session blocking via AccessibilityService on standard Android installs
        val todayUsages = repository.getAllDailyUsage(commitment.id)
            .filter { it.localDateIso == todayIso }
            .associateBy { it.packageName }
        val schedules = focusAndTodoDao.getShieldSchedules(commitment.id).map {
            ShieldTimeWindow(it.label, it.startHour, it.startMinute, it.endHour, it.endMinute)
        }
        val inLockdown = ScheduleEvaluator.isAnyWindowActive(schedules, trustedNow, commitment.timezoneId)
        val focusLocked = preferences.isFocusLockActiveNow()

        commitment.apps.forEach { rule ->
            val usage = todayUsages[rule.packageName]
            val limitReached = usage?.isLimitReached == true
            if (focusLocked || inLockdown || limitReached) {
                val (title, subtitle) = when {
                    focusLocked -> "Focus mode active" to "This app is locked while your Focus session is running."
                    inLockdown -> "Lockdown active" to "This app is locked during your scheduled lockdown window."
                    else -> "Daily limit reached" to "You reached your ${rule.dailyLimitMinutes}m daily limit for this app."
                }
                CommitmentAccessibilityService.kickOutIfInForeground(rule.packageName, title, subtitle)
            } else {
                CommitmentAccessibilityService.clearBlockedPackage(rule.packageName)
            }
        }
    }

    suspend fun recordSuspendedLaunchAttempt(packageName: String) {
        val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
        val loadResult = repository.loadVerifiedActiveCommitment()
        if (loadResult !is CommitmentLoadResult.Valid) return
        val commitment = loadResult.commitment
        if (commitment.apps.none { it.packageName == packageName }) return

        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
        repository.recordUsageDelta(
            commitment = commitment,
            packageName = packageName,
            localDateIso = todayIso,
            deltaMillis = 0L,
            incrementSuspendedAttempts = 1,
            trustedNowEpochMs = trustedNow
        )
    }

    private fun queryUsageEvents(startMs: Long, endMs: Long): List<ForegroundEvent> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val usageEvents = usm.queryEvents(startMs, endMs) ?: return emptyList()
        val event = UsageEvents.Event()
        val list = mutableListOf<ForegroundEvent>()

        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val mappedType = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> ForegroundEventType.ACTIVITY_RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> ForegroundEventType.ACTIVITY_PAUSED
                UsageEvents.Event.SCREEN_INTERACTIVE -> ForegroundEventType.SCREEN_INTERACTIVE
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> ForegroundEventType.SCREEN_NON_INTERACTIVE
                UsageEvents.Event.DEVICE_SHUTDOWN -> ForegroundEventType.DEVICE_SHUTDOWN
                else -> null
            }
            if (mappedType != null) {
                list += ForegroundEvent(
                    packageName = event.packageName,
                    timestampEpochMs = event.timeStamp,
                    type = mappedType
                )
            }
        }
        return list
    }

    companion object {
        private const val INITIAL_LOOKBACK_MS = 60_000L
    }
}
