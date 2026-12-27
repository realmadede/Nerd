package org.commitmentblocker

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.commitmentblocker.backup.DriveAutoBackupObserver
import org.commitmentblocker.enforcement.PackagePolicyController
import org.commitmentblocker.focus.DndController
import org.commitmentblocker.focus.FocusTimerController
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.focus.TimetableAlarmScheduler
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.usage.UsageStatsTracker
import javax.inject.Inject

@HiltAndroidApp
class CommitmentBlockerApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var preferences: AppPreferencesDataStore

    @Inject
    lateinit var focusTimerController: FocusTimerController

    @Inject
    lateinit var driveAutoBackupObserver: DriveAutoBackupObserver

    @Inject
    lateinit var focusAndTodoDao: FocusAndTodoDao

    @Inject
    lateinit var dndController: DndController

    @Inject
    lateinit var policyController: PackagePolicyController

    @Inject
    lateinit var commitmentRepository: CommitmentRepository

    @Inject
    lateinit var usageStatsTracker: UsageStatsTracker

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Watch backed-up Room tables for instant change-driven Drive auto-backup.
        driveAutoBackupObserver.start(appScope)
        // Recover any persisted live Focus session (or finalize expired ones safely without background FGS)
        // and arm timetable/habit reminders.
        appScope.launch {
            val persistedFocus = preferences.getActiveFocusSnapshotNow()
            if (!focusTimerController.state.value.isRunning && persistedFocus != null) {
                val handledExpired = FocusTimerService.completeExpiredSnapshotIfDue(
                    context = applicationContext,
                    preferences = preferences,
                    focusAndTodoDao = focusAndTodoDao,
                    dndController = dndController,
                    policyController = policyController,
                    repository = commitmentRepository,
                    usageStatsTracker = usageStatsTracker,
                    controller = focusTimerController,
                    playChime = false
                )
                if (!handledExpired) {
                    FocusTimerService.hydrateControllerFromSnapshot(focusTimerController, persistedFocus)
                    FocusTimerService.recoverIfNeeded(applicationContext)
                }
            } else if (!focusTimerController.state.value.isRunning && preferences.isFocusSessionRunningNow()) {
                preferences.setFocusSessionActive(false)
                preferences.setFocusSessionEndEpochMs(0L)
            }
            runCatching {
                TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                    applicationContext,
                    focusAndTodoDao.getTimetableEntriesSnapshot()
                )
                TimetableAlarmScheduler.scheduleNextHabitReminder(
                    applicationContext,
                    focusAndTodoDao.getHabitsSnapshot(),
                    focusAndTodoDao.getHabitLogsSnapshot()
                )
            }
        }
    }
}
