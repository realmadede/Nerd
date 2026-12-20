package org.commitmentblocker.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import org.commitmentblocker.MainActivity
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.enforcement.PackagePolicyController
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.ui.ActiveFocusState
import java.time.LocalDate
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
 * Persistent Foreground Service for Focus Mode:
 * - Keeps the countdown/stopwatch running accurately when screen is off or user leaves Nerd
 * - Updates a live notification with remaining time
 * - Automatically enables Do Not Disturb (and optional Device Owner Grayscale + tracked-app lock)
 *   on start, and restores everything cleanly on completion or stop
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tickJob: Job? = null
    private var focusSuspendedPackages: Set<String> = emptySet()
    private var grayscaleApplied: Boolean = false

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
            ACTION_START -> {
                val mode = intent.getStringExtra(EXTRA_MODE) ?: controller.state.value.mode
                val minutes = intent.getIntExtra(EXTRA_MINUTES, controller.state.value.plannedMinutes)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: controller.state.value.linkedTaskTitle
                val category = intent.getStringExtra(EXTRA_CATEGORY) ?: controller.state.value.linkedCategory
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L).takeIf { it > 0L }
                startSession(mode, minutes, title, category, taskId)
            }
        }
        return START_STICKY
    }

    private fun startSession(
        mode: String,
        plannedMinutes: Int,
        title: String,
        category: String,
        taskId: Long?
    ) {
        val dndActive = dndController.enableFocusDnd()
        val nowMs = System.currentTimeMillis()
        controller.updateState {
            it.copy(
                isRunning = true,
                mode = mode,
                plannedMinutes = plannedMinutes,
                remainingSeconds = plannedMinutes * 60,
                elapsedStopwatchSeconds = 0,
                linkedTaskId = taskId,
                linkedTaskTitle = title,
                linkedCategory = category,
                dndActive = dndActive,
                startedAtEpochMs = nowMs
            )
        }

        val initialNotif = buildNotification(title, controller.state.value.formattedRemaining, dndActive)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }

        // Apply optional Device Owner grayscale & focus-locked app suspension
        scope.launch {
            if (preferences.grayscaleDuringFocus.first()) {
                grayscaleApplied = policyController.setGrayscaleEnabled(true).succeeded
            }
            if (preferences.focusSuspendTrackedApps.first()) {
                val load = repository.loadVerifiedActiveCommitment()
                if (load is CommitmentLoadResult.Valid) {
                    val locked = mutableSetOf<String>()
                    load.commitment.apps.forEach { rule ->
                        if (!policyController.isPackageSuspended(rule.packageName)) {
                            if (policyController.suspendPackage(rule.packageName).succeeded) {
                                locked += rule.packageName
                            }
                        }
                    }
                    focusSuspendedPackages = locked
                }
            }
        }

        tickJob?.cancel()
        tickJob = scope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (isActive) {
                delay(1_000L)
                val current = controller.state.value
                if (!current.isRunning) break

                if (current.mode == "Stopwatch") {
                    controller.updateState { it.copy(elapsedStopwatchSeconds = current.elapsedStopwatchSeconds + 1) }
                    nm.notify(
                        NOTIFICATION_ID,
                        buildNotification(current.linkedTaskTitle, controller.state.value.formattedRemaining, current.dndActive)
                    )
                } else {
                    val nextRem = (current.remainingSeconds - 1).coerceAtLeast(0)
                    if (nextRem == 0) {
                        stopSession(completedFully = true, completionNote = "")
                        break
                    } else {
                        controller.updateState { it.copy(remainingSeconds = nextRem) }
                        nm.notify(
                            NOTIFICATION_ID,
                            buildNotification(current.linkedTaskTitle, controller.state.value.formattedRemaining, current.dndActive)
                        )
                    }
                }
            }
        }
    }

    private fun stopSession(completedFully: Boolean, completionNote: String) {
        tickJob?.cancel()
        tickJob = null

        val snapshot = controller.state.value
        dndController.restorePreviousDndState()

        if (grayscaleApplied) {
            policyController.setGrayscaleEnabled(false)
            grayscaleApplied = false
        }

        val endedMs = System.currentTimeMillis()
        val elapsedMs = (endedMs - snapshot.startedAtEpochMs).coerceAtLeast(0L)

        scope.launch {
            if (focusSuspendedPackages.isNotEmpty()) {
                focusSuspendedPackages.forEach { pkg ->
                    policyController.unsuspendPackage(pkg)
                }
                focusSuspendedPackages = emptySet()
                // Reconcile immediately so apps that already hit their daily limit stay suspended
                enforcementCoordinator.reconcile()
            }

            if (snapshot.startedAtEpochMs > 0L) {
                focusAndTodoDao.insertFocusSession(
                    FocusSessionEntity(
                        taskId = snapshot.linkedTaskId,
                        taskTitle = snapshot.linkedTaskTitle,
                        category = snapshot.linkedCategory,
                        plannedMinutes = snapshot.plannedMinutes,
                        completedMillis = elapsedMs,
                        dndEnabled = snapshot.dndActive,
                        completedFully = completedFully,
                        startedAtEpochMs = snapshot.startedAtEpochMs,
                        endedAtEpochMs = endedMs,
                        localDateIso = LocalDate.now().toString(),
                        completionNote = completionNote.trim()
                    )
                )
                if (completedFully && snapshot.linkedTaskId != null) {
                    focusAndTodoDao.setTaskCompleted(snapshot.linkedTaskId, true, endedMs)
                }
            }
        }

        controller.updateState {
            it.copy(
                isRunning = false,
                dndActive = false,
                remainingSeconds = it.plannedMinutes * 60,
                elapsedStopwatchSeconds = 0
            )
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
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

    private fun buildNotification(title: String, timeLabel: String, dndOn: Boolean): Notification {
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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$title · $timeLabel")
            .setContentText(if (dndOn) "Do Not Disturb active" else "Focus session active")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "End Focus", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "nerd_focus_timer"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_START = "org.commitmentblocker.focus.ACTION_START"
        const val ACTION_STOP = "org.commitmentblocker.focus.ACTION_STOP"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_COMPLETION_NOTE = "extra_completion_note"

        fun start(
            context: Context,
            mode: String,
            plannedMinutes: Int,
            title: String,
            category: String,
            taskId: Long?
        ) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_MINUTES, plannedMinutes)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CATEGORY, category)
                if (taskId != null) putExtra(EXTRA_TASK_ID, taskId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context, completionNote: String = "") {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_COMPLETION_NOTE, completionNote)
            }
            context.startService(intent)
        }
    }
}
