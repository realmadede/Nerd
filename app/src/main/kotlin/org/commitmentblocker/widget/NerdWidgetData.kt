package org.commitmentblocker.widget

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.commitmentblocker.analytics.DisciplineScoreCalculator
import org.commitmentblocker.analytics.TrendMath
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.expenses.NerdPdfExporter
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.focus.FocusTimerController
import org.commitmentblocker.focus.HabitGrowthMath
import org.commitmentblocker.focus.TimetableMath
import org.commitmentblocker.persistence.ActiveFocusSnapshot
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.WidgetFocusConfig
import org.commitmentblocker.ui.ActiveFocusState
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NerdWidgetEntryPoint {
    fun preferences(): AppPreferencesDataStore
    fun repository(): CommitmentRepository
    fun expenseDao(): ExpenseDao
    fun focusAndTodoDao(): FocusAndTodoDao
    fun enforcementCoordinator(): EnforcementCoordinator
    fun dailyResetEvaluator(): DailyResetEvaluator
    fun focusTimerController(): FocusTimerController
}

/**
 * The responsive layouts.
 * [appSlots] is how many per-app allowance rows the layout shows; [showsSparkline] puts the inline 7-day score
 * sparkline in the top row; [showsAnalysis] shows the full analysis panel (score trend + focus bars).
 */
enum class WidgetLayoutKind(
    val appSlots: Int,
    val showsSparkline: Boolean = false,
    val showsAnalysis: Boolean = false
) {
    /** One row: hero + one-tap Focus. For 2x1 / 3x1 / 4x1 / 2x2 sizes. */
    COMPACT(0),

    /** Default 4x2: hero, inline score sparkline, score ring, commitment ruler, Focus metrics, mode chip, button. */
    STANDARD(0, showsSparkline = true),

    /** 4x3: adds the two tightest per-app Shield allowances and the reset countdown. */
    EXPANDED(2, showsSparkline = true),

    /** 4x4+: the analysis panel (score trend with regression + focus bars) above two per-app allowances. */
    TALL(2, showsAnalysis = true)
}

/** Pure size → layout rules (dp). Used directly on Android < 12 and to name the responsive breakpoints. */
object WidgetSizing {
    const val STANDARD_MIN_WIDTH_DP = 250
    // Each breakpoint is the MEASURED content height of its layout (rendered with Robolectric at 392dp wide;
    // widths down to 300dp don't change it) plus ~2-4dp of slack. A 4x2 on stock launchers is ~110dp tall.
    //   compact 44dp · standard ≈108dp · expanded (2 app rows) 208.7dp · tall (+ analysis panel) 259.7dp
    const val COMPACT_MIN_HEIGHT_DP = 44
    const val STANDARD_MIN_HEIGHT_DP = 110
    const val EXPANDED_MIN_HEIGHT_DP = 212
    const val TALL_MIN_HEIGHT_DP = 280

    fun layoutKindFor(widthDp: Int, heightDp: Int): WidgetLayoutKind = when {
        widthDp < STANDARD_MIN_WIDTH_DP || heightDp < STANDARD_MIN_HEIGHT_DP -> WidgetLayoutKind.COMPACT
        heightDp >= TALL_MIN_HEIGHT_DP -> WidgetLayoutKind.TALL
        heightDp >= EXPANDED_MIN_HEIGHT_DP -> WidgetLayoutKind.EXPANDED
        else -> WidgetLayoutKind.STANDARD
    }
}

/**
 * Pure, unit-tested math/formatting helpers for the Nerd Home Screen widget.
 * Day numbering and progress deliberately mirror the in-app Shield dashboard exactly.
 */
object WidgetLogicMath {

    /**
     * Computes the `SystemClock.elapsedRealtime()` base for a countdown [android.widget.Chronometer].
     * Returns `null` if no active future countdown is running.
     */
    fun computeCountdownBaseElapsedMs(
        focusActive: Boolean,
        focusEndWallMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Long? {
        if (!focusActive || focusEndWallMs <= nowWallMs) return null
        val remainingMs = focusEndWallMs - nowWallMs
        return nowElapsedMs + remainingMs
    }

    /** Chronometer base for a countdown with [remainingSeconds] left (counts down to zero). */
    fun countdownBaseElapsedMs(remainingSeconds: Int, nowElapsedMs: Long): Long =
        nowElapsedMs + remainingSeconds.coerceAtLeast(0) * 1_000L

    /** Chronometer base for a stopwatch that has already run [elapsedSeconds] (counts up). */
    fun stopwatchBaseElapsedMs(elapsedSeconds: Int, nowElapsedMs: Long): Long =
        nowElapsedMs - elapsedSeconds.coerceAtLeast(0) * 1_000L

    /** "Day N of M" — N is 1-based and capped at M, exactly like the Shield tab (`elapsedDays + 1`). */
    fun shieldDayNumber(elapsedDays: Long, totalDays: Int): Int {
        val total = totalDays.coerceAtLeast(1)
        return (elapsedDays + 1).coerceIn(1L, total.toLong()).toInt()
    }

    /** Commitment progress 0..1, exactly like the Shield tab's meter: `(elapsedDays + 1) / totalDays`. */
    fun shieldProgress(elapsedDays: Long, totalDays: Int): Float {
        val total = totalDays.coerceAtLeast(1)
        return ((elapsedDays + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    /** Whole days remaining, rounded up — the "25D" hero on the Shield tab. */
    fun remainingDays(remainingMs: Long): Int =
        if (remainingMs <= 0L) 0 else ((remainingMs + CommitmentConstraints.MILLIS_PER_DAY - 1L) / CommitmentConstraints.MILLIS_PER_DAY).toInt()

    /** "0m", "45m", "1h", "1h 5m". */
    fun formatFocusMinutes(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return when {
            m < 60 -> "${m}m"
            m % 60 == 0 -> "${m / 60}h"
            else -> "${m / 60}h ${m % 60}m"
        }
    }

    /** "45m" or "1h 12m" for the reset countdown (never "0m" — at least a minute). */
    fun formatDuration(minutes: Int): String {
        val m = minutes.coerceAtLeast(1)
        return if (m < 60) "${m}m" else "${m / 60}h ${m % 60}m"
    }

    fun minutesUntil(targetEpochMs: Long, nowEpochMs: Long): Int =
        (((targetEpochMs - nowEpochMs).coerceAtLeast(0L)) / 60_000L).toInt()

    /** Orders per-app allowances so the ones that matter most come first: locked, then closest to the limit. */
    fun orderApps(apps: List<WidgetAppUsage>): List<WidgetAppUsage> =
        apps.sortedWith(
            compareByDescending<WidgetAppUsage> { it.limitReached }
                .thenByDescending { it.usageRatio }
                .thenBy { it.label.lowercase() }
        )

    private val GENERIC_PACKAGE_SEGMENTS = setOf("android", "app", "apps", "mobile", "lite", "client", "main")

    /**
     * Readable name when the package manager can't resolve a label (e.g. a package that was uninstalled):
     * the last meaningful package segment, skipping generic ones like "android".
     * `com.instagram.android` → "Instagram", `com.google.android.youtube` → "Youtube".
     */
    fun fallbackLabel(packageName: String): String {
        val segments = packageName.split('.').filter { it.isNotBlank() }
        val meaningful = segments.lastOrNull { it.lowercase() !in GENERIC_PACKAGE_SEGMENTS }
            ?: segments.lastOrNull()
            ?: return packageName
        return meaningful.replaceFirstChar { it.uppercase() }
    }

    /** Past daily scores (oldest first, today excluded) plus the live score for today, capped to [maxPoints]. */
    fun scoreTrendSeries(pastScores: List<Int>, liveScore: Int, maxPoints: Int = 7): List<Int> =
        (pastScores.takeLast((maxPoints - 1).coerceAtLeast(0)) + liveScore).map { it.coerceIn(0, 100) }

    /** A trend needs at least two points and at least one non-zero value; otherwise the chart shows a placeholder. */
    fun hasTrend(series: List<Int>): Boolean = series.size >= 2 && series.any { it > 0 }

    /** How many days of history exist: capped at [maxDays] and, with a commitment, by the days since it began. */
    fun historyDayCount(elapsedDays: Long?, maxDays: Int = 7): Int =
        if (elapsedDays == null) maxDays else (elapsedDays + 1).coerceIn(1L, maxDays.toLong()).toInt()

    /** Signed one-decimal slope: "+2.4", "-1.0", "0.0" (never "-0.0"). */
    fun formatSlope(slope: Double): String {
        val rounded = Math.round(slope * 10.0) / 10.0
        if (rounded == 0.0) return "0.0"
        return String.format(Locale.US, "%+.1f", rounded)
    }

    /** Percentage 0..100 for a progress bar. */
    fun progressPercent(used: Int, limit: Int): Int =
        if (limit <= 0) 0 else ((used.toLong() * 100L) / limit.toLong()).toInt().coerceIn(0, 100)
}

/** Which colored status dot the widget shows. */
enum class WidgetDot { SHIELD, FOCUS, NEUTRAL, DANGER }

/** What the big hero value is. */
enum class WidgetHero { COUNTDOWN, STOPWATCH, SHIELD_DAYS, READY, LOCKED }

/** What tapping the small mode chip does. */
enum class WidgetChipAction { CYCLE_MODE, PAUSE_FOCUS, STOP_FOCUS, SKIP_BREAK, OPEN_APP }

data class WidgetAppUsage(
    val packageName: String,
    val label: String,
    val usedMinutes: Int,
    val limitMinutes: Int,
    val limitReached: Boolean
) {
    val remainingMinutes: Int get() = (limitMinutes - usedMinutes).coerceAtLeast(0)
    val usageRatio: Float
        get() = if (limitMinutes <= 0) 0f else (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
}

/** Shield status as the widget understands it. */
enum class ShieldState {
    /** No active commitment. */
    NONE,

    /** A verified, unexpired commitment is protecting you. */
    ACTIVE,

    /** The commitment exists but failed verification: Nerd fails closed and keeps apps locked. */
    UNVERIFIED
}

/** Live Focus session state, mirrored from the process-wide Focus controller. */
data class WidgetFocusState(
    val active: Boolean = false,
    val isPaused: Boolean = false,
    val mode: String = WidgetFocusConfig.MODE_TIMER,
    val isBreak: Boolean = false,
    val isLongBreak: Boolean = false,
    val round: Int = 1,
    val dndActive: Boolean = false,
    val remainingSeconds: Int = 0,
    val elapsedSeconds: Int = 0,
    val plannedMinutes: Int = WidgetFocusConfig.DEFAULT_MINUTES
) {
    val isStopwatch: Boolean get() = mode == WidgetFocusConfig.MODE_STOPWATCH
    val isPomodoro: Boolean get() = mode == WidgetFocusConfig.MODE_POMODORO

    val formattedPausedClock: String
        get() {
            val totalSecs = if (isStopwatch) elapsedSeconds else remainingSeconds
            val mins = (totalSecs / 60).coerceAtLeast(0)
            val secs = (totalSecs % 60).coerceAtLeast(0)
            return "%02d:%02d".format(mins, secs)
        }

    companion object {
        fun from(state: ActiveFocusState): WidgetFocusState = WidgetFocusState(
            active = state.isRunning,
            isPaused = state.isPaused,
            mode = WidgetFocusConfig.sanitizeMode(state.mode),
            isBreak = state.isBreakPhase,
            isLongBreak = state.isLongBreak,
            round = state.pomodoroRound,
            dndActive = state.dndActive,
            remainingSeconds = state.remainingSeconds,
            elapsedSeconds = state.elapsedStopwatchSeconds,
            plannedMinutes = state.plannedMinutes
        )

        /**
         * Cold-start fallback when the process just launched and `FocusTimerController` hasn't
         * hydrated from DataStore yet. Returns null if the persisted countdown already expired.
         */
        fun fromPersistedSnapshot(
            snap: ActiveFocusSnapshot,
            nowWallMs: Long = System.currentTimeMillis()
        ): WidgetFocusState? {
            if (!snap.isPaused && snap.mode != WidgetFocusConfig.MODE_STOPWATCH &&
                snap.phaseEndEpochMs > 0L && nowWallMs >= snap.phaseEndEpochMs
            ) {
                return null
            }
            val remSec = when {
                snap.isPaused -> snap.pausedRemainingSeconds.coerceAtLeast(1)
                snap.mode == WidgetFocusConfig.MODE_STOPWATCH -> 0
                else -> ((snap.phaseEndEpochMs - nowWallMs) / 1_000L).toInt().coerceAtLeast(1)
            }
            val elapsedStopwatch = when {
                snap.mode != WidgetFocusConfig.MODE_STOPWATCH -> 0
                snap.isPaused -> snap.pausedRemainingSeconds
                else -> ((nowWallMs - snap.startedAtEpochMs - snap.pausedAccumulatedMs) / 1_000L).toInt().coerceAtLeast(0)
            }
            return WidgetFocusState(
                active = true,
                isPaused = snap.isPaused,
                mode = WidgetFocusConfig.sanitizeMode(snap.mode),
                isBreak = snap.isBreakPhase,
                isLongBreak = snap.isBreakPhase && snap.pomodoroRound % 4 == 0,
                round = snap.pomodoroRound,
                dndActive = snap.dndActive,
                remainingSeconds = remSec,
                elapsedSeconds = elapsedStopwatch,
                plannedMinutes = snap.plannedMinutes
            )
        }
    }
}

data class NerdWidgetSnapshot(
    /** True when the Shield could not be read at all; the widget shows an honest "open Nerd" state. */
    val loadFailed: Boolean = false,
    val disciplineScore: Int = 0,
    val focus: WidgetFocusState = WidgetFocusState(),
    val config: WidgetFocusConfig = WidgetFocusConfig(),
    val todayFocusMinutes: Int = 0,
    val shieldState: ShieldState = ShieldState.NONE,
    val shieldDayNumber: Int = 0,
    val shieldTotalDays: Int = 0,
    val shieldRemainingDays: Int = 0,
    val shieldProgress: Float = 0f,
    val resetsInMinutes: Int = 0,
    val blockedSiteCount: Int = 0,
    val apps: List<WidgetAppUsage> = emptyList(),
    val habitsDoneToday: Int = 0,
    val habitsScheduledToday: Int = 0,
    val upNextTitle: String = "",
    val upNextMeta: String = "",
    val selectedCurrency: SupportedCurrency = SupportedCurrency.DEFAULT,
    val todaySpendMinor: Long = 0L,
    /** Daily Discipline Scores, oldest first; the last point is the live score shown on the ring. */
    val scoreTrend: List<Int> = emptyList(),
    /** Focus minutes for the last seven days, oldest first (today last). */
    val focusWeekMinutes: List<Int> = emptyList(),
    /** One narrow weekday letter per [focusWeekMinutes] entry. */
    val weekDayLabels: List<String> = emptyList()
) {
    val hasTrend: Boolean get() = WidgetLogicMath.hasTrend(scoreTrend)

    /** Slope / average / projection of [scoreTrend], or null while there is not enough data. */
    val trendSummary: TrendMath.TrendSummary?
        get() = if (hasTrend) TrendMath.summarize(scoreTrend.map { it.toDouble() }) else null

    val hasActiveCommitment: Boolean get() = shieldState == ShieldState.ACTIVE
    val focusActive: Boolean get() = focus.active
    val limitReachedCount: Int get() = apps.count { it.limitReached }

    /** True when the widget must tell you to open Nerd (failed read or failed integrity check). */
    val needsAttention: Boolean get() = loadFailed || shieldState == ShieldState.UNVERIFIED

    val dot: WidgetDot
        get() = when {
            focusActive -> WidgetDot.FOCUS
            needsAttention -> WidgetDot.DANGER
            hasActiveCommitment -> WidgetDot.SHIELD
            else -> WidgetDot.NEUTRAL
        }

    val hero: WidgetHero
        get() = when {
            focusActive && focus.isStopwatch -> WidgetHero.STOPWATCH
            focusActive -> WidgetHero.COUNTDOWN
            needsAttention -> WidgetHero.LOCKED
            hasActiveCommitment -> WidgetHero.SHIELD_DAYS
            else -> WidgetHero.READY
        }

    /**
     * Idle: cycles Focus mode.
     * Paused: ends the paused session (while the circular Play button resumes it).
     * Pomodoro break: skips the break.
     * Running Focus: pauses the session (while the circular Stop button ends it).
     */
    val chipAction: WidgetChipAction
        get() = when {
            !focusActive -> WidgetChipAction.CYCLE_MODE
            focus.isPaused -> WidgetChipAction.STOP_FOCUS
            focus.isPomodoro && focus.isBreak -> WidgetChipAction.SKIP_BREAK
            else -> WidgetChipAction.PAUSE_FOCUS
        }
}

object NerdWidgetDataLoader {

    suspend fun load(context: Context): NerdWidgetSnapshot = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val ep = try {
            EntryPointAccessors.fromApplication(appContext, NerdWidgetEntryPoint::class.java)
        } catch (_: Exception) {
            return@withContext NerdWidgetSnapshot(loadFailed = true)
        }

        val prefs = ep.preferences()
        val focusDao = ep.focusAndTodoDao()
        val expenseDao = ep.expenseDao()

        // Every section is read independently so one failure degrades only that part of the widget.
        val liveFocusState = runCatching { ep.focusTimerController().state.value }.getOrNull()
        val focus = when {
            liveFocusState?.isRunning == true -> WidgetFocusState.from(liveFocusState)
            else -> runCatching {
                prefs.getActiveFocusSnapshotNow()?.let { snap ->
                    WidgetFocusState.fromPersistedSnapshot(snap)
                }
            }.getOrNull() ?: WidgetFocusState()
        }
        val config = runCatching { prefs.getWidgetFocusConfig() }.getOrDefault(WidgetFocusConfig())
        val currency = runCatching { SupportedCurrency.fromCode(prefs.defaultCurrencyCode.first()) }
            .getOrDefault(SupportedCurrency.DEFAULT)

        // Trusted (tamper-resistant) time, the same source the Shield tab uses.
        val trustedNow = runCatching { ep.enforcementCoordinator().evaluateTrustedClock().first }
            .getOrDefault(System.currentTimeMillis())

        var shieldFailed = false
        var shieldState = ShieldState.NONE
        var commitment: Commitment? = null
        try {
            when (val result = ep.repository().loadVerifiedActiveCommitment()) {
                is CommitmentLoadResult.Valid -> {
                    val c = result.commitment
                    if (c.status == CommitmentStatus.ACTIVE && c.expiresAtEpochMs > trustedNow) {
                        commitment = c
                        shieldState = ShieldState.ACTIVE
                    }
                }
                is CommitmentLoadResult.CorruptedOrMissing -> shieldState = ShieldState.UNVERIFIED
                CommitmentLoadResult.None -> Unit
            }
        } catch (_: Exception) {
            shieldFailed = true
        }

        // Resolve "today" consistently in the commitment's frozen timezone when active (otherwise device TZ)
        // so today's Focus, spend, habits, and 7-day charts always agree on the same calendar day.
        val localToday: LocalDate = commitment?.let { c ->
            runCatching { ep.dailyResetEvaluator().currentLocalDate(trustedNow, c.timezoneId) }.getOrNull()
        } ?: LocalDate.now()
        val todayIso = localToday.toString()
        val monthPrefix = todayIso.substring(0, 7)

        val focusMinutes = runCatching { (focusDao.sumFocusMillisForDate(todayIso) / 60_000L).toInt() }.getOrDefault(0)
        val spendToday = runCatching { expenseDao.sumSpendForDate(currency.code, todayIso) }.getOrDefault(0L)

        var dayNumber = 0
        var totalDays = 0
        var remainingDays = 0
        var progress = 0f
        var resetsIn = 0
        var blockedSites = 0
        var todayUsage: List<DailyAppUsage> = emptyList()
        var usageLoadFailed = false
        var elapsedDaysForHistory: Long? = null
        var apps: List<WidgetAppUsage> = emptyList()

        commitment?.let { c ->
            totalDays = c.originalDurationDays.coerceAtLeast(1)
            val elapsedDays = c.elapsedDaysAt(trustedNow)
            elapsedDaysForHistory = elapsedDays
            dayNumber = WidgetLogicMath.shieldDayNumber(elapsedDays, totalDays)
            progress = WidgetLogicMath.shieldProgress(elapsedDays, totalDays)
            remainingDays = WidgetLogicMath.remainingDays(c.remainingMillisAt(trustedNow))

            runCatching {
                val reset = ep.dailyResetEvaluator()
                resetsIn = WidgetLogicMath.minutesUntil(reset.nextMidnightEpochMs(trustedNow, c.timezoneId), trustedNow)
                todayUsage = ep.repository().observeDailyUsageForDate(c.id, todayIso).first()
            }.onFailure { usageLoadFailed = true }
            apps = buildAppUsage(appContext, c, todayUsage, trustedNow)
            blockedSites = runCatching { focusDao.getBlockedDomains(c.id).size }.getOrDefault(0)
        }

        val budgetMinor = runCatching {
            expenseDao.getBudgetsSnapshot().firstOrNull { b ->
                b.currencyCode.equals(currency.code, ignoreCase = true) &&
                    b.category == NerdPdfExporter.TOTAL_BUDGET_KEY
            }?.monthlyLimitMinorUnits
        }.getOrNull()

        val allHabits = runCatching { focusDao.getHabitsSnapshot() }.getOrDefault(emptyList())
        val allHabitLogs = runCatching { focusDao.getHabitLogsSnapshot() }.getOrDefault(emptyList())
        val habitLogsById = allHabitLogs.groupBy { it.habitId }
        val habitStatsToday = allHabits.map { h ->
            HabitGrowthMath.computeStats(h, habitLogsById[h.id].orEmpty(), localToday)
        }
        val scheduledHabitsToday = habitStatsToday.filter { it.isScheduledToday }
        val habitsDoneToday = scheduledHabitsToday.count { it.isDoneToday }
        val habitsScheduledToday = scheduledHabitsToday.size

        val timetableEntries = runCatching { focusDao.getTimetableEntriesSnapshot() }.getOrDefault(emptyList())
        val timetableStatus = runCatching { TimetableMath.findCurrentAndNext(timetableEntries) }.getOrNull()
        val (upNextTitle, upNextMeta) = when {
            timetableStatus?.currentEntry != null -> {
                val cur = timetableStatus.currentEntry
                cur.title to "Now · ${TimetableMath.formatTime(cur.endHour, cur.endMinute)}"
            }
            timetableStatus?.nextEntry != null && timetableStatus.nextOccursToday -> {
                val nxt = timetableStatus.nextEntry
                val mins = timetableStatus.minutesUntilNext ?: 0L
                val eta = if (mins >= 60L) "${mins / 60L}h ${mins % 60L}m" else "${mins.coerceAtLeast(1L)}m"
                nxt.title to "${TimetableMath.formatTime(nxt.startHour, nxt.startMinute)} · in $eta"
            }
            else -> "" to ""
        }

        val score = runCatching {
            // Without today's usage the Shield part would silently drop out of the score; show the app's
            // last computed score instead of a different number.
            check(!usageLoadFailed) { "today's usage unavailable" }
            val monthSpent = expenseDao.sumSpendForMonth(currency.code, monthPrefix)
            val budget = budgetMinor
            DisciplineScoreCalculator.calculate(
                todayAppUsage = todayUsage,
                todayFocusMinutes = focusMinutes,
                monthSpentMinorUnits = monthSpent,
                monthBudgetMinorUnits = budget,
                habitsCompletedToday = habitsDoneToday,
                totalHabits = habitsScheduledToday,
                dayOfMonth = localToday.dayOfMonth,
                daysInMonth = localToday.lengthOfMonth()
            ).totalScore
        }.getOrElse {
            // Fall back to the last score the app computed rather than showing a made-up zero.
            runCatching { prefs.getLastDisciplineScore() }.getOrDefault(0)
        }

        // 7-day score history: past days are recomputed with the same calculator, today is the live score.
        val finalScore = score.coerceIn(0, 100)
        val historyDays = WidgetLogicMath.historyDayCount(elapsedDaysForHistory)
        val pastScores = runCatching {
            loadPastScores(
                ep = ep,
                commitment = commitment,
                localToday = localToday,
                pastDays = historyDays - 1,
                currencyCode = currency.code,
                budgetMinor = budgetMinor,
                habits = allHabits,
                habitLogsById = habitLogsById
            )
        }.getOrDefault(emptyList())
        val scoreTrend = WidgetLogicMath.scoreTrendSeries(pastScores, finalScore)

        val focusWeek = runCatching {
            (6 downTo 0).map { back ->
                val date = localToday.minusDays(back.toLong())
                (focusDao.sumFocusMillisForDate(date.toString()) / 60_000L).toInt() to
                    date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            }
        }.getOrDefault(emptyList())

        NerdWidgetSnapshot(
            loadFailed = shieldFailed,
            disciplineScore = finalScore,
            focus = focus,
            config = config,
            todayFocusMinutes = focusMinutes,
            shieldState = shieldState,
            shieldDayNumber = dayNumber,
            shieldTotalDays = totalDays,
            shieldRemainingDays = remainingDays,
            shieldProgress = progress,
            resetsInMinutes = resetsIn,
            blockedSiteCount = blockedSites,
            apps = apps,
            habitsDoneToday = habitsDoneToday,
            habitsScheduledToday = habitsScheduledToday,
            upNextTitle = upNextTitle,
            upNextMeta = upNextMeta,
            selectedCurrency = currency,
            todaySpendMinor = spendToday,
            scoreTrend = scoreTrend,
            focusWeekMinutes = focusWeek.map { it.first },
            weekDayLabels = focusWeek.map { it.second }
        )
    }

    /**
     * Scores for the [pastDays] days before [localToday] (oldest first). Each day is scored from that day's
     * usage rows, focus minutes, month-to-date spend, and scheduled habit logs.
     */
    private suspend fun loadPastScores(
        ep: NerdWidgetEntryPoint,
        commitment: Commitment?,
        localToday: LocalDate,
        pastDays: Int,
        currencyCode: String,
        budgetMinor: Long?,
        habits: List<org.commitmentblocker.persistence.DailyHabitEntity>,
        habitLogsById: Map<Long, List<org.commitmentblocker.persistence.HabitLogEntity>>
    ): List<Int> {
        if (pastDays <= 0) return emptyList()
        val focusDao = ep.focusAndTodoDao()
        val expenseDao = ep.expenseDao()
        val result = ArrayList<Int>(pastDays)
        for (back in pastDays downTo 1) {
            val date = localToday.minusDays(back.toLong())
            val iso = date.toString()
            val dayScore = runCatching {
                val usage = if (commitment != null) {
                    ep.repository().observeDailyUsageForDate(commitment.id, iso).first()
                } else {
                    emptyList()
                }
                val focusMinutes = (focusDao.sumFocusMillisForDate(iso) / 60_000L).toInt()
                val monthSpent = expenseDao.sumSpendThroughDate(currencyCode, iso.substring(0, 7), iso)
                val scheduledForDate = habits.filter { HabitGrowthMath.isScheduledOn(it.scheduledDaysMask, date) }
                val completedForDate = scheduledForDate.count { h ->
                    val target = h.targetValue.coerceAtLeast(1)
                    habitLogsById[h.id].orEmpty().any { it.localDateIso == iso && it.completedValue >= target } ||
                        h.lastCompletedDateIso == iso
                }
                DisciplineScoreCalculator.calculate(
                    todayAppUsage = usage,
                    todayFocusMinutes = focusMinutes,
                    monthSpentMinorUnits = monthSpent,
                    monthBudgetMinorUnits = budgetMinor,
                    habitsCompletedToday = completedForDate,
                    totalHabits = scheduledForDate.size,
                    dayOfMonth = date.dayOfMonth,
                    daysInMonth = date.lengthOfMonth()
                ).totalScore
            }.getOrNull()
            if (dayScore != null) result.add(dayScore)
        }
        return result
    }

    private fun buildAppUsage(
        context: Context,
        commitment: Commitment,
        todayUsage: List<DailyAppUsage>,
        trustedNow: Long
    ): List<WidgetAppUsage> {
        val usageByPackage = todayUsage.associateBy { it.packageName }
        val rows = commitment.apps
            .filter { !it.isExpiredAt(trustedNow, commitment.expiresAtEpochMs) }
            .map { rule ->
                val usage = usageByPackage[rule.packageName]
                val usedMinutes = ((usage?.usedMillis ?: 0L) / CommitmentConstraints.MILLIS_PER_MINUTE).toInt()
                WidgetAppUsage(
                    packageName = rule.packageName,
                    label = resolveLabel(context, rule.packageName),
                    usedMinutes = usedMinutes,
                    limitMinutes = rule.dailyLimitMinutes,
                    limitReached = usage?.isLimitReached == true
                )
            }
        return WidgetLogicMath.orderApps(rows)
    }

    private fun resolveLabel(context: Context, packageName: String): String = try {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        pm.getApplicationLabel(info).toString().ifBlank { WidgetLogicMath.fallbackLabel(packageName) }
    } catch (_: Exception) {
        WidgetLogicMath.fallbackLabel(packageName)
    }
}
