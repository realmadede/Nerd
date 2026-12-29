package org.commitmentblocker.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.commitmentblocker.commitment.AppFamilyPolicy
import org.commitmentblocker.commitment.CommitmentAppRule
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.ScheduleEvaluator
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.enforcement.ReconciliationOutcome
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.UsageSessionEntity
import org.commitmentblocker.persistence.WidgetRefreshSignal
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

    suspend fun reconcileUsageAndEnforce(): ReconciliationOutcome = reconcileMutex.withLock {
        val loadResult = repository.loadVerifiedActiveCommitment()
        if (loadResult !is CommitmentLoadResult.Valid) {
            val outcome = enforcementCoordinator.reconcile()
            if (loadResult is CommitmentLoadResult.None) {
                CommitmentAccessibilityService.clearAllBlockedPackages()
            } else if (loadResult is CommitmentLoadResult.CorruptedOrMissing) {
                // Fail closed on standard Android installs too: keep previously protected apps locked.
                loadResult.fallbackProtectedPackages.forEach { pkg ->
                    CommitmentAccessibilityService.kickOutIfInForeground(
                        targetPackage = pkg,
                        title = "Protection check needed",
                        subtitle = "Open Nerd to verify your active commitment."
                    )
                }
            }
            lastLiveTickElapsedMs = 0L
            lastLiveTickPackage = null
            return@withLock outcome
        }

        val commitment = loadResult.commitment
        // First ensure trusted clock, daily reset, and expiration are reconciled in one pass
        val outcome = enforcementCoordinator.reconcile()
        val trustedNow = outcome.trustedNowEpochMs
        if (outcome.expiredNow) {
            CommitmentAccessibilityService.clearAllBlockedPackages()
            lastLiveTickElapsedMs = 0L
            lastLiveTickPackage = null
            return@withLock outcome
        }
        if (outcome.failClosedTriggered) {
            return@withLock outcome
        }

        val activeRules = commitment.apps
            .filterNot { it.isExpiredAt(trustedNow, commitment.expiresAtEpochMs) }
        val trackedPackages = activeRules.map { it.packageName }.toSet()
        val installedApps = queryInstalledLauncherApps()
        val installedLabelMap = installedApps.toMap()
        val trackedLabels = activeRules.associate { rule ->
            rule.packageName to (installedLabelMap[rule.packageName] ?: resolveAppLabel(rule.packageName))
        }

        // Map every installed sibling (e.g., com.instagram.lite) -> its parent tracked package (com.instagram.android)
        // excluding any independently tracked package so two tracked apps never cancel each other out.
        val siblingToCanonical = HashMap<String, String>()
        activeRules.forEach { rule ->
            siblingToCanonical[rule.packageName] = rule.packageName
            AppFamilyPolicy.findInstalledSiblings(
                rule = rule,
                ruleLabel = trackedLabels[rule.packageName],
                installedApps = installedApps,
                allTrackedPackages = trackedPackages
            ).forEach { siblingPkg -> siblingToCanonical[siblingPkg] = rule.packageName }
        }
        fun resolveCanonicalTracked(pkg: String?): String? {
            if (pkg.isNullOrBlank()) return null
            siblingToCanonical[pkg]?.let { return it }
            val matched = AppFamilyPolicy.findMatchingRule(
                packageName = pkg,
                appLabel = installedLabelMap[pkg] ?: resolveAppLabelOrNull(pkg),
                activeRules = activeRules,
                trackedLabels = trackedLabels
            )
            return matched?.packageName
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
        CommitmentAccessibilityService.setBlockedCacheMetadata(commitment.id, todayIso)
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val isScreenInteractive = powerManager.isInteractive

        val activeAccessibility = CommitmentAccessibilityService.activeInstance
        var anyReachedLimit = false
        var usageRecorded = false

        val elapsedGapMs = if (lastLiveTickElapsedMs > 0L) (nowElapsed - lastLiveTickElapsedMs).coerceAtLeast(0L) else 0L
        val useLiveAccessibilityPath = activeAccessibility != null && elapsedGapMs <= MAX_SINGLE_TICK_MS

        if (useLiveAccessibilityPath) {
            // Primary path: direct monotonic foreground tick via live AccessibilityService.
            // Scans all visible interactive windows (catching split-screen, PiP, and pop-up windows!).
            val visiblePackages = activeAccessibility.visibleInteractivePackages()
            val trackedVisible = visiblePackages.firstNotNullOfOrNull { resolveCanonicalTracked(it) }
            val rawLiveFg = try {
                activeAccessibility.rootInActiveWindow?.packageName?.toString()
            } catch (_: Exception) {
                null
            } ?: CommitmentAccessibilityService.currentForegroundPackage
            // Ignore transient SystemUI notification shade so closing the shade doesn't double-count opens
            val effectiveLiveFg = when {
                trackedVisible != null -> trackedVisible
                rawLiveFg == "com.android.systemui" -> lastLiveTickPackage
                else -> resolveCanonicalTracked(rawLiveFg) ?: rawLiveFg
            }

            val prevPkg = lastLiveTickPackage
            val prevElapsed = lastLiveTickElapsedMs

            // Credit elapsed time to the previously foreground tracked app (including the final slice on screen-off).
            if (prevPkg != null && prevPkg in trackedPackages && prevElapsed > 0L) {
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
                    val updated = repository.recordUsageDelta(
                        commitment = commitment,
                        packageName = prevPkg,
                        localDateIso = todayIso,
                        deltaMillis = deltaMs,
                        incrementOpens = 0,
                        trustedNowEpochMs = trustedNow
                    )
                    usageRecorded = true
                    if (updated.isLimitReached) {
                        anyReachedLimit = true
                    }
                }
            }

            // Separately credit an app open to the NEW foreground tracked app (never to prevPkg).
            if (isScreenInteractive && effectiveLiveFg != null && effectiveLiveFg in trackedPackages && effectiveLiveFg != prevPkg) {
                repository.recordUsageDelta(
                    commitment = commitment,
                    packageName = effectiveLiveFg,
                    localDateIso = todayIso,
                    deltaMillis = 0L,
                    incrementOpens = 1,
                    trustedNowEpochMs = trustedNow
                )
                usageRecorded = true
            }

            lastLiveTickPackage = if (isScreenInteractive) effectiveLiveFg else null
            lastLiveTickElapsedMs = nowElapsed
            lastObservedForegroundPackage = if (isScreenInteractive) effectiveLiveFg else null
            preferences.setLastUsageQueryEpochMs(nowWall)
        } else {
            // Fallback path when AccessibilityService is off OR after a >60s gap (e.g. ForegroundMonitorService
            // was killed by OEM battery saver): query real UsageEvents so 15 minutes of continuous scrolling
            // is NEVER clamped down to 1 minute!
            lastLiveTickPackage = null
            lastLiveTickElapsedMs = if (activeAccessibility != null) nowElapsed else 0L

            val lastQueryWall = preferences.getLastUsageQueryEpochMs()
            val windowStart = when {
                lastQueryWall <= 0L -> maxOf(commitment.startEpochMs, nowWall - INITIAL_LOOKBACK_MS)
                lastQueryWall > nowWall -> nowWall - 5_000L
                else -> lastQueryWall
            }

            if (nowWall > windowStart) {
                val rawEvents = queryUsageEvents(windowStart, nowWall)
                val events = rawEvents.map { ev ->
                    val canonical = resolveCanonicalTracked(ev.packageName)
                    if (canonical != null && canonical != ev.packageName) ev.copy(packageName = canonical) else ev
                }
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
                if (activeAccessibility != null && isScreenInteractive) {
                    val visibleTracked = activeAccessibility.visibleInteractivePackages()
                        .firstNotNullOfOrNull { resolveCanonicalTracked(it) }
                    lastLiveTickPackage = visibleTracked ?: result.activeForegroundPackageAtEnd
                }
                val latestEventTs = events.maxOfOrNull { it.timestampEpochMs }
                val nextCursor = when {
                    latestEventTs != null -> maxOf(latestEventTs + 1L, nowWall - EVENT_FLUSH_GRACE_MS)
                    result.activeForegroundPackageAtEnd != null -> nowWall
                    else -> maxOf(windowStart, nowWall - EVENT_FLUSH_GRACE_MS)
                }
                preferences.setLastUsageQueryEpochMs(nextCursor.coerceAtMost(nowWall))

                result.sessions.forEach { session ->
                    repository.insertUsageSession(
                        UsageSessionEntity(
                            commitmentId = commitment.id,
                            packageName = session.packageName,
                            localDateIso = session.localDateIso,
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
                        usageRecorded = true
                        if (updated.isLimitReached) {
                            anyReachedLimit = true
                        }
                    }
                }
            } else {
                preferences.setLastUsageQueryEpochMs(nowWall)
            }
        }

        val finalOutcome = if (anyReachedLimit) {
            enforcementCoordinator.reconcile()
        } else {
            outcome
        }

        // Keep the Home Screen widget's per-app allowances fresh without redrawing every 5-second tick:
        // a limit being hit is shown almost immediately, ordinary usage at most once a minute.
        if (anyReachedLimit) {
            WidgetRefreshSignal.sendThrottled(context, minIntervalMs = LIMIT_REACHED_WIDGET_REFRESH_MS)
        } else if (usageRecorded) {
            WidgetRefreshSignal.sendThrottled(context)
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

        val lockedRules = mutableListOf<CommitmentAppRule>()
        commitment.apps.forEach { rule ->
            val siblings = AppFamilyPolicy.findInstalledSiblings(
                rule = rule,
                ruleLabel = trackedLabels[rule.packageName],
                installedApps = installedApps,
                allTrackedPackages = trackedPackages
            )
            if (rule.isExpiredAt(trustedNow, commitment.expiresAtEpochMs)) {
                CommitmentAccessibilityService.clearBlockedPackage(rule.packageName)
                siblings.forEach { CommitmentAccessibilityService.clearBlockedPackage(it) }
                return@forEach
            }
            val usage = todayUsages[rule.packageName]
            val limitReached = usage?.isLimitReached == true
            if (focusLocked || inLockdown || limitReached) {
                lockedRules += rule
                val appLabel = trackedLabels[rule.packageName] ?: resolveAppLabel(rule.packageName)
                val (title, subtitle) = when {
                    focusLocked -> "Focus mode active" to "$appLabel is locked while your Focus session is running."
                    inLockdown -> "Lockdown active" to "$appLabel is locked during your scheduled lockdown window."
                    else -> "Daily limit reached" to "You reached your ${rule.dailyLimitMinutes}m daily limit for $appLabel."
                }
                CommitmentAccessibilityService.kickOutIfInForeground(rule.packageName, title, subtitle)
                siblings.forEach { siblingPkg ->
                    CommitmentAccessibilityService.kickOutIfInForeground(siblingPkg, title, subtitle)
                }
            } else {
                CommitmentAccessibilityService.clearBlockedPackage(rule.packageName)
                siblings.forEach { CommitmentAccessibilityService.clearBlockedPackage(it) }
                if (isScreenInteractive) {
                    maybeShowDailyLimitWarning(
                        todayIso = todayIso,
                        rule = rule,
                        appLabel = trackedLabels[rule.packageName] ?: resolveAppLabel(rule.packageName),
                        siblings = siblings,
                        usedMillis = usage?.usedMillis ?: 0L
                    )
                }
            }
        }
        CommitmentAccessibilityService.updateAutoBlockedDomains(
            AppFamilyPolicy.companionDomainsFor(lockedRules, trackedLabels)
        )
        finalOutcome
    }

    suspend fun recordSuspendedLaunchAttempt(packageName: String) = reconcileMutex.withLock {
        val (trustedNow, _) = enforcementCoordinator.evaluateTrustedClock()
        val loadResult = repository.loadVerifiedActiveCommitment()
        if (loadResult !is CommitmentLoadResult.Valid) return@withLock
        val commitment = loadResult.commitment
        val activeRules = commitment.apps.filterNot { it.isExpiredAt(trustedNow, commitment.expiresAtEpochMs) }
        val trackedLabels = activeRules.associate { it.packageName to resolveAppLabel(it.packageName) }
        val activeRule = AppFamilyPolicy.findMatchingRule(
            packageName = packageName,
            appLabel = resolveAppLabelOrNull(packageName),
            activeRules = activeRules,
            trackedLabels = trackedLabels
        ) ?: return@withLock

        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
        repository.recordUsageDelta(
            commitment = commitment,
            packageName = activeRule.packageName,
            localDateIso = todayIso,
            deltaMillis = 0L,
            incrementSuspendedAttempts = 1,
            trustedNowEpochMs = trustedNow
        )
    }

    private fun maybeShowDailyLimitWarning(
        todayIso: String,
        rule: CommitmentAppRule,
        appLabel: String,
        siblings: Collection<String>,
        usedMillis: Long
    ) {
        val limitMinutes = rule.dailyLimitMinutes
        if (limitMinutes <= 5 || usedMillis <= 0L) return
        val limitMs = limitMinutes * 60_000L
        val remainingMs = (limitMs - usedMillis).coerceAtLeast(0L)
        if (remainingMs <= 0L) return

        val milestone = when {
            remainingMs <= 5 * 60_000L && limitMinutes > 5 -> 5
            remainingMs <= 10 * 60_000L && limitMinutes > 10 -> 10
            else -> return
        }

        val prefs = context.getSharedPreferences(LIMIT_WARNINGS_PREFS, Context.MODE_PRIVATE)
        val key = "$todayIso|${rule.packageName}|$milestone"
        if (prefs.getBoolean(key, false)) return

        val usedMinutes = ((usedMillis + 30_000L) / 60_000L).toInt().coerceIn(1, limitMinutes)
        val subtitle = "$appLabel · ${usedMinutes}m of ${limitMinutes}m used today"

        var dispatched = CommitmentAccessibilityService.showLimitWarningIfInForeground(
            targetPackage = rule.packageName,
            minutesLeft = milestone,
            subtitle = subtitle
        )
        if (!dispatched) {
            for (siblingPkg in siblings) {
                if (CommitmentAccessibilityService.showLimitWarningIfInForeground(
                        targetPackage = siblingPkg,
                        minutesLeft = milestone,
                        subtitle = subtitle
                    )
                ) {
                    dispatched = true
                    break
                }
            }
        }

        if (dispatched) {
            val editor = prefs.edit()
            // Prune entries from previous days so SharedPreferences stays tiny
            prefs.all.keys
                .filter { !it.startsWith("$todayIso|") }
                .forEach { editor.remove(it) }
            editor.putBoolean(key, true)
            if (milestone == 5) {
                editor.putBoolean("$todayIso|${rule.packageName}|10", true)
            }
            editor.apply()
        }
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

    private fun resolveAppLabel(pkg: String): String =
        resolveAppLabelOrNull(pkg) ?: "this app"

    private fun resolveAppLabelOrNull(pkg: String): String? = try {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(info).toString()
    } catch (_: Exception) {
        null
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
        private const val LIMIT_REACHED_WIDGET_REFRESH_MS = 10_000L
        private const val LIMIT_WARNINGS_PREFS = "nerd_daily_limit_warnings"
    }
}
