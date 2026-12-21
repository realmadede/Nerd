package org.commitmentblocker.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.UsageSessionEntity
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconciles active foreground usage into persistent Room daily counters, then triggers
 * immediate enforcement checks — including mid-session Accessibility kick-out on standard
 * Android phones without ADB.
 *
 * Uses live monotonic Accessibility foreground ticking whenever CommitmentAccessibilityService
 * is active (immune to Samsung/OEM UsageEvents buffering delays), with UsageStatsManager.queryEvents
 * as fallback when Accessibility is off.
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
    private val reconcileMutex = Mutex()

    @Volatile
    private var lastObservedForegroundPackage: String? = null

    @Volatile
    private var lastLiveTickElapsedMs: Long = 0L

    @Volatile
    private var lastLiveTickPackage: String? = null

    suspend fun reconcileUsageAndEnforce() = reconcileMutex.withLock {
        val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
        val loadResult = repository.loadVerifiedActiveCommitment()
        if (loadResult !is CommitmentLoadResult.Valid) {
            CommitmentAccessibilityService.clearAllBlockedPackages()
            lastLiveTickElapsedMs = 0L
            lastLiveTickPackage = null
            enforcementCoordinator.reconcile()
            return@withLock
        }

        val commitment = loadResult.commitment
        // First ensure daily reset / expiration is up-to-date
        val outcome = enforcementCoordinator.reconcile()
        if (outcome.expiredNow) {
            CommitmentAccessibilityService.clearAllBlockedPackages()
            lastLiveTickElapsedMs = 0L
            lastLiveTickPackage = null
            return@withLock
        }
        if (outcome.failClosedTriggered) {
            return@withLock
        }

        val trackedPackages = commitment.apps.map { it.packageName }.toSet()
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val isScreenInteractive = powerManager.isInteractive

        val activeAccessibility = CommitmentAccessibilityService.activeInstance
        var anyReachedLimit = false

        if (activeAccessibility != null) {
            // Primary path: direct monotonic foreground tick via live AccessibilityService.
            // Completely immune to Samsung/OEM UsageStatsManager.queryEvents() flush delays.
            val liveFg = try {
                activeAccessibility.rootInActiveWindow?.packageName?.toString()
            } catch (_: Exception) {
                null
            } ?: CommitmentAccessibilityService.currentForegroundPackage

            val prevPkg = lastLiveTickPackage
            val prevElapsed = lastLiveTickElapsedMs

            if (isScreenInteractive && prevPkg != null && prevPkg in trackedPackages && prevElapsed > 0L) {
                val deltaMs = (nowElapsed - prevElapsed).coerceIn(0L, MAX_SINGLE_TICK_MS)
                if (deltaMs > 0L) {
                    val zone = ZoneId.of(commitment.timezoneId)
                    val hour = Instant.ofEpochMilli(trustedNow).atZone(zone).hour
                    repository.insertUsageSession(
                        UsageSessionEntity(
                            commitmentId = commitment.id,
                            packageName = prevPkg,
                            localDateIso = todayIso,
                            startEpochMs = (trustedNow - deltaMs).coerceAtLeast(commitment.startEpochMs),
                            endEpochMs = trustedNow,
                            durationMillis = deltaMs,
                            startElapsedMs = prevElapsed,
                            endElapsedMs = nowElapsed,
                            hourOfDay = hour
                        )
                    )
                    val isNewOpen = liveFg != prevPkg && liveFg in trackedPackages
                    val updated = repository.recordUsageDelta(
                        commitment = commitment,
                        packageName = prevPkg,
                        localDateIso = todayIso,
                        deltaMillis = deltaMs,
                        incrementOpens = if (isNewOpen) 1 else 0,
                        trustedNowEpochMs = trustedNow
                    )
                    if (updated.isLimitReached) {
                        anyReachedLimit = true
                    }
                }
            } else if (isScreenInteractive && liveFg != null && liveFg in trackedPackages && liveFg != prevPkg) {
                // Record app open immediately when entering a tracked app
                repository.recordUsageDelta(
                    commitment = commitment,
                    packageName = liveFg,
                    localDateIso = todayIso,
                    deltaMillis = 0L,
                    incrementOpens = 1,
                    trustedNowEpochMs = trustedNow
                )
            }

            lastLiveTickPackage = if (isScreenInteractive) liveFg else null
            lastLiveTickElapsedMs = nowElapsed
            lastObservedForegroundPackage = if (isScreenInteractive) liveFg else null
            preferences.setLastUsageQueryEpochMs(nowWall)
        } else {
            // Fallback path when AccessibilityService is off: UsageStatsManager.queryEvents
            // Advance cursor only to the latest observed event timestamp (or keep a small overlap)
            // so delayed OEM event flushes are never skipped.
            lastLiveTickPackage = null
            lastLiveTickElapsedMs = 0L

            val lastQueryWall = preferences.getLastUsageQueryEpochMs()
            val windowStart = when {
                lastQueryWall <= 0L -> maxOf(commitment.startEpochMs, nowWall - INITIAL_LOOKBACK_MS)
                lastQueryWall > nowWall -> nowWall - 5_000L
                else -> lastQueryWall
            }

            if (nowWall > windowStart) {
                val events = queryUsageEvents(windowStart, nowWall)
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
                val latestEventTs = events.maxOfOrNull { it.timestampEpochMs }
                val nextCursor = if (latestEventTs != null) {
                    maxOf(latestEventTs + 1L, nowWall - EVENT_FLUSH_GRACE_MS)
                } else if (result.activeForegroundPackageAtEnd != null) {
                    nowWall
                } else {
                    maxOf(windowStart, nowWall - EVENT_FLUSH_GRACE_MS)
                }
                preferences.setLastUsageQueryEpochMs(nextCursor.coerceAtMost(nowWall))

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
            } else {
                preferences.setLastUsageQueryEpochMs(nowWall)
            }
        }

        if (anyReachedLimit) {
            enforcementCoordinator.reconcile()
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
            if (rule.isExpiredAt(trustedNow, commitment.expiresAtEpochMs)) {
                CommitmentAccessibilityService.clearBlockedPackage(rule.packageName)
                return@forEach
            }
            val usage = todayUsages[rule.packageName]
            val limitReached = usage?.isLimitReached == true
            if (focusLocked || inLockdown || limitReached) {
                val appLabel = try {
                    val info = context.packageManager.getApplicationInfo(rule.packageName, 0)
                    context.packageManager.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    "this app"
                }
                val (title, subtitle) = when {
                    focusLocked -> "Focus mode active" to "$appLabel is locked while your Focus session is running."
                    inLockdown -> "Lockdown active" to "$appLabel is locked during your scheduled lockdown window."
                    else -> "Daily limit reached" to "You reached your ${rule.dailyLimitMinutes}m daily limit for $appLabel."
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
        private const val EVENT_FLUSH_GRACE_MS = 15_000L
        private const val MAX_SINGLE_TICK_MS = 60_000L
    }
}
