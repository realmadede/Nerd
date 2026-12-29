package org.commitmentblocker.focus

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.commitmentblocker.MainActivity
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.enforcement.PackagePolicyController
import org.commitmentblocker.persistence.ActiveFocusSnapshot
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.ui.ActiveFocusState
import org.commitmentblocker.ui.FocusCompletionSummary
import org.commitmentblocker.usage.CommitmentAccessibilityService
import org.commitmentblocker.usage.UsageStatsTracker
import org.commitmentblocker.widget.NerdWidgetProvider
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide singleton state holder shared by [FocusTimerService], [NerdFocusTileService],
 * and [org.commitmentblocker.ui.MainViewModel].
 */
@Singleton
class FocusTimerController @Inject constructor() {
    private val _state = MutableStateFlow(ActiveFocusState())
    val state: StateFlow<ActiveFocusState> = _state.asStateFlow()

    fun updateState(transform: (ActiveFocusState) -> ActiveFocusState) {
        _state.update(transform)
    }
}

/**
 * Exact wakeup receiver scheduled via [AlarmManager] so Focus completion bells and Pomodoro
 * transitions fire on the exact second even when Android Doze throttles background coroutines.
 *
 * On Android 12+ (`targetSdk = 36`), starting a Foreground Service from an inexact alarm
 * fallback throws `ForegroundServiceStartNotAllowedException`. If starting the service is
 * blocked, this receiver completes any expired Focus phase directly inside `goAsync()` so
 * DND, grayscale, and package locks are never stranded.
 */
@AndroidEntryPoint
class FocusPhaseAlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var preferences: AppPreferencesDataStore
    @Inject lateinit var focusAndTodoDao: FocusAndTodoDao
    @Inject lateinit var dndController: DndController
    @Inject lateinit var policyController: PackagePolicyController
    @Inject lateinit var repository: CommitmentRepository
    @Inject lateinit var usageStatsTracker: UsageStatsTracker
    @Inject lateinit var controller: FocusTimerController

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != FocusTimerService.ACTION_PHASE_ALARM) return
        val serviceIntent = Intent(context, FocusTimerService::class.java).apply {
            action = FocusTimerService.ACTION_PHASE_ALARM
        }
        val started = try {
            ContextCompat.startForegroundService(context, serviceIntent)
            true
        } catch (_: Exception) {
            try {
                context.startService(serviceIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!started) {
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val appCtx = context.applicationContext
                    val completed = FocusTimerService.completeExpiredSnapshotIfDue(
                        context = appCtx,
                        preferences = preferences,
                        focusAndTodoDao = focusAndTodoDao,
                        dndController = dndController,
                        policyController = policyController,
                        repository = repository,
                        usageStatsTracker = usageStatsTracker,
                        controller = controller,
                        playChime = true
                    )
                    if (!completed) {
                        // Phase is not yet expired (or is a Pomodoro transition without FGS); refresh widget/tile.
                        NerdWidgetProvider.refreshAll(appCtx)
                        NerdFocusTileService.requestRefresh(appCtx)
                    }
                } catch (_: Exception) {
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

/**
 * Hardened Foreground Service for Focus Mode:
 * - Persists live session state to DataStore so OEM process kills never lose an active session
 * - Schedules an exact AlarmManager wakeup for Doze-immune completion & Pomodoro transitions
 * - Uses native Android Chronometer notifications (zero per-second IPC notification spam)
 * - Supports Pause/Resume, +5m flow extension, <60s accidental-start hygiene, timed-habit
 *   auto-completion, silent distraction tracking, and a gentle procedural singing-bowl bell.
 */
@AndroidEntryPoint
class FocusTimerService : Service() {

    @Inject lateinit var controller: FocusTimerController
    @Inject lateinit var dndController: DndController
    @Inject lateinit var policyController: PackagePolicyController
    @Inject lateinit var repository: CommitmentRepository
    @Inject lateinit var enforcementCoordinator: EnforcementCoordinator
    @Inject lateinit var focusAndTodoDao: FocusAndTodoDao
    @Inject lateinit var preferences: AppPreferencesDataStore
    @Inject lateinit var usageStatsTracker: UsageStatsTracker

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tickJob: Job? = null
    private var restrictionsJob: Job? = null
    private var focusSuspendedPackages: Set<String> = emptySet()
    @Volatile private var grayscaleApplied: Boolean = false
    private val phaseTransitionGuard = AtomicBoolean(false)

    @Volatile private var phaseStartElapsedMs: Long = 0L
    @Volatile private var phaseDurationSeconds: Int = 0
    @Volatile private var phaseEndWallEpochMs: Long = 0L
    @Volatile private var pausedStartedElapsedMs: Long = 0L
    @Volatile private var pausedStartedWallEpochMs: Long = 0L
    @Volatile private var pausedAccumulatedMs: Long = 0L
    @Volatile private var isStopping: Boolean = false
    private val firedWarningMilestones = mutableSetOf<Int>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val note = intent.getStringExtra(EXTRA_COMPLETION_NOTE).orEmpty()
                stopSession(completedFully = false, completionNote = note)
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                pauseSession()
                return START_STICKY
            }
            ACTION_RESUME -> {
                resumeSession()
                return START_STICKY
            }
            ACTION_EXTEND_5M -> {
                extendPhaseByMinutes(5)
                return START_STICKY
            }
            ACTION_SKIP_BREAK -> {
                if (controller.state.value.isRunning && controller.state.value.mode == "Pomodoro") {
                    transitionPomodoroPhase()
                } else {
                    stopSelf()
                }
                return START_STICKY
            }
            ACTION_PHASE_ALARM -> {
                handlePhaseAlarmWakeup()
                return START_STICKY
            }
            ACTION_RECOVER -> {
                recoverFromPersistedSnapshot()
                return START_STICKY
            }
            ACTION_START -> {
                val mode = intent.getStringExtra(EXTRA_MODE) ?: controller.state.value.mode
                val rawMinutes = intent.getIntExtra(EXTRA_MINUTES, controller.state.value.plannedMinutes)
                val minutes = if (mode == "Stopwatch") rawMinutes.coerceAtLeast(0) else rawMinutes.coerceAtLeast(1)
                val shortBreak = intent.getIntExtra(EXTRA_SHORT_BREAK, controller.state.value.pomodoroShortBreakMinutes)
                val longBreak = intent.getIntExtra(EXTRA_LONG_BREAK, controller.state.value.pomodoroLongBreakMinutes)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: controller.state.value.linkedTaskTitle
                val category = intent.getStringExtra(EXTRA_CATEGORY) ?: controller.state.value.linkedCategory
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L).takeIf { it > 0L }
                val habitId = intent.getLongExtra(EXTRA_HABIT_ID, -1L).takeIf { it > 0L }
                startSession(mode, minutes, shortBreak, longBreak, title, category, taskId, habitId)
                return START_STICKY
            }
            else -> {
                // OS restarted sticky service after process death -> recover seamlessly from DataStore!
                recoverFromPersistedSnapshot()
                return START_STICKY
            }
        }
    }

    private fun startSession(
        mode: String,
        plannedMinutes: Int,
        shortBreakMinutes: Int,
        longBreakMinutes: Int,
        title: String,
        category: String,
        taskId: Long?,
        habitId: Long?
    ) {
        val prior = controller.state.value
        val priorSuspended = if (prior.isRunning) {
            val captured = focusSuspendedPackages
            focusSuspendedPackages = emptySet()
            captured
        } else {
            emptySet()
        }
        if (prior.isRunning && prior.startedAtEpochMs > 0L && !prior.isBreakPhase) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val extraPausedMs = if (prior.isPaused && pausedStartedElapsedMs > 0L) {
                (nowElapsed - pausedStartedElapsedMs).coerceAtLeast(0L)
            } else {
                0L
            }
            val endedMs = System.currentTimeMillis()
            val elapsedMs = (endedMs - prior.startedAtEpochMs - pausedAccumulatedMs - extraPausedMs).coerceAtLeast(0L)
            scope.launch {
                val priorDistractions = preferences.getActiveFocusSnapshotNow()?.distractionAttempts
                    ?: prior.distractionAttempts
                if (elapsedMs >= MIN_LOGGABLE_SESSION_MS) {
                    focusAndTodoDao.insertFocusSession(
                        FocusSessionEntity(
                            taskId = prior.linkedTaskId,
                            taskTitle = prior.linkedTaskTitle,
                            category = prior.linkedCategory,
                            plannedMinutes = if (prior.mode == "Stopwatch") 0 else prior.plannedMinutes,
                            completedMillis = elapsedMs,
                            dndEnabled = prior.dndActive,
                            completedFully = false,
                            startedAtEpochMs = prior.startedAtEpochMs,
                            endedAtEpochMs = endedMs,
                            localDateIso = LocalDate.now().toString(),
                            distractionAttempts = priorDistractions
                        )
                    )
                }
            }
        }
        isStopping = false
        phaseTransitionGuard.set(false)
        pausedAccumulatedMs = 0L
        pausedStartedElapsedMs = 0L
        pausedStartedWallEpochMs = 0L
        firedWarningMilestones.clear()

        val safePlanned = if (mode == "Stopwatch") plannedMinutes.coerceAtLeast(0) else plannedMinutes.coerceAtLeast(1)
        val dndActive = dndController.enableFocusDnd()
        val nowMs = System.currentTimeMillis()
        phaseStartElapsedMs = SystemClock.elapsedRealtime()
        phaseDurationSeconds = safePlanned * 60
        phaseEndWallEpochMs = if (mode == "Stopwatch") 0L else nowMs + (safePlanned * 60_000L)

        controller.updateState {
            it.copy(
                isRunning = true,
                isPaused = false,
                mode = mode,
                plannedMinutes = if (mode == "Stopwatch") it.plannedMinutes else safePlanned,
                remainingSeconds = safePlanned * 60,
                elapsedStopwatchSeconds = 0,
                linkedTaskId = taskId,
                linkedHabitId = habitId,
                linkedTaskTitle = title,
                linkedCategory = category,
                dndActive = dndActive,
                startedAtEpochMs = nowMs,
                isBreakPhase = false,
                pomodoroRound = 1,
                pomodoroShortBreakMinutes = shortBreakMinutes.coerceIn(1, 30),
                pomodoroLongBreakMinutes = longBreakMinutes.coerceIn(5, 45),
                distractionAttempts = 0,
                lastCompletedSummary = null
            )
        }

        if (phaseEndWallEpochMs > 0L) {
            schedulePhaseWakeupAlarm(phaseEndWallEpochMs)
        } else {
            cancelPhaseWakeupAlarm()
        }

        startForegroundWithNotification(controller.state.value)
        persistSnapshotAsync(
            controller.state.value,
            recordWidgetConfig = true,
            preserveDistractions = false
        )
        applyFocusRestrictions(priorSuspended = priorSuspended)
        startTickerLoop()
    }

    private fun pauseSession() {
        val current = controller.state.value
        if (!current.isRunning || current.isPaused) return
        tickJob?.cancel()
        tickJob = null
        cancelPhaseWakeupAlarm()

        pausedStartedElapsedMs = SystemClock.elapsedRealtime()
        pausedStartedWallEpochMs = System.currentTimeMillis()
        val elapsedSec = ((pausedStartedElapsedMs - phaseStartElapsedMs) / 1_000L).coerceAtLeast(0L).toInt()
        val frozenRemaining = if (current.mode == "Stopwatch") {
            elapsedSec
        } else {
            (phaseDurationSeconds - elapsedSec).coerceAtLeast(1)
        }
        phaseEndWallEpochMs = 0L

        controller.updateState {
            it.copy(
                isPaused = true,
                remainingSeconds = if (it.mode == "Stopwatch") it.remainingSeconds else frozenRemaining,
                elapsedStopwatchSeconds = if (it.mode == "Stopwatch") frozenRemaining else it.elapsedStopwatchSeconds
            )
        }
        updateNotificationNow(controller.state.value)
        persistSnapshotAsync(controller.state.value, preserveDistractions = true)
        NerdWidgetProvider.refreshAll(applicationContext)
    }

    private fun resumeSession() {
        val current = controller.state.value
        if (!current.isRunning || !current.isPaused) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        if (pausedStartedElapsedMs > 0L) {
            pausedAccumulatedMs += (nowElapsed - pausedStartedElapsedMs).coerceAtLeast(0L)
            pausedStartedElapsedMs = 0L
        } else if (pausedStartedWallEpochMs > 0L) {
            pausedAccumulatedMs += (nowWall - pausedStartedWallEpochMs).coerceAtLeast(0L)
        }
        pausedStartedWallEpochMs = 0L

        if (current.mode == "Stopwatch") {
            phaseStartElapsedMs = nowElapsed - (current.elapsedStopwatchSeconds * 1_000L)
            phaseEndWallEpochMs = 0L
            cancelPhaseWakeupAlarm()
        } else {
            phaseStartElapsedMs = nowElapsed
            phaseDurationSeconds = current.remainingSeconds.coerceAtLeast(1)
            phaseEndWallEpochMs = nowWall + (phaseDurationSeconds * 1_000L)
            schedulePhaseWakeupAlarm(phaseEndWallEpochMs)
        }

        controller.updateState { it.copy(isPaused = false) }
        updateNotificationNow(controller.state.value)
        persistSnapshotAsync(controller.state.value, preserveDistractions = true)
        startTickerLoop()
        NerdWidgetProvider.refreshAll(applicationContext)
    }

    private fun extendPhaseByMinutes(extraMinutes: Int) {
        val current = controller.state.value
        if (!current.isRunning || current.mode == "Stopwatch") return
        val extraSec = extraMinutes * 60
        phaseDurationSeconds += extraSec
        val newRemaining = current.remainingSeconds + extraSec
        if (!current.isBreakPhase) {
            if (newRemaining > 5 * 60 + 10) {
                firedWarningMilestones.remove(5)
            }
            if (newRemaining <= 10 * 60 + 5) {
                firedWarningMilestones.add(10)
            }
        }
        if (!current.isPaused) {
            phaseEndWallEpochMs = System.currentTimeMillis() + (newRemaining * 1_000L)
            schedulePhaseWakeupAlarm(phaseEndWallEpochMs)
        }
        controller.updateState {
            it.copy(
                plannedMinutes = if (!it.isBreakPhase) it.plannedMinutes + extraMinutes else it.plannedMinutes,
                remainingSeconds = newRemaining
            )
        }
        updateNotificationNow(controller.state.value)
        persistSnapshotAsync(controller.state.value, preserveDistractions = true)
        NerdWidgetProvider.refreshAll(applicationContext)
    }

    private fun handlePhaseAlarmWakeup() {
        val current = controller.state.value
        if (!current.isRunning) {
            recoverFromPersistedSnapshot()
            return
        }
        if (current.isPaused || current.mode == "Stopwatch") return
        val nowWall = System.currentTimeMillis()
        if (phaseEndWallEpochMs in 1L..nowWall + 1_500L) {
            triggerPhaseCompletion(current)
        }
    }

    private fun triggerPhaseCompletion(current: ActiveFocusState) {
        if (!phaseTransitionGuard.compareAndSet(false, true)) return
        try {
            if (current.mode == "Pomodoro") {
                transitionPomodoroPhase(playChime = true)
            } else {
                stopSession(completedFully = true, completionNote = "", playChime = true)
            }
        } finally {
            phaseTransitionGuard.set(false)
        }
    }

    private fun recoverFromPersistedSnapshot() {
        // Start foreground immediately to satisfy Android's startForegroundService 5s SLA.
        startForegroundWithNotification(controller.state.value)
        if (controller.state.value.isRunning && phaseStartElapsedMs > 0L) {
            updateNotificationNow(controller.state.value)
            return
        }
        scope.launch {
            val snap = preferences.getActiveFocusSnapshotNow()
            if (snap == null) {
                preferences.setFocusSessionActive(false)
                preferences.setFocusSessionEndEpochMs(0L)
                withContext(Dispatchers.Main) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return@launch
            }

            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            pausedAccumulatedMs = snap.pausedAccumulatedMs
            grayscaleApplied = snap.grayscaleApplied
            isStopping = false
            phaseTransitionGuard.set(false)

            // If countdown finished while process was dead, complete & log it cleanly!
            val completedExpired = completeExpiredSnapshotIfDue(
                context = applicationContext,
                preferences = preferences,
                focusAndTodoDao = focusAndTodoDao,
                dndController = dndController,
                policyController = policyController,
                repository = repository,
                usageStatsTracker = usageStatsTracker,
                controller = controller,
                playChime = true
            )
            if (completedExpired) {
                grayscaleApplied = false
                withContext(Dispatchers.Main) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return@launch
            }

            // Still active -> restore live state seamlessly!
            val remSec = when {
                snap.isPaused -> snap.pausedRemainingSeconds.coerceAtLeast(1)
                snap.mode == "Stopwatch" -> 0
                else -> ((snap.phaseEndEpochMs - nowWall) / 1_000L).toInt().coerceAtLeast(1)
            }
            val elapsedStopwatch = when {
                snap.mode != "Stopwatch" -> 0
                snap.isPaused -> snap.pausedRemainingSeconds
                else -> ((nowWall - snap.startedAtEpochMs - snap.pausedAccumulatedMs) / 1_000L).toInt().coerceAtLeast(0)
            }

            phaseStartElapsedMs = if (snap.mode == "Stopwatch") {
                nowElapsed - (elapsedStopwatch * 1_000L)
            } else {
                nowElapsed
            }
            phaseDurationSeconds = remSec
            firedWarningMilestones.clear()
            if (!snap.isBreakPhase && snap.mode != "Stopwatch") {
                if (remSec <= 10 * 60) firedWarningMilestones.add(10)
                if (remSec <= 5 * 60) firedWarningMilestones.add(5)
            }
            phaseEndWallEpochMs = if (snap.isPaused || snap.mode == "Stopwatch") 0L else snap.phaseEndEpochMs
            if (snap.isPaused) {
                pausedStartedWallEpochMs = snap.pausedStartedWallEpochMs.takeIf { it > 0L } ?: nowWall
                val pausedAlreadyMs = (nowWall - pausedStartedWallEpochMs).coerceAtLeast(0L)
                pausedStartedElapsedMs = (nowElapsed - pausedAlreadyMs).coerceAtLeast(1L)
            } else {
                pausedStartedWallEpochMs = 0L
                pausedStartedElapsedMs = 0L
            }

            controller.updateState {
                it.copy(
                    isRunning = true,
                    isPaused = snap.isPaused,
                    mode = snap.mode,
                    plannedMinutes = snap.plannedMinutes,
                    remainingSeconds = remSec,
                    elapsedStopwatchSeconds = elapsedStopwatch,
                    linkedTaskId = snap.linkedTaskId,
                    linkedHabitId = snap.linkedHabitId,
                    linkedTaskTitle = snap.title,
                    linkedCategory = snap.category,
                    dndActive = snap.dndActive,
                    startedAtEpochMs = snap.startedAtEpochMs,
                    isBreakPhase = snap.isBreakPhase,
                    pomodoroRound = snap.pomodoroRound,
                    pomodoroShortBreakMinutes = snap.shortBreakMinutes,
                    pomodoroLongBreakMinutes = snap.longBreakMinutes,
                    distractionAttempts = snap.distractionAttempts
                )
            }
            if (phaseEndWallEpochMs > 0L) {
                schedulePhaseWakeupAlarm(phaseEndWallEpochMs)
            }
            updateNotificationNow(controller.state.value)
            if (!snap.isPaused) {
                startTickerLoop()
            }
            NerdWidgetProvider.refreshAll(applicationContext)
            NerdFocusTileService.requestRefresh(applicationContext)
        }
    }

    private fun startTickerLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val current = controller.state.value
                if (!current.isRunning || current.isPaused) break

                val elapsedSec = ((SystemClock.elapsedRealtime() - phaseStartElapsedMs) / 1_000L)
                    .coerceAtLeast(0L)
                    .toInt()

                if (current.mode == "Stopwatch") {
                    controller.updateState { it.copy(elapsedStopwatchSeconds = elapsedSec) }
                } else {
                    val nextRem = (phaseDurationSeconds - elapsedSec).coerceAtLeast(0)
                    if (nextRem == 0) {
                        triggerPhaseCompletion(current)
                        if (current.mode != "Pomodoro") {
                            break
                        }
                    } else {
                        controller.updateState { it.copy(remainingSeconds = nextRem) }
                        maybeTriggerFocusTimeWarning(current, nextRem)
                    }
                }
            }
        }
    }

    private fun maybeTriggerFocusTimeWarning(current: ActiveFocusState, remainingSec: Int) {
        if (current.isBreakPhase || current.mode == "Stopwatch" || remainingSec <= 0) return
        val milestone = when {
            remainingSec <= 5 * 60 && current.plannedMinutes > 5 && 5 !in firedWarningMilestones -> {
                firedWarningMilestones.add(10)
                firedWarningMilestones.add(5)
                5
            }
            remainingSec in (5 * 60 + 1)..(10 * 60) && current.plannedMinutes > 10 && 10 !in firedWarningMilestones -> {
                firedWarningMilestones.add(10)
                10
            }
            else -> null
        } ?: return

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return

        val modeLabel = if (current.mode == "Pomodoro") "Pomodoro" else "Focus"
        val title = current.linkedTaskTitle.ifBlank { "Deep Focus" }
        val subtitle = "$title · $modeLabel"
        val dispatched = CommitmentAccessibilityService.showTimeWarning(
            kind = TimeWarningOverlayActivity.KIND_FOCUS,
            minutesLeft = milestone,
            subtitle = subtitle
        )
        if (!dispatched) {
            TimeWarningOverlayActivity.launch(
                context = applicationContext,
                kind = TimeWarningOverlayActivity.KIND_FOCUS,
                minutesLeft = milestone,
                subtitle = subtitle
            )
        }
    }

    private fun applyFocusRestrictions(priorSuspended: Set<String> = emptySet()) {
        restrictionsJob?.cancel()
        restrictionsJob = scope.launch {
            preferences.setFocusSessionActive(true)
            var appliedGray = grayscaleApplied
            if (preferences.grayscaleDuringFocus.first()) {
                appliedGray = policyController.setGrayscaleEnabled(true).succeeded || appliedGray
                grayscaleApplied = appliedGray
            }
            val desiredSuspended = mutableSetOf<String>()
            if (preferences.focusSuspendTrackedApps.first()) {
                val load = repository.loadVerifiedActiveCommitment()
                if (load is CommitmentLoadResult.Valid) {
                    load.commitment.apps.forEach { rule ->
                        if (rule.packageName in priorSuspended) {
                            desiredSuspended += rule.packageName
                        } else if (!policyController.isPackageSuspended(rule.packageName)) {
                            if (policyController.suspendPackage(rule.packageName).succeeded) {
                                desiredSuspended += rule.packageName
                            }
                        }
                    }
                }
            }
            // Unsuspend any packages from a replaced session that are no longer desired.
            (priorSuspended - desiredSuspended).forEach { pkg ->
                policyController.unsuspendPackage(pkg)
            }
            focusSuspendedPackages = desiredSuspended
            if (appliedGray) {
                persistSnapshotAsync(controller.state.value, preserveDistractions = true)
            }
            runCatching { usageStatsTracker.reconcileUsageAndEnforce() }
        }
    }

    private fun releaseFocusRestrictions(clearEndEpochMs: Boolean = true) {
        restrictionsJob?.cancel()
        if (grayscaleApplied) {
            policyController.setGrayscaleEnabled(false)
            grayscaleApplied = false
        }
        val toUnsuspend = focusSuspendedPackages
        focusSuspendedPackages = emptySet()
        restrictionsJob = scope.launch {
            preferences.setFocusSessionActive(false)
            if (clearEndEpochMs) {
                preferences.setFocusSessionEndEpochMs(0L)
            }
            NerdWidgetProvider.refreshAll(applicationContext)
            if (toUnsuspend.isNotEmpty()) {
                toUnsuspend.forEach { pkg ->
                    policyController.unsuspendPackage(pkg)
                }
            }
            runCatching { usageStatsTracker.reconcileUsageAndEnforce() }
        }
    }

    private fun transitionPomodoroPhase(playChime: Boolean = false) {
        val current = controller.state.value
        if (!current.isRunning || current.mode != "Pomodoro") return
        val nowMs = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val extraPausedMs = if (current.isPaused && pausedStartedElapsedMs > 0L) {
            (nowElapsed - pausedStartedElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }

        if (!current.isBreakPhase) {
            val elapsedMs = (nowMs - current.startedAtEpochMs - pausedAccumulatedMs - extraPausedMs).coerceAtLeast(0L)
            pausedAccumulatedMs = 0L
            pausedStartedElapsedMs = 0L
            pausedStartedWallEpochMs = 0L
            scope.launch {
                val latestDistractions = preferences.getActiveFocusSnapshotNow()?.distractionAttempts
                    ?: current.distractionAttempts
                if (current.startedAtEpochMs > 0L && elapsedMs >= MIN_LOGGABLE_SESSION_MS) {
                    focusAndTodoDao.insertFocusSession(
                        FocusSessionEntity(
                            taskId = current.linkedTaskId,
                            taskTitle = "${current.linkedTaskTitle} (Round ${current.pomodoroRound})",
                            category = current.linkedCategory,
                            plannedMinutes = current.plannedMinutes,
                            completedMillis = elapsedMs,
                            dndEnabled = current.dndActive,
                            completedFully = true,
                            startedAtEpochMs = current.startedAtEpochMs,
                            endedAtEpochMs = nowMs,
                            localDateIso = LocalDate.now().toString(),
                            distractionAttempts = latestDistractions
                        )
                    )
                    if (current.linkedHabitId != null) {
                        completeLinkedHabit(focusAndTodoDao, current.linkedHabitId)
                    }
                    NerdWidgetProvider.refreshAll(applicationContext)
                }
            }
            dndController.restorePreviousDndState()
            if (playChime) {
                MeditationChimePlayer.playGentleBellDetached(applicationContext)
            }
            releaseFocusRestrictions(clearEndEpochMs = false)

            val next = nextPomodoroPhase(current)
            phaseStartElapsedMs = SystemClock.elapsedRealtime()
            phaseDurationSeconds = next.remainingSeconds
            phaseEndWallEpochMs = nowMs + (next.remainingSeconds * 1_000L)
            schedulePhaseWakeupAlarm(phaseEndWallEpochMs)

            controller.updateState {
                next.copy(dndActive = false, startedAtEpochMs = 0L, isPaused = false, distractionAttempts = 0)
            }
            updateNotificationNow(controller.state.value)
            persistSnapshotAsync(controller.state.value, preserveDistractions = false)
            NerdWidgetProvider.refreshAll(applicationContext)
            NerdFocusTileService.requestRefresh(applicationContext)
        } else {
            if (playChime) {
                MeditationChimePlayer.playGentleBellDetached(applicationContext)
            }
            val dndActive = dndController.enableFocusDnd()
            val next = nextPomodoroPhase(current)
            pausedAccumulatedMs = 0L
            pausedStartedElapsedMs = 0L
            pausedStartedWallEpochMs = 0L
            firedWarningMilestones.clear()
            phaseStartElapsedMs = SystemClock.elapsedRealtime()
            phaseDurationSeconds = next.remainingSeconds
            phaseEndWallEpochMs = nowMs + (next.remainingSeconds * 1_000L)
            schedulePhaseWakeupAlarm(phaseEndWallEpochMs)

            applyFocusRestrictions()
            controller.updateState {
                next.copy(dndActive = dndActive, startedAtEpochMs = nowMs, isPaused = false, distractionAttempts = 0)
            }
            updateNotificationNow(controller.state.value)
            persistSnapshotAsync(controller.state.value, preserveDistractions = false)
            NerdWidgetProvider.refreshAll(applicationContext)
            NerdFocusTileService.requestRefresh(applicationContext)
        }
    }

    private fun stopSession(completedFully: Boolean, completionNote: String, playChime: Boolean = false) {
        if (isStopping) return
        isStopping = true
        tickJob?.cancel()
        tickJob = null
        restrictionsJob?.cancel()
        restrictionsJob = null
        firedWarningMilestones.clear()
        cancelPhaseWakeupAlarm()

        val snapshot = controller.state.value
        dndController.restorePreviousDndState()
        if (playChime) {
            MeditationChimePlayer.playGentleBellDetached(applicationContext)
        }

        if (grayscaleApplied) {
            policyController.setGrayscaleEnabled(false)
            grayscaleApplied = false
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val extraPausedMs = if (snapshot.isPaused && pausedStartedElapsedMs > 0L) {
            (nowElapsed - pausedStartedElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        pausedStartedElapsedMs = 0L
        pausedStartedWallEpochMs = 0L
        val endedMs = System.currentTimeMillis()
        val elapsedMs = (endedMs - snapshot.startedAtEpochMs - pausedAccumulatedMs - extraPausedMs).coerceAtLeast(0L)
        val toUnsuspend = focusSuspendedPackages
        focusSuspendedPackages = emptySet()

        controller.updateState {
            it.copy(
                isRunning = false,
                isPaused = false,
                dndActive = false,
                isBreakPhase = false,
                pomodoroRound = 1,
                linkedHabitId = null,
                remainingSeconds = it.plannedMinutes * 60,
                elapsedStopwatchSeconds = 0
            )
        }
        NerdWidgetProvider.refreshAll(applicationContext)
        NerdFocusTileService.requestRefresh(applicationContext)

        scope.launch {
            withContext(NonCancellable) {
                try {
                    val latestDistractions = preferences.getActiveFocusSnapshotNow()?.distractionAttempts
                        ?: snapshot.distractionAttempts
                    preferences.setFocusSessionActive(false)
                    preferences.setFocusSessionEndEpochMs(0L)
                    preferences.clearActiveFocusSnapshot()
                    if (toUnsuspend.isNotEmpty()) {
                        toUnsuspend.forEach { pkg -> policyController.unsuspendPackage(pkg) }
                    }
                    runCatching { usageStatsTracker.reconcileUsageAndEnforce() }

                    val shouldLog = snapshot.startedAtEpochMs > 0L &&
                        !snapshot.isBreakPhase &&
                        (completedFully || elapsedMs >= MIN_LOGGABLE_SESSION_MS)

                    if (shouldLog) {
                        val sessionId = focusAndTodoDao.insertFocusSession(
                            FocusSessionEntity(
                                taskId = snapshot.linkedTaskId,
                                taskTitle = snapshot.linkedTaskTitle,
                                category = snapshot.linkedCategory,
                                plannedMinutes = if (snapshot.mode == "Stopwatch") 0 else snapshot.plannedMinutes,
                                completedMillis = elapsedMs,
                                dndEnabled = snapshot.dndActive,
                                completedFully = completedFully,
                                startedAtEpochMs = snapshot.startedAtEpochMs,
                                endedAtEpochMs = endedMs,
                                localDateIso = LocalDate.now().toString(),
                                completionNote = completionNote.trim(),
                                distractionAttempts = latestDistractions
                            )
                        )
                        if (completedFully && snapshot.linkedHabitId != null) {
                            completeLinkedHabit(focusAndTodoDao, snapshot.linkedHabitId)
                        }
                        controller.updateState {
                            it.copy(
                                lastCompletedSummary = FocusCompletionSummary(
                                    sessionId = sessionId,
                                    title = snapshot.linkedTaskTitle,
                                    completedMinutes = (elapsedMs / 60_000L).toInt().coerceAtLeast(1),
                                    distractionAttempts = latestDistractions,
                                    linkedTaskId = snapshot.linkedTaskId,
                                    completedFully = completedFully
                                )
                            )
                        }
                    }
                    NerdWidgetProvider.refreshAll(applicationContext)
                    NerdFocusTileService.requestRefresh(applicationContext)
                } finally {
                    withContext(Dispatchers.Main) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
    }

    private fun persistSnapshotAsync(
        state: ActiveFocusState,
        recordWidgetConfig: Boolean = false,
        preserveDistractions: Boolean = true
    ) {
        val endMs = phaseEndWallEpochMs
        val pausedAccum = pausedAccumulatedMs
        val pausedWall = pausedStartedWallEpochMs
        val grayApplied = grayscaleApplied
        scope.launch {
            preferences.setFocusSessionActive(state.isRunning && !state.isBreakPhase)
            preferences.setFocusSessionEndEpochMs(if (state.isPaused) 0L else endMs)
            preferences.saveActiveFocusSnapshot(
                snapshot = ActiveFocusSnapshot(
                    mode = state.mode,
                    plannedMinutes = state.plannedMinutes,
                    shortBreakMinutes = state.pomodoroShortBreakMinutes,
                    longBreakMinutes = state.pomodoroLongBreakMinutes,
                    title = state.linkedTaskTitle,
                    category = state.linkedCategory,
                    linkedTaskId = state.linkedTaskId,
                    linkedHabitId = state.linkedHabitId,
                    startedAtEpochMs = state.startedAtEpochMs,
                    phaseEndEpochMs = endMs,
                    isBreakPhase = state.isBreakPhase,
                    pomodoroRound = state.pomodoroRound,
                    isPaused = state.isPaused,
                    pausedRemainingSeconds = if (state.mode == "Stopwatch") state.elapsedStopwatchSeconds else state.remainingSeconds,
                    pausedStartedWallEpochMs = pausedWall,
                    pausedAccumulatedMs = pausedAccum,
                    grayscaleApplied = grayApplied,
                    distractionAttempts = state.distractionAttempts,
                    dndActive = state.dndActive
                ),
                preserveDistractions = preserveDistractions
            )
            if (recordWidgetConfig) {
                preferences.recordFocusConfig(
                    state.mode,
                    state.plannedMinutes.coerceAtLeast(1),
                    state.pomodoroShortBreakMinutes,
                    state.pomodoroLongBreakMinutes
                )
            }
            NerdWidgetProvider.refreshAll(applicationContext)
            NerdFocusTileService.requestRefresh(applicationContext)
        }
    }

    private fun schedulePhaseWakeupAlarm(triggerWallMs: Long) {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, FocusPhaseAlarmReceiver::class.java).apply {
            action = ACTION_PHASE_ALARM
        }
        val pi = PendingIntent.getBroadcast(
            this,
            ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        TimetableAlarmScheduler.scheduleExactOrFallback(am, triggerWallMs, pi)
    }

    private fun cancelPhaseWakeupAlarm() {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, FocusPhaseAlarmReceiver::class.java).apply {
            action = ACTION_PHASE_ALARM
        }
        val pi = PendingIntent.getBroadcast(
            this,
            ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) am.cancel(pi)
    }

    private fun startForegroundWithNotification(state: ActiveFocusState) {
        val notif = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    private fun updateNotificationNow(state: ActiveFocusState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(state))
    }

    override fun onDestroy() {
        tickJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Nerd Focus Timer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Displays active Focus Mode countdown and DND status."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(state: ActiveFocusState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FocusTimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseResumeIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, FocusTimerService::class.java).setAction(
                if (state.isPaused) ACTION_RESUME else ACTION_PAUSE
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val titleText = when {
            state.isPaused -> "Paused · ${state.linkedTaskTitle}"
            state.mode == "Pomodoro" && state.isBreakPhase -> {
                val label = if (state.isLongBreak) "Long Break" else "Short Break"
                "$label · Round ${state.pomodoroRound}"
            }
            state.mode == "Pomodoro" -> "${state.linkedTaskTitle} · Round ${state.pomodoroRound}"
            else -> state.linkedTaskTitle
        }
        val bodyText = when {
            state.isPaused -> "${state.formattedRemaining} remaining"
            state.mode == "Pomodoro" && state.isBreakPhase -> "Round ${state.pomodoroRound + 1} starts automatically"
            state.dndActive -> "Do Not Disturb active"
            else -> "Focus active"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(titleText)
            .setContentText(bodyText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)

        // Native SystemUI Chronometer ticks smoothly without per-second nm.notify() spam!
        if (!state.isPaused && state.isRunning) {
            if (state.mode == "Stopwatch") {
                val baseWall = System.currentTimeMillis() - (state.elapsedStopwatchSeconds * 1_000L)
                builder.setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
                    .setWhen(baseWall)
            } else if (phaseEndWallEpochMs > 0L) {
                builder.setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setWhen(phaseEndWallEpochMs)
            }
        } else {
            builder.setShowWhen(false)
        }

        builder.addAction(
            if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
            if (state.isPaused) "Resume" else "Pause",
            pauseResumeIntent
        )
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "End", stopIntent)

        if (state.mode == "Pomodoro" && state.isBreakPhase) {
            val skipIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, FocusTimerService::class.java).setAction(ACTION_SKIP_BREAK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_media_next, "Skip Break", skipIntent)
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "nerd_focus_timer"
        private const val NOTIFICATION_ID = 4201
        private const val ALARM_REQ_CODE = 4209
        const val MIN_LOGGABLE_SESSION_MS = 60_000L

        const val ACTION_START = "org.commitmentblocker.focus.ACTION_START"
        const val ACTION_STOP = "org.commitmentblocker.focus.ACTION_STOP"
        const val ACTION_PAUSE = "org.commitmentblocker.focus.ACTION_PAUSE"
        const val ACTION_RESUME = "org.commitmentblocker.focus.ACTION_RESUME"
        const val ACTION_EXTEND_5M = "org.commitmentblocker.focus.ACTION_EXTEND_5M"
        const val ACTION_SKIP_BREAK = "org.commitmentblocker.focus.ACTION_SKIP_BREAK"
        const val ACTION_PHASE_ALARM = "org.commitmentblocker.focus.ACTION_PHASE_ALARM"
        const val ACTION_RECOVER = "org.commitmentblocker.focus.ACTION_RECOVER"

        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_SHORT_BREAK = "extra_short_break"
        const val EXTRA_LONG_BREAK = "extra_long_break"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_HABIT_ID = "extra_habit_id"
        const val EXTRA_COMPLETION_NOTE = "extra_completion_note"

        fun nextPomodoroPhase(current: ActiveFocusState): ActiveFocusState {
            return if (!current.isBreakPhase) {
                val breakMins = if (current.pomodoroRound % 4 == 0) {
                    current.pomodoroLongBreakMinutes
                } else {
                    current.pomodoroShortBreakMinutes
                }
                current.copy(
                    isBreakPhase = true,
                    remainingSeconds = breakMins * 60
                )
            } else {
                current.copy(
                    isBreakPhase = false,
                    pomodoroRound = current.pomodoroRound + 1,
                    remainingSeconds = current.plannedMinutes * 60
                )
            }
        }

        suspend fun completeLinkedHabit(focusAndTodoDao: FocusAndTodoDao, habitId: Long) {
            val habits = focusAndTodoDao.getHabitsSnapshot()
            val habit = habits.firstOrNull { it.id == habitId } ?: return
            val today = LocalDate.now()
            val todayIso = today.toString()
            val target = habit.targetValue.coerceAtLeast(1)
            focusAndTodoDao.upsertHabitLog(
                HabitLogEntity(
                    habitId = habit.id,
                    localDateIso = todayIso,
                    completedValue = target,
                    completedAtEpochMs = System.currentTimeMillis()
                )
            )
            val logs = focusAndTodoDao.getHabitLogsSnapshot().filter { it.habitId == habit.id }
            val stats = HabitGrowthMath.computeStats(habit, logs, today)
            focusAndTodoDao.upsertHabit(
                habit.copy(
                    lastCompletedDateIso = todayIso,
                    currentStreak = stats.currentStreak,
                    bestStreak = maxOf(habit.bestStreak, stats.bestStreak)
                )
            )
        }

        /**
         * Completes an expired Focus countdown persisted in DataStore without needing a foreground
         * service (safe from [CommitmentBlockerApp.onCreate] and [FocusPhaseAlarmReceiver] on
         * Android 12–16). Returns true if an expired snapshot was handled and cleaned up.
         */
        suspend fun completeExpiredSnapshotIfDue(
            context: Context,
            preferences: AppPreferencesDataStore,
            focusAndTodoDao: FocusAndTodoDao,
            dndController: DndController,
            policyController: PackagePolicyController,
            repository: CommitmentRepository,
            usageStatsTracker: UsageStatsTracker,
            controller: FocusTimerController,
            playChime: Boolean
        ): Boolean {
            val snap = preferences.getActiveFocusSnapshotNow() ?: return false
            val nowWall = System.currentTimeMillis()
            if (snap.isPaused || snap.mode == "Stopwatch" || snap.phaseEndEpochMs <= 0L || nowWall < snap.phaseEndEpochMs) {
                return false
            }

            if (!snap.isBreakPhase && snap.startedAtEpochMs > 0L) {
                val activeMs = (snap.phaseEndEpochMs - snap.startedAtEpochMs - snap.pausedAccumulatedMs)
                    .coerceAtLeast(snap.plannedMinutes * 60_000L)
                val insertedId = focusAndTodoDao.insertFocusSession(
                    FocusSessionEntity(
                        taskId = snap.linkedTaskId,
                        taskTitle = snap.title,
                        category = snap.category,
                        plannedMinutes = snap.plannedMinutes,
                        completedMillis = activeMs,
                        dndEnabled = snap.dndActive,
                        completedFully = true,
                        startedAtEpochMs = snap.startedAtEpochMs,
                        endedAtEpochMs = snap.phaseEndEpochMs,
                        localDateIso = LocalDate.now().toString(),
                        distractionAttempts = snap.distractionAttempts
                    )
                )
                snap.linkedHabitId?.let { completeLinkedHabit(focusAndTodoDao, it) }
                controller.updateState {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        dndActive = false,
                        isBreakPhase = false,
                        lastCompletedSummary = FocusCompletionSummary(
                            sessionId = insertedId,
                            title = snap.title,
                            completedMinutes = (activeMs / 60_000L).toInt().coerceAtLeast(1),
                            distractionAttempts = snap.distractionAttempts,
                            linkedTaskId = snap.linkedTaskId,
                            completedFully = true
                        )
                    )
                }
            } else {
                controller.updateState {
                    it.copy(isRunning = false, isPaused = false, dndActive = false, isBreakPhase = false)
                }
            }

            dndController.restorePreviousDndState()
            if (snap.grayscaleApplied) {
                runCatching { policyController.setGrayscaleEnabled(false) }
            }
            if (playChime) {
                MeditationChimePlayer.playGentleBellDetached(context.applicationContext)
            }
            preferences.setFocusSessionActive(false)
            preferences.setFocusSessionEndEpochMs(0L)
            preferences.clearActiveFocusSnapshot()
            // Re-reconcile commitments so packages that were only focus-locked are unsuspended.
            runCatching {
                val load = repository.loadVerifiedActiveCommitment()
                if (load is CommitmentLoadResult.Valid) {
                    load.commitment.apps.forEach { rule ->
                        if (policyController.isPackageSuspended(rule.packageName)) {
                            policyController.unsuspendPackage(rule.packageName)
                        }
                    }
                }
                usageStatsTracker.reconcileUsageAndEnforce()
            }
            NerdWidgetProvider.refreshAll(context.applicationContext)
            NerdFocusTileService.requestRefresh(context.applicationContext)
            return true
        }

        fun hydrateControllerFromSnapshot(
            controller: FocusTimerController,
            snap: ActiveFocusSnapshot,
            nowWall: Long = System.currentTimeMillis()
        ) {
            val remSec = when {
                snap.isPaused -> snap.pausedRemainingSeconds.coerceAtLeast(1)
                snap.mode == "Stopwatch" -> 0
                else -> ((snap.phaseEndEpochMs - nowWall) / 1_000L).toInt().coerceAtLeast(1)
            }
            val elapsedStopwatch = when {
                snap.mode != "Stopwatch" -> 0
                snap.isPaused -> snap.pausedRemainingSeconds
                else -> ((nowWall - snap.startedAtEpochMs - snap.pausedAccumulatedMs) / 1_000L).toInt().coerceAtLeast(0)
            }
            controller.updateState {
                it.copy(
                    isRunning = true,
                    isPaused = snap.isPaused,
                    mode = snap.mode,
                    plannedMinutes = snap.plannedMinutes,
                    remainingSeconds = remSec,
                    elapsedStopwatchSeconds = elapsedStopwatch,
                    linkedTaskId = snap.linkedTaskId,
                    linkedHabitId = snap.linkedHabitId,
                    linkedTaskTitle = snap.title,
                    linkedCategory = snap.category,
                    dndActive = snap.dndActive,
                    startedAtEpochMs = snap.startedAtEpochMs,
                    isBreakPhase = snap.isBreakPhase,
                    pomodoroRound = snap.pomodoroRound,
                    pomodoroShortBreakMinutes = snap.shortBreakMinutes,
                    pomodoroLongBreakMinutes = snap.longBreakMinutes,
                    distractionAttempts = snap.distractionAttempts
                )
            }
        }

        fun start(
            context: Context,
            mode: String,
            plannedMinutes: Int,
            title: String,
            category: String,
            taskId: Long?,
            shortBreakMinutes: Int = 5,
            longBreakMinutes: Int = 15,
            habitId: Long? = null
        ) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_MINUTES, plannedMinutes)
                putExtra(EXTRA_SHORT_BREAK, shortBreakMinutes)
                putExtra(EXTRA_LONG_BREAK, longBreakMinutes)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CATEGORY, category)
                if (taskId != null) putExtra(EXTRA_TASK_ID, taskId)
                if (habitId != null) putExtra(EXTRA_HABIT_ID, habitId)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context, completionNote: String = "") {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_COMPLETION_NOTE, completionNote)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun pause(context: Context) {
            try {
                context.startService(Intent(context, FocusTimerService::class.java).setAction(ACTION_PAUSE))
            } catch (_: Exception) {
            }
        }

        fun resume(context: Context) {
            try {
                context.startService(Intent(context, FocusTimerService::class.java).setAction(ACTION_RESUME))
            } catch (_: Exception) {
            }
        }

        fun extendFiveMinutes(context: Context) {
            try {
                context.startService(Intent(context, FocusTimerService::class.java).setAction(ACTION_EXTEND_5M))
            } catch (_: Exception) {
            }
        }

        fun skipBreak(context: Context) {
            try {
                context.startService(Intent(context, FocusTimerService::class.java).setAction(ACTION_SKIP_BREAK))
            } catch (_: Exception) {
            }
        }

        fun recoverIfNeeded(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, FocusTimerService::class.java).setAction(ACTION_RECOVER)
                )
            } catch (_: Exception) {
            }
        }
    }
}
