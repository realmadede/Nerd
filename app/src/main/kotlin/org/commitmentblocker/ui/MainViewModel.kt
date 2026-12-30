package org.commitmentblocker.ui

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisEngine
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.analytics.DisciplineScoreBreakdown
import org.commitmentblocker.analytics.DisciplineScoreCalculator
import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.backup.BackupResult
import org.commitmentblocker.backup.DriveAutoSyncScheduler
import org.commitmentblocker.backup.EncryptedBackupManager
import org.commitmentblocker.commitment.BedtimeConfig
import org.commitmentblocker.commitment.BedtimeStatus
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.CommitmentEngine
import org.commitmentblocker.commitment.CommitmentException
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.ShieldTimeWindow
import org.commitmentblocker.commitment.ValidationReport
import org.commitmentblocker.enforcement.BedtimeLockController
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.enforcement.PackagePolicyController
import org.commitmentblocker.expenses.NerdPdfExporter
import org.commitmentblocker.expenses.PdfExportResult
import org.commitmentblocker.expenses.PdfVerificationResult
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.focus.DndController
import org.commitmentblocker.focus.FocusTimerController
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.focus.HabitGrowthMath
import org.commitmentblocker.focus.ParsedTimetableDraft
import org.commitmentblocker.focus.TimetableAlarmScheduler
import org.commitmentblocker.focus.TimetableImportParser
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.BlockedDomainEntity
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.LoanEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.persistence.ShieldScheduleEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.commitmentblocker.scheduler.CommitmentScheduler
import org.commitmentblocker.security.BackupPassphraseVault
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.security.PolicyVerifier
import org.commitmentblocker.update.InAppDownloadResult
import org.commitmentblocker.update.UpdateCheckResult
import org.commitmentblocker.update.UpdateHandler
import org.commitmentblocker.usage.ForegroundMonitorService
import org.commitmentblocker.usage.InstalledAppDiscovery
import org.commitmentblocker.usage.InstalledAppInfo
import org.commitmentblocker.usage.UsageStatsTracker
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class FocusCompletionSummary(
    val sessionId: Long,
    val title: String,
    val completedMinutes: Int,
    val distractionAttempts: Int,
    val linkedTaskId: Long?,
    val completedFully: Boolean
)

data class ActiveFocusState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val mode: String = "Timer",
    val plannedMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val elapsedStopwatchSeconds: Int = 0,
    val linkedTaskId: Long? = null,
    val linkedHabitId: Long? = null,
    val linkedTaskTitle: String = "Deep Focus",
    val linkedCategory: String = "",
    val dndActive: Boolean = false,
    val startedAtEpochMs: Long = 0L,
    val isBreakPhase: Boolean = false,
    val pomodoroRound: Int = 1,
    val pomodoroShortBreakMinutes: Int = 5,
    val pomodoroLongBreakMinutes: Int = 15,
    val distractionAttempts: Int = 0,
    val lastCompletedSummary: FocusCompletionSummary? = null
) {
    val isLongBreak: Boolean
        get() = isBreakPhase && pomodoroRound % 4 == 0

    val currentPhaseTotalSeconds: Int
        get() = when {
            mode == "Pomodoro" && isBreakPhase -> {
                (if (isLongBreak) pomodoroLongBreakMinutes else pomodoroShortBreakMinutes) * 60
            }
            else -> (plannedMinutes * 60).coerceAtLeast(1)
        }

    val progress: Float
        get() {
            if (mode == "Stopwatch") return ((elapsedStopwatchSeconds % 60) / 60f)
            val total = currentPhaseTotalSeconds.coerceAtLeast(1)
            return ((total - remainingSeconds).toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    val formattedRemaining: String
        get() {
            val secsTotal = if (mode == "Stopwatch") elapsedStopwatchSeconds else remainingSeconds
            val mins = (secsTotal / 60).coerceAtLeast(0)
            val secs = (secsTotal % 60).coerceAtLeast(0)
            return "%02d:%02d".format(mins, secs)
        }
}

data class CommitmentUiState(
    val isLoading: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val userDisplayName: String = "",
    val latestCommitment: Commitment? = null,
    val todayUsage: List<DailyAppUsage> = emptyList(),
    val historicalUsage: List<DailyAppUsage> = emptyList(),
    val usageSessions: List<UsageSessionSummary> = emptyList(),
    val adaptiveReport: AdaptiveAnalysisReport? = null,
    val disciplineScore: DisciplineScoreBreakdown? = null,
    val currentDate: LocalDate = LocalDate.now(),
    val protectionStatus: DeviceProtectionStatus? = null,
    val hasDndPermission: Boolean = false,
    val isSystemDndActive: Boolean = false,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appLabels: Map<String, String> = emptyMap(),
    val draft: DraftCommitment = DraftCommitment(),
    val draftBlockedDomains: List<String> = emptyList(),
    val draftSchedules: List<ShieldTimeWindow> = emptyList(),
    /** Bedtime Lock chosen while setting up a commitment (fixed once activated). */
    val draftBedtime: BedtimeConfig? = null,
    /** Optional immutable "Block new app installs" lock chosen during setup. */
    val draftBlockAppInstalls: Boolean = false,
    /** Live state of the active commitment's Bedtime Lock; null when it has none. */
    val bedtimeStatus: BedtimeStatus? = null,
    val activeBlockedDomains: List<String> = emptyList(),
    val activeSchedules: List<ShieldTimeWindow> = emptyList(),
    val validationReport: ValidationReport? = null,
    val trustedNowEpochMs: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val isConfiguringNewCommitment: Boolean = false,
    // Expenses + Budgets + Income + Recurring + PDF
    val selectedCurrency: SupportedCurrency = SupportedCurrency.DEFAULT,
    val expenses: List<ExpenseEntity> = emptyList(),
    val budgets: List<ExpenseBudgetEntity> = emptyList(),
    val incomes: List<IncomeEntity> = emptyList(),
    val recurringExpenses: List<RecurringExpenseEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val lastPdfExportResult: PdfExportResult? = null,
    val lastPdfVerificationResult: PdfVerificationResult? = null,
    // Focus + To-Do + Habits + Timetable
    val tasks: List<TodoTaskEntity> = emptyList(),
    val habits: List<DailyHabitEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val timetableEntries: List<TimetableEntryEntity> = emptyList(),
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val focusState: ActiveFocusState = ActiveFocusState(),
    val breathArrivalEnabled: Boolean = false,
    // Preferences & Security toggles
    val grayscaleDuringFocus: Boolean = false,
    val isSystemGrayscaleActive: Boolean = false,
    val focusSuspendTrackedApps: Boolean = true,
    val mindfulFrictionEnabled: Boolean = false,
    val suppressBlockedNotifications: Boolean = true,
    val hasNotificationListenerPermission: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val showStarPrompt: Boolean = false,
    val lastBackupResult: BackupResult? = null,
    val cloudSyncUri: String = "",
    val cloudSyncProviderName: String = "",
    val cloudSyncFileName: String = "",
    val lastCloudSyncEpochMs: Long = 0L,
    val lastCloudSyncError: String = "",
    val autoBackupEnabled: Boolean = false,
    val cloudSyncPending: Boolean = false,
    val hasAutoSyncPassphrase: Boolean = false,
    // Opt-in Update Handler (in-app download + SHA-256 verify + FileProvider install)
    val isCheckingUpdates: Boolean = false,
    val updateCheckResult: UpdateCheckResult? = null,
    val updateDownloadProgress: Float? = null,
    val updateDownloadStatus: String? = null,
    val isUpdateApkReadyToInstall: Boolean = false,
    val showAutoUpdatePrompt: Boolean = false
) {
    val activeCommitment: Commitment?
        get() = latestCommitment?.takeIf { it.status == CommitmentStatus.ACTIVE }

    val expiredCommitment: Commitment?
        get() = latestCommitment?.takeIf { it.status == CommitmentStatus.EXPIRED }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: CommitmentRepository,
    private val preferences: AppPreferencesDataStore,
    private val expenseDao: ExpenseDao,
    private val focusAndTodoDao: FocusAndTodoDao,
    private val focusTimerController: FocusTimerController,
    private val dndController: DndController,
    private val pdfExporter: NerdPdfExporter,
    private val backupManager: EncryptedBackupManager,
    private val passphraseVault: BackupPassphraseVault,
    private val updateHandler: UpdateHandler,
    private val engine: CommitmentEngine,
    private val policyVerifier: PolicyVerifier,
    private val policyController: PackagePolicyController,
    private val enforcementCoordinator: EnforcementCoordinator,
    private val usageStatsTracker: UsageStatsTracker,
    private val appDiscovery: InstalledAppDiscovery,
    private val scheduler: CommitmentScheduler,
    private val dailyResetEvaluator: DailyResetEvaluator,
    private val bedtimeLockController: BedtimeLockController
) : ViewModel() {

    private val analyticsEngine = AdaptiveAnalysisEngine()
    private var latestStarPromptState: Pair<Boolean, Long>? = null
    private var pendingInstallApkAfterPermission: java.io.File? = null
    private var observedTodayIso: String? = null
    private var todayUsageJob: Job? = null
    private var historicalUsageJob: Job? = null
    private var blockedDomainsJob: Job? = null
    private var schedulesJob: Job? = null
    private val _uiState = MutableStateFlow(CommitmentUiState())
    val uiState: StateFlow<CommitmentUiState> = _uiState.asStateFlow()

    init {
        observePreferences()
        observeExpensesAndFocus()
        observeFocusTimerController()
        refreshSystemState()
        observeCommitmentState()
        reconcileDueRecurringExpenses()
        viewModelScope.launch(Dispatchers.IO) { cleanupDuplicateTimetableEntriesInternal() }
        checkAndPrefetchUpdateInBackground()
    }

    private fun observeFocusTimerController() {
        viewModelScope.launch {
            focusTimerController.state.collectLatest { timerState ->
                _uiState.update { it.copy(focusState = timerState) }
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch { preferences.onboardingCompleted.collectLatest { v -> _uiState.update { it.copy(onboardingCompleted = v) } } }
        viewModelScope.launch {
            preferences.userDisplayName.collectLatest { v ->
                val formatted = AppPreferencesDataStore.formatDisplayName(v)
                _uiState.update { it.copy(userDisplayName = formatted) }
            }
        }
        viewModelScope.launch { preferences.defaultCurrencyCode.collectLatest { code -> _uiState.update { it.copy(selectedCurrency = SupportedCurrency.fromCode(code)) }; recomputeDisciplineScore() } }
        viewModelScope.launch { preferences.grayscaleDuringFocus.collectLatest { v -> _uiState.update { it.copy(grayscaleDuringFocus = v) } } }
        viewModelScope.launch { preferences.focusSuspendTrackedApps.collectLatest { v -> _uiState.update { it.copy(focusSuspendTrackedApps = v) } } }
        viewModelScope.launch { preferences.mindfulFrictionEnabled.collectLatest { v -> _uiState.update { it.copy(mindfulFrictionEnabled = v) } } }
        viewModelScope.launch { preferences.suppressBlockedNotifications.collectLatest { v -> _uiState.update { it.copy(suppressBlockedNotifications = v) } } }
        viewModelScope.launch { preferences.biometricLockEnabled.collectLatest { v -> _uiState.update { it.copy(biometricLockEnabled = v) } } }
        viewModelScope.launch { preferences.breathArrivalEnabled.collectLatest { v -> _uiState.update { it.copy(breathArrivalEnabled = v) } } }
        viewModelScope.launch {
            preferences.cloudSyncUri.collectLatest { uri ->
                _uiState.update { it.copy(cloudSyncUri = uri) }
                if (uri.isNotBlank() && preferences.getCloudSyncProviderNameNow().isBlank()) {
                    withContext(Dispatchers.IO) {
                        val target = backupManager.resolveDriveTarget(Uri.parse(uri))
                        preferences.setCloudSyncTargetMetadata(target.providerName, target.fileName)
                    }
                }
            }
        }
        viewModelScope.launch {
            preferences.cloudSyncProviderName.collectLatest { name ->
                _uiState.update { it.copy(cloudSyncProviderName = name) }
            }
        }
        viewModelScope.launch {
            preferences.cloudSyncFileName.collectLatest { fileName ->
                _uiState.update { it.copy(cloudSyncFileName = fileName) }
            }
        }
        viewModelScope.launch {
            preferences.lastCloudSyncEpochMs.collectLatest { epochMs ->
                _uiState.update { it.copy(lastCloudSyncEpochMs = epochMs) }
            }
        }
        viewModelScope.launch {
            preferences.lastCloudSyncError.collectLatest { err ->
                _uiState.update { it.copy(lastCloudSyncError = err) }
            }
        }
        viewModelScope.launch {
            preferences.autoBackupEnabled.collectLatest { enabled ->
                _uiState.update { it.copy(autoBackupEnabled = enabled) }
                if (!enabled) {
                    DriveAutoSyncScheduler.cancel(appContext)
                }
            }
        }
        viewModelScope.launch {
            preferences.cloudSyncPending.collectLatest { pending ->
                _uiState.update { it.copy(cloudSyncPending = pending) }
            }
        }
        viewModelScope.launch {
            preferences.hasAutoSyncPassphrase.collectLatest { hasPass ->
                _uiState.update { it.copy(hasAutoSyncPassphrase = hasPass) }
            }
        }
        viewModelScope.launch {
            preferences.starPromptState.collectLatest { (starred, dismissedAtMs) ->
                latestStarPromptState = starred to dismissedAtMs
                val shouldShow = AppPreferencesDataStore.shouldShowStarPrompt(
                    starred = starred,
                    dismissedAtEpochMs = dismissedAtMs,
                    nowEpochMs = System.currentTimeMillis()
                )
                _uiState.update { it.copy(showStarPrompt = shouldShow) }
            }
        }
    }

    private fun observeExpensesAndFocus() {
        viewModelScope.launch { expenseDao.observeAllExpenses().collectLatest { list -> _uiState.update { it.copy(expenses = list) }; recomputeDisciplineScore() } }
        viewModelScope.launch { expenseDao.observeBudgets().collectLatest { list -> _uiState.update { it.copy(budgets = list) }; recomputeDisciplineScore() } }
        viewModelScope.launch { expenseDao.observeAllIncome().collectLatest { list -> _uiState.update { it.copy(incomes = list) } } }
        viewModelScope.launch { expenseDao.observeRecurringExpenses().collectLatest { list -> _uiState.update { it.copy(recurringExpenses = list) } } }
        viewModelScope.launch { expenseDao.observeLoans().collectLatest { list -> _uiState.update { it.copy(loans = list) } } }
        viewModelScope.launch { focusAndTodoDao.observeAllTasks().collectLatest { list -> _uiState.update { it.copy(tasks = list) } } }
        viewModelScope.launch {
            focusAndTodoDao.observeHabits().collectLatest { list ->
                _uiState.update { it.copy(habits = list) }
                recomputeDisciplineScore()
                withContext(Dispatchers.IO) {
                    TimetableAlarmScheduler.scheduleNextHabitReminder(
                        appContext,
                        list,
                        focusAndTodoDao.getHabitLogsSnapshot()
                    )
                }
            }
        }
        viewModelScope.launch {
            focusAndTodoDao.observeHabitLogs().collectLatest { logs ->
                _uiState.update { it.copy(habitLogs = logs) }
                recomputeDisciplineScore()
            }
        }
        viewModelScope.launch {
            focusAndTodoDao.observeTimetableEntries().collectLatest { entries ->
                _uiState.update { it.copy(timetableEntries = entries) }
                withContext(Dispatchers.IO) {
                    TimetableAlarmScheduler.scheduleNextTimetableAlarm(appContext, entries)
                }
            }
        }
        viewModelScope.launch { focusAndTodoDao.observeFocusSessions().collectLatest { list -> _uiState.update { it.copy(focusSessions = list) }; recomputeDisciplineScore() } }
    }

    private fun recomputeDisciplineScore() {
        val s = _uiState.value
        val today = LocalDate.now()
        val todayIso = today.toString()
        val monthPrefix = todayIso.substring(0, 7)
        val todayFocusMins = (s.focusSessions.filter { it.localDateIso == todayIso }.sumOf { it.completedMillis } / 60_000L).toInt()
        val monthSpent = s.expenses
            .filter { it.currencyCode.equals(s.selectedCurrency.code, true) && it.localDateIso.startsWith(monthPrefix) }
            .sumOf { it.amountMinorUnits }
        val monthBudget = s.budgets.firstOrNull {
            it.currencyCode.equals(s.selectedCurrency.code, true) && it.category == NerdPdfExporter.TOTAL_BUDGET_KEY
        }?.monthlyLimitMinorUnits
        val logsByHabit = s.habitLogs.groupBy { it.habitId }
        val habitStatsToday = s.habits.map { habit ->
            HabitGrowthMath.computeStats(habit, logsByHabit[habit.id].orEmpty(), today)
        }
        val scheduledToday = habitStatsToday.filter { it.isScheduledToday }
        val habitsDone = scheduledToday.count { it.isDoneToday }

        val breakdown = DisciplineScoreCalculator.calculate(
            todayAppUsage = s.todayUsage,
            todayFocusMinutes = todayFocusMins,
            monthSpentMinorUnits = monthSpent,
            monthBudgetMinorUnits = monthBudget,
            habitsCompletedToday = habitsDone,
            totalHabits = scheduledToday.size,
            dayOfMonth = today.dayOfMonth,
            daysInMonth = today.lengthOfMonth()
        )
        _uiState.update { it.copy(disciplineScore = breakdown, currentDate = today) }
        viewModelScope.launch(Dispatchers.IO) {
            preferences.setLastDisciplineScore(breakdown.totalScore)
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    private fun reconcileDueRecurringExpenses() {
        viewModelScope.launch(Dispatchers.IO) {
            org.commitmentblocker.expenses.SubscriptionNotifier.scheduleDailyCheck(appContext)
            org.commitmentblocker.expenses.SubscriptionNotifier.checkAllAndNotify(appContext, expenseDao)
        }
    }

    private fun observeCommitmentState() {
        viewModelScope.launch {
            repository.observeLatestCommitment().collectLatest { commitment ->
                val (trustedNow, _) = withContext(Dispatchers.IO) {
                    enforcementCoordinator.evaluateTrustedClock()
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        latestCommitment = commitment,
                        trustedNowEpochMs = trustedNow,
                        isConfiguringNewCommitment = if (commitment?.status == CommitmentStatus.ACTIVE) false else it.isConfiguringNewCommitment
                    )
                }
                if (commitment != null) {
                    if (commitment.status == CommitmentStatus.ACTIVE) {
                        try {
                            ForegroundMonitorService.start(appContext)
                        } catch (_: Exception) {
                        }
                    }
                    observeCommitmentDetails(commitment, trustedNow)
                } else {
                    todayUsageJob?.cancel()
                    historicalUsageJob?.cancel()
                    blockedDomainsJob?.cancel()
                    schedulesJob?.cancel()
                    _uiState.update {
                        it.copy(
                            todayUsage = emptyList(),
                            historicalUsage = emptyList(),
                            usageSessions = emptyList(),
                            adaptiveReport = null,
                            activeBlockedDomains = emptyList(),
                            activeSchedules = emptyList()
                        )
                    }
                }
            }
        }
    }

    private fun observeCommitmentDetails(commitment: Commitment, trustedNow: Long) {
        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()
        observedTodayIso = todayIso
        todayUsageJob?.cancel()
        todayUsageJob = viewModelScope.launch {
            repository.observeDailyUsageForDate(commitment.id, todayIso).collectLatest { usageList ->
                _uiState.update { it.copy(todayUsage = usageList) }
                recomputeDisciplineScore()
            }
        }
        historicalUsageJob?.cancel()
        historicalUsageJob = viewModelScope.launch {
            repository.observeAllDailyUsage(commitment.id).collectLatest { allUsage ->
                val sessions = withContext(Dispatchers.IO) {
                    repository.getUsageSessions(commitment.id).map { s ->
                        UsageSessionSummary(s.packageName, s.localDateIso, s.hourOfDay, s.durationMillis)
                    }
                }
                val report = analyticsEngine.analyze(commitment, allUsage, sessions, _uiState.value.trustedNowEpochMs)
                _uiState.update { it.copy(historicalUsage = allUsage, usageSessions = sessions, adaptiveReport = report) }
            }
        }
        blockedDomainsJob?.cancel()
        blockedDomainsJob = viewModelScope.launch {
            focusAndTodoDao.observeBlockedDomains(commitment.id).collectLatest { list ->
                _uiState.update { it.copy(activeBlockedDomains = list.map { d -> d.domain }) }
            }
        }
        schedulesJob?.cancel()
        schedulesJob = viewModelScope.launch {
            focusAndTodoDao.observeShieldSchedules(commitment.id).collectLatest { list ->
                _uiState.update {
                    it.copy(
                        activeSchedules = list.map { s ->
                            ShieldTimeWindow(s.label, s.startHour, s.startMinute, s.endHour, s.endMinute)
                        }
                    )
                }
            }
        }
    }

    fun completeOnboarding(displayName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences.saveOnboardingProfile(displayName.trim().ifBlank { "Nerd" })
        }
    }

    fun updateUserDisplayName(displayName: String) {
        val cleaned = displayName.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            preferences.updateDisplayName(cleaned)
        }
    }

    fun refreshSystemState() {
        viewModelScope.launch(Dispatchers.IO) {
            // Fast path (< 2ms): check permissions & protection state IMMEDIATELY before scanning installed apps
            // so the Shield tab never flashes a false "Usage Access needed" banner on cold start.
            val accessibilityEnabled = isAccessibilityServiceEnabled()
            val notifListenerEnabled = isNotificationListenerEnabled()
            val status = policyVerifier.getProtectionStatus(accessibilityEnabled)
            val dndGranted = dndController.hasDndPermission()
            val dndActive = dndController.isSystemDndActive()
            val systemGrayscaleOn = readSystemGrayscaleState()
            val bedtime = try { bedtimeLockController.currentStatus() } catch (_: Exception) { null }
            _uiState.update { state ->
                state.copy(
                    bedtimeStatus = bedtime,
                    protectionStatus = status,
                    hasDndPermission = dndGranted,
                    isSystemDndActive = dndActive,
                    hasNotificationListenerPermission = notifListenerEnabled,
                    isSystemGrayscaleActive = systemGrayscaleOn
                )
            }

            val apps = appDiscovery.discoverApplications(includeIneligible = false)
            val labels = apps.associate { it.packageName to it.displayName }

            val outcome = usageStatsTracker.reconcileUsageAndEnforce()
            if (outcome.expiredNow) {
                bedtimeLockController.invalidateCache()
            }

            // If local date crossed midnight while the app stayed alive, re-subscribe today's usage flow
            // and recompute date-based discipline / UI aggregations.
            val currentLocalDate = LocalDate.now()
            val activeCommitment = _uiState.value.latestCommitment
            if (activeCommitment != null) {
                val expectedTodayIso = dailyResetEvaluator
                    .currentLocalDate(outcome.trustedNowEpochMs, activeCommitment.timezoneId)
                    .toString()
                if (observedTodayIso != expectedTodayIso) {
                    withContext(Dispatchers.Main) {
                        observeCommitmentDetails(activeCommitment, outcome.trustedNowEpochMs)
                    }
                }
            }

            val refreshedStarPrompt = latestStarPromptState?.let { (starred, dismissedAtMs) ->
                AppPreferencesDataStore.shouldShowStarPrompt(
                    starred = starred,
                    dismissedAtEpochMs = dismissedAtMs,
                    nowEpochMs = System.currentTimeMillis()
                )
            }

            _uiState.update { state ->
                state.copy(
                    currentDate = currentLocalDate,
                    installedApps = apps,
                    appLabels = state.appLabels + labels,
                    protectionStatus = status,
                    hasDndPermission = dndGranted,
                    isSystemGrayscaleActive = systemGrayscaleOn,
                    trustedNowEpochMs = outcome.trustedNowEpochMs,
                    showStarPrompt = refreshedStarPrompt ?: state.showStarPrompt
                )
            }
            recomputeDisciplineScore()

            // Auto-resume APK installation immediately after user grants "Install unknown apps"
            val pendingApk = pendingInstallApkAfterPermission
            if (pendingApk != null && pendingApk.exists() && updateHandler.canRequestPackageInstalls(appContext)) {
                pendingInstallApkAfterPermission = null
                withContext(Dispatchers.Main) {
                    updateHandler.launchInAppInstaller(appContext, pendingApk)
                    _uiState.update { it.copy(updateDownloadStatus = "Opening installer…") }
                }
            }
        }
    }

    // --- Focus Mode (backed by persistent FocusTimerService) ---

    fun setFocusMode(mode: String) {
        if (focusTimerController.state.value.isRunning) return
        val defaultMins = when (mode) {
            "Pomodoro" -> 25
            "Stopwatch" -> 0
            else -> focusTimerController.state.value.plannedMinutes.coerceAtLeast(5)
        }
        focusTimerController.updateState {
            it.copy(
                mode = mode,
                plannedMinutes = if (mode == "Stopwatch") it.plannedMinutes else defaultMins,
                remainingSeconds = defaultMins * 60,
                elapsedStopwatchSeconds = 0
            )
        }
    }

    fun setFocusSessionTitle(title: String) {
        if (focusTimerController.state.value.isRunning) return
        focusTimerController.updateState { it.copy(linkedTaskTitle = title.ifBlank { "Deep Focus" }) }
    }

    fun setFocusDurationMinutes(minutes: Int) {
        if (focusTimerController.state.value.isRunning) return
        val clamped = minutes.coerceIn(5, 180)
        focusTimerController.updateState { it.copy(plannedMinutes = clamped, remainingSeconds = clamped * 60) }
    }

    fun setPomodoroBreakLengths(shortBreakMinutes: Int, longBreakMinutes: Int) {
        if (focusTimerController.state.value.isRunning) return
        focusTimerController.updateState {
            it.copy(
                pomodoroShortBreakMinutes = shortBreakMinutes.coerceIn(1, 30),
                pomodoroLongBreakMinutes = longBreakMinutes.coerceIn(5, 45)
            )
        }
    }

    fun linkFocusTask(task: TodoTaskEntity?) {
        if (focusTimerController.state.value.isRunning) return
        focusTimerController.updateState {
            it.copy(
                linkedTaskId = task?.id,
                linkedTaskTitle = task?.title ?: "Deep Focus",
                linkedCategory = task?.category ?: "",
                plannedMinutes = task?.estimatedMinutes ?: it.plannedMinutes,
                remainingSeconds = (task?.estimatedMinutes ?: it.plannedMinutes) * 60
            )
        }
    }

    fun startFocusSession() {
        val current = focusTimerController.state.value
        if (current.isRunning) return
        FocusTimerService.start(
            context = appContext,
            mode = current.mode,
            plannedMinutes = current.plannedMinutes,
            title = current.linkedTaskTitle,
            category = current.linkedCategory,
            taskId = current.linkedTaskId,
            shortBreakMinutes = current.pomodoroShortBreakMinutes,
            longBreakMinutes = current.pomodoroLongBreakMinutes,
            habitId = current.linkedHabitId
        )
    }

    fun pauseFocusSession() {
        if (!focusTimerController.state.value.isRunning) return
        FocusTimerService.pause(appContext)
    }

    fun resumeFocusSession() {
        if (!focusTimerController.state.value.isRunning) return
        FocusTimerService.resume(appContext)
    }

    fun extendFocusFiveMinutes() {
        if (!focusTimerController.state.value.isRunning) return
        FocusTimerService.extendFiveMinutes(appContext)
    }

    fun stopFocusSession(completionNote: String = "") {
        if (!focusTimerController.state.value.isRunning) return
        FocusTimerService.stop(appContext, completionNote)
    }

    fun skipPomodoroBreak() {
        if (!focusTimerController.state.value.isRunning || focusTimerController.state.value.mode != "Pomodoro" || !focusTimerController.state.value.isBreakPhase) return
        FocusTimerService.skipBreak(appContext)
    }

    fun toggleBreathArrival(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { preferences.setBreathArrivalEnabled(enabled) }
    }

    fun saveFocusCompletionFeedback(
        sessionId: Long,
        quality: String,
        note: String,
        linkedTaskId: Long?,
        markTaskDone: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.updateFocusSessionFeedback(sessionId, quality.trim(), note.trim())
            if (markTaskDone && linkedTaskId != null) {
                focusAndTodoDao.setTaskCompleted(linkedTaskId, true, System.currentTimeMillis())
            }
        }
    }

    fun dismissFocusCompletionSummary() {
        focusTimerController.updateState { it.copy(lastCompletedSummary = null) }
    }

    fun continueFocusTenMinutes() {
        val current = focusTimerController.state.value
        if (current.isRunning) return
        FocusTimerService.start(
            context = appContext,
            mode = "Timer",
            plannedMinutes = 10,
            title = current.linkedTaskTitle,
            category = current.linkedCategory,
            taskId = current.linkedTaskId
        )
    }

    fun addTodoTask(title: String, category: String, estimatedMinutes: Int) {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.insertTask(
                TodoTaskEntity(
                    title = cleaned,
                    category = category,
                    estimatedMinutes = estimatedMinutes.coerceIn(5, 180),
                    isCompleted = false,
                    createdAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun toggleTodoTask(task: TodoTaskEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val nextDone = !task.isCompleted
            focusAndTodoDao.setTaskCompleted(task.id, nextDone, if (nextDone) System.currentTimeMillis() else null)
        }
    }

    fun deleteTodoTask(taskId: Long) {
        viewModelScope.launch(Dispatchers.IO) { focusAndTodoDao.deleteTask(taskId) }
    }

    // --- Daily Habits & Repetitive Growth Tracker ---

    fun saveHabit(
        existingId: Long,
        title: String,
        habitType: String,
        targetValue: Int,
        unitLabel: String,
        scheduledDaysMask: Int,
        reminderHour: Int,
        reminderMinute: Int
    ) {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = if (existingId != 0L) {
                focusAndTodoDao.getHabitsSnapshot().firstOrNull { it.id == existingId }
            } else {
                null
            }
            focusAndTodoDao.upsertHabit(
                DailyHabitEntity(
                    id = existingId,
                    title = cleaned,
                    createdAtEpochMs = existing?.createdAtEpochMs ?: System.currentTimeMillis(),
                    lastCompletedDateIso = existing?.lastCompletedDateIso.orEmpty(),
                    currentStreak = existing?.currentStreak ?: 0,
                    habitType = habitType,
                    targetValue = targetValue.coerceAtLeast(1),
                    unitLabel = unitLabel.trim(),
                    scheduledDaysMask = if (scheduledDaysMask > 0) scheduledDaysMask else DailyHabitEntity.DAYS_EVERY_DAY,
                    reminderHour = reminderHour,
                    reminderMinute = reminderMinute,
                    bestStreak = existing?.bestStreak ?: 0
                )
            )
            TimetableAlarmScheduler.scheduleNextHabitReminder(
                appContext,
                focusAndTodoDao.getHabitsSnapshot(),
                focusAndTodoDao.getHabitLogsSnapshot()
            )
        }
    }

    fun toggleHabitToday(habit: DailyHabitEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val today = LocalDate.now()
            val todayIso = today.toString()
            val logs = focusAndTodoDao.getHabitLogsSnapshot().filter { it.habitId == habit.id }
            val statsBefore = HabitGrowthMath.computeStats(habit, logs, today)
            if (statsBefore.isDoneToday) {
                focusAndTodoDao.deleteHabitLog(habit.id, todayIso)
            } else {
                focusAndTodoDao.upsertHabitLog(
                    HabitLogEntity(
                        habitId = habit.id,
                        localDateIso = todayIso,
                        completedValue = habit.targetValue.coerceAtLeast(1),
                        completedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            recomputeAndPersistHabitStreak(habit, today)
        }
    }

    fun incrementHabitCountToday(habit: DailyHabitEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val today = LocalDate.now()
            val todayIso = today.toString()
            val logs = focusAndTodoDao.getHabitLogsSnapshot().filter { it.habitId == habit.id }
            val currentVal = logs.firstOrNull { it.localDateIso == todayIso }?.completedValue ?: 0
            val target = habit.targetValue.coerceAtLeast(1)
            val nextVal = if (currentVal >= target) 0 else currentVal + 1
            if (nextVal == 0) {
                focusAndTodoDao.deleteHabitLog(habit.id, todayIso)
            } else {
                focusAndTodoDao.upsertHabitLog(
                    HabitLogEntity(
                        habitId = habit.id,
                        localDateIso = todayIso,
                        completedValue = nextVal,
                        completedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            recomputeAndPersistHabitStreak(habit, today)
        }
    }

    fun startTimedHabitFocus(habit: DailyHabitEntity) {
        if (focusTimerController.state.value.isRunning) return
        val mins = habit.targetValue.coerceIn(5, 180)
        FocusTimerService.start(
            context = appContext,
            mode = "Timer",
            plannedMinutes = mins,
            title = habit.title,
            category = "Habit",
            taskId = null,
            habitId = habit.id
        )
    }

    private suspend fun recomputeAndPersistHabitStreak(habit: DailyHabitEntity, today: LocalDate) {
        val target = habit.targetValue.coerceAtLeast(1)
        val updatedLogs = focusAndTodoDao.getHabitLogsSnapshot().filter { it.habitId == habit.id }
        val completedLogs = updatedLogs.filter { it.completedValue >= target }
        val clearedLegacy = if (completedLogs.none { it.localDateIso == today.toString() } &&
            habit.lastCompletedDateIso == today.toString()
        ) {
            habit.copy(lastCompletedDateIso = completedLogs.maxByOrNull { it.localDateIso }?.localDateIso.orEmpty())
        } else {
            habit
        }
        val statsAfter = HabitGrowthMath.computeStats(clearedLegacy, updatedLogs, today)
        val latestDoneDate = if (statsAfter.isDoneToday) {
            today.toString()
        } else {
            completedLogs.maxByOrNull { it.localDateIso }?.localDateIso.orEmpty()
        }
        focusAndTodoDao.upsertHabit(
            clearedLegacy.copy(
                lastCompletedDateIso = latestDoneDate,
                currentStreak = statsAfter.currentStreak,
                bestStreak = maxOf(habit.bestStreak, statsAfter.bestStreak)
            )
        )
        TimetableAlarmScheduler.scheduleNextHabitReminder(
            appContext,
            focusAndTodoDao.getHabitsSnapshot(),
            focusAndTodoDao.getHabitLogsSnapshot()
        )
    }

    fun deleteHabit(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.deleteLogsForHabit(id)
            focusAndTodoDao.deleteHabit(id)
            TimetableAlarmScheduler.scheduleNextHabitReminder(
                appContext,
                focusAndTodoDao.getHabitsSnapshot(),
                focusAndTodoDao.getHabitLogsSnapshot()
            )
        }
    }

    // --- Weekly School / Personal Timetable ---

    fun saveTimetableEntry(
        existingId: Long,
        title: String,
        location: String,
        daysMask: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        notify60: Boolean,
        notify30: Boolean,
        ringAsAlarm: Boolean
    ) {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.upsertTimetableEntry(
                TimetableEntryEntity(
                    id = existingId,
                    title = cleaned,
                    location = location.trim(),
                    daysMask = if (daysMask > 0) daysMask else DailyHabitEntity.DAYS_WEEKDAYS,
                    startHour = startHour.coerceIn(0, 23),
                    startMinute = startMinute.coerceIn(0, 59),
                    endHour = endHour.coerceIn(0, 23),
                    endMinute = endMinute.coerceIn(0, 59),
                    notify60MinBefore = notify60,
                    notify30MinBefore = notify30,
                    ringAsAlarm = ringAsAlarm
                )
            )
            TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                appContext,
                focusAndTodoDao.getTimetableEntriesSnapshot()
            )
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    fun importTimetableEntries(
        drafts: List<ParsedTimetableDraft>,
        ringAsAlarm: Boolean
    ) {
        if (drafts.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            cleanupDuplicateTimetableEntriesInternal()
            val currentEntries = focusAndTodoDao.getTimetableEntriesSnapshot().toMutableList()
            val dedupedDrafts = TimetableImportParser.deduplicateDrafts(drafts)
            var addedAny = false
            dedupedDrafts.forEach { d ->
                val uniqueDays = TimetableImportParser.remainingUniqueDaysMask(d, currentEntries)
                if (uniqueDays > 0) {
                    val entity = TimetableEntryEntity(
                        title = d.title.trim(),
                        location = d.location.trim(),
                        daysMask = uniqueDays,
                        startHour = d.startHour.coerceIn(0, 23),
                        startMinute = d.startMinute.coerceIn(0, 59),
                        endHour = d.endHour.coerceIn(0, 23),
                        endMinute = d.endMinute.coerceIn(0, 59),
                        notify60MinBefore = true,
                        notify30MinBefore = true,
                        ringAsAlarm = ringAsAlarm
                    )
                    val newId = focusAndTodoDao.upsertTimetableEntry(entity)
                    currentEntries += entity.copy(id = newId)
                    addedAny = true
                }
            }
            if (addedAny) {
                TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                    appContext,
                    focusAndTodoDao.getTimetableEntriesSnapshot()
                )
                org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
            }
        }
    }

    private suspend fun cleanupDuplicateTimetableEntriesInternal() {
        val all = focusAndTodoDao.getTimetableEntriesSnapshot()
        val duplicateIds = TimetableImportParser.findDuplicateEntityIdsToDelete(all)
        if (duplicateIds.isNotEmpty()) {
            duplicateIds.forEach { id -> focusAndTodoDao.deleteTimetableEntry(id) }
            TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                appContext,
                focusAndTodoDao.getTimetableEntriesSnapshot()
            )
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    fun deleteTimetableEntry(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.deleteTimetableEntry(id)
            TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                appContext,
                focusAndTodoDao.getTimetableEntriesSnapshot()
            )
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    fun clearAllTimetableEntries() {
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.deleteAllTimetableEntries()
            TimetableAlarmScheduler.scheduleNextTimetableAlarm(appContext, emptyList())
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    fun refreshDndState() {
        _uiState.update {
            it.copy(
                hasDndPermission = dndController.hasDndPermission(),
                isSystemDndActive = dndController.isSystemDndActive()
            )
        }
    }

    fun enableDndForTimetableClass(entry: TimetableEntryEntity) {
        if (!dndController.hasDndPermission()) {
            runCatching { appContext.startActivity(dndController.createDndSettingsIntent()) }
            return
        }
        val endEpochMs = org.commitmentblocker.focus.TimetableMath.computeClassEndEpochMs(entry)
        if (dndController.enableClassDndUntil(endEpochMs)) {
            TimetableAlarmScheduler.scheduleClassDndRestore(appContext, endEpochMs)
            _uiState.update { it.copy(isSystemDndActive = true) }
        }
    }

    fun startTimetablePrepFocus(entry: TimetableEntryEntity) {
        if (focusTimerController.state.value.isRunning) return
        FocusTimerService.start(
            context = appContext,
            mode = "Timer",
            plannedMinutes = 25,
            title = "Prep · ${entry.title}",
            category = "Study",
            taskId = null
        )
    }

    fun openDndSettingsIntent() = dndController.createDndSettingsIntent()

    // --- Expenses, Budgets, Income, Recurring, PDF ---

    fun selectCurrency(currency: SupportedCurrency) {
        viewModelScope.launch(Dispatchers.IO) { preferences.setDefaultCurrencyCode(currency.code) }
    }

    fun addExpense(
        title: String,
        rawAmount: String,
        currency: SupportedCurrency,
        category: String,
        note: String,
        localDateIso: String = LocalDate.now().toString()
    ) {
        val cleanedTitle = title.trim()
        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleanedTitle.isEmpty()) return
        val safeDate = runCatching { LocalDate.parse(localDateIso).toString() }.getOrDefault(LocalDate.now().toString())
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.insertExpense(
                ExpenseEntity(
                    title = cleanedTitle,
                    amountMinorUnits = minorUnits,
                    currencyCode = currency.code,
                    category = category,
                    note = note.trim(),
                    timestampEpochMs = System.currentTimeMillis(),
                    localDateIso = safeDate
                )
            )
        }
    }

    fun updateExpense(
        existing: ExpenseEntity,
        title: String,
        rawAmount: String,
        currency: SupportedCurrency,
        category: String,
        note: String,
        localDateIso: String = existing.localDateIso
    ) {
        val cleanedTitle = title.trim()
        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleanedTitle.isEmpty()) return
        val safeDate = runCatching { LocalDate.parse(localDateIso).toString() }.getOrDefault(existing.localDateIso)
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.insertExpense(
                existing.copy(
                    title = cleanedTitle,
                    amountMinorUnits = minorUnits,
                    currencyCode = currency.code,
                    category = category,
                    note = note.trim(),
                    localDateIso = safeDate
                )
            )
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { expenseDao.deleteExpense(id) }
    }

    fun addIncome(title: String, rawAmount: String, currency: SupportedCurrency) {
        val cleanedTitle = title.trim()
        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleanedTitle.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.insertIncome(
                IncomeEntity(
                    title = cleanedTitle,
                    amountMinorUnits = minorUnits,
                    currencyCode = currency.code,
                    timestampEpochMs = System.currentTimeMillis(),
                    localDateIso = LocalDate.now().toString()
                )
            )
        }
    }

    fun deleteIncome(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { expenseDao.deleteIncome(id) }
    }

    fun setMonthlyBudget(rawLimit: String, currency: SupportedCurrency, category: String = NerdPdfExporter.TOTAL_BUDGET_KEY) {
        val minorUnits = currency.parseToMinorUnits(rawLimit) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.upsertBudget(
                ExpenseBudgetEntity(currencyCode = currency.code, category = category, monthlyLimitMinorUnits = minorUnits)
            )
        }
    }

    fun deleteMonthlyBudget(currency: SupportedCurrency, category: String = NerdPdfExporter.TOTAL_BUDGET_KEY) {
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.deleteBudget(currency.code, category)
        }
    }

    fun upsertSubscription(
        existingId: Long,
        title: String,
        rawAmount: String,
        currency: SupportedCurrency,
        category: String,
        billingCycleDays: Int,
        startDateIso: String,
        notify7DaysBefore: Boolean,
        notify3DaysBefore: Boolean
    ) {
        val cleaned = title.trim()
        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleaned.isEmpty()) return
        val today = LocalDate.now()
        val parsedStart = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(today)
        val nextRenewal = org.commitmentblocker.expenses.SubscriptionReminderMath.computeNextRenewalDate(
            startDate = parsedStart,
            cycleDays = billingCycleDays,
            today = today
        )
        viewModelScope.launch(Dispatchers.IO) {
            val existing = if (existingId != 0L) {
                expenseDao.getRecurringExpensesSnapshot().firstOrNull { it.id == existingId }
            } else {
                null
            }
            expenseDao.upsertRecurringExpense(
                RecurringExpenseEntity(
                    id = existingId,
                    title = cleaned,
                    amountMinorUnits = minorUnits,
                    currencyCode = currency.code,
                    category = category,
                    dayOfMonth = parsedStart.dayOfMonth.coerceIn(1, 28),
                    lastLoggedMonthIso = existing?.lastLoggedMonthIso.orEmpty(),
                    billingCycleDays = billingCycleDays,
                    startDateIso = parsedStart.toString(),
                    nextRenewalDateIso = nextRenewal.toString(),
                    notify7DaysBefore = notify7DaysBefore,
                    notify3DaysBefore = notify3DaysBefore,
                    lastNotified7dRenewalIso = existing?.lastNotified7dRenewalIso.orEmpty(),
                    lastNotified3dRenewalIso = existing?.lastNotified3dRenewalIso.orEmpty()
                )
            )
            reconcileDueRecurringExpenses()
        }
    }

    fun deleteRecurringExpense(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { expenseDao.deleteRecurringExpense(id) }
    }

    fun upsertLoan(
        existingId: Long,
        borrowerName: String,
        rawAmount: String,
        currency: SupportedCurrency,
        note: String,
        lentDateIso: String,
        dueDateIso: String
    ) {
        val cleaned = borrowerName.trim()
        val principal = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleaned.isEmpty() || principal <= 0L) return
        val safeLentDate = runCatching { LocalDate.parse(lentDateIso).toString() }.getOrDefault(LocalDate.now().toString())
        val safeDueDate = dueDateIso.trim().takeIf { it.isNotEmpty() }
            ?.let { runCatching { LocalDate.parse(it).toString() }.getOrDefault("") }
            .orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            val existing = if (existingId != 0L) {
                expenseDao.getLoansSnapshot().firstOrNull { it.id == existingId }
            } else {
                null
            }
            val currencyChanged = existing != null && !existing.currencyCode.equals(currency.code, ignoreCase = true)
            val repaid = if (currencyChanged) 0L else (existing?.repaidMinorUnits ?: 0L).coerceAtMost(principal)
            val settled = repaid >= principal
            expenseDao.upsertLoan(
                LoanEntity(
                    id = existingId,
                    borrowerName = cleaned,
                    principalMinorUnits = principal,
                    repaidMinorUnits = repaid,
                    currencyCode = currency.code,
                    note = note.trim(),
                    lentDateIso = safeLentDate,
                    dueDateIso = safeDueDate,
                    status = if (settled) LoanEntity.STATUS_SETTLED else LoanEntity.STATUS_ACTIVE,
                    settledDateIso = if (settled) (existing?.settledDateIso?.ifBlank { LocalDate.now().toString() } ?: LocalDate.now().toString()) else "",
                    createdAtEpochMs = existing?.createdAtEpochMs ?: System.currentTimeMillis()
                )
            )
        }
    }

    fun recordLoanRepayment(loan: LoanEntity, rawAmount: String, currency: SupportedCurrency) {
        val payment = currency.parseToMinorUnits(rawAmount) ?: return
        if (payment <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            val updatedRepaid = (loan.repaidMinorUnits + payment).coerceAtMost(loan.principalMinorUnits)
            val nowSettled = updatedRepaid >= loan.principalMinorUnits
            expenseDao.upsertLoan(
                loan.copy(
                    repaidMinorUnits = updatedRepaid,
                    status = if (nowSettled) LoanEntity.STATUS_SETTLED else LoanEntity.STATUS_ACTIVE,
                    settledDateIso = if (nowSettled) LocalDate.now().toString() else ""
                )
            )
        }
    }

    fun markLoanSettled(loan: LoanEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.upsertLoan(
                loan.copy(
                    repaidMinorUnits = loan.principalMinorUnits,
                    status = LoanEntity.STATUS_SETTLED,
                    settledDateIso = LocalDate.now().toString()
                )
            )
        }
    }

    fun writeOffLoanAsExpense(loan: LoanEntity) {
        val remaining = loan.remainingMinorUnits
        viewModelScope.launch(Dispatchers.IO) {
            if (remaining > 0L) {
                val today = LocalDate.now()
                expenseDao.insertExpense(
                    ExpenseEntity(
                        title = "Loan write-off: ${loan.borrowerName}",
                        amountMinorUnits = remaining,
                        currencyCode = loan.currencyCode,
                        category = "Other",
                        note = loan.note,
                        timestampEpochMs = System.currentTimeMillis(),
                        localDateIso = today.toString()
                    )
                )
            }
            expenseDao.upsertLoan(
                loan.copy(
                    status = LoanEntity.STATUS_SETTLED,
                    settledDateIso = LocalDate.now().toString()
                )
            )
        }
    }

    fun deleteLoan(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { expenseDao.deleteLoan(id) }
    }

    fun exportMonthPdf(monthIso: String = LocalDate.now().toString().substring(0, 7)) {
        viewModelScope.launch {
            val s = _uiState.value
            val result = pdfExporter.exportMonthlyExpensesPdf(
                userDisplayName = s.userDisplayName,
                currency = s.selectedCurrency,
                monthIso = monthIso,
                expenses = s.expenses,
                incomes = s.incomes,
                budgets = s.budgets
            )
            _uiState.update { it.copy(lastPdfExportResult = result) }
        }
    }

    fun verifyExportedPdf(uri: Uri) {
        viewModelScope.launch {
            val result = pdfExporter.verifyPdfUri(uri)
            _uiState.update { it.copy(lastPdfVerificationResult = result) }
        }
    }

    fun clearPdfExportResult() {
        _uiState.update { it.copy(lastPdfExportResult = null) }
    }

    fun clearPdfVerificationResult() {
        _uiState.update { it.copy(lastPdfVerificationResult = null) }
    }

    // --- System Toggles & Encrypted Local Backup ---

    fun toggleGrayscaleDuringFocus(enabled: Boolean) { viewModelScope.launch(Dispatchers.IO) { preferences.setGrayscaleDuringFocus(enabled) } }
    fun toggleFocusSuspendTrackedApps(enabled: Boolean) { viewModelScope.launch(Dispatchers.IO) { preferences.setFocusSuspendTrackedApps(enabled) } }
    fun toggleMindfulFriction(enabled: Boolean) { viewModelScope.launch(Dispatchers.IO) { preferences.setMindfulFrictionEnabled(enabled) } }
    fun toggleSuppressBlockedNotifications(enabled: Boolean) { viewModelScope.launch(Dispatchers.IO) { preferences.setSuppressBlockedNotifications(enabled) } }
    fun toggleBiometricLock(enabled: Boolean) { viewModelScope.launch(Dispatchers.IO) { preferences.setBiometricLockEnabled(enabled) } }
    fun dismissStarPrompt() { viewModelScope.launch(Dispatchers.IO) { preferences.dismissStarPrompt() } }
    fun confirmStarredOnGitHub() { viewModelScope.launch(Dispatchers.IO) { preferences.markStarredOnGitHub() } }

    fun exportEncryptedBackup(passphrase: String) {
        viewModelScope.launch {
            val res = backupManager.exportEncryptedBackup(passphrase)
            _uiState.update { it.copy(lastBackupResult = res) }
        }
    }

    fun importEncryptedBackup(
        rawContent: String,
        passphrase: String,
        onResult: (BackupResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = backupManager.importEncryptedBackup(rawContent, passphrase)
            _uiState.update { it.copy(lastBackupResult = res) }
            onResult(res)
        }
    }

    fun linkCloudSyncUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                appContext.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: Exception) {
                // Some providers grant temporary write permission without persistable flag
            }
            val target = backupManager.resolveDriveTarget(uri)
            preferences.setCloudSyncUri(uri.toString())
            preferences.setCloudSyncTargetMetadata(target.providerName, target.fileName)
            preferences.clearLastSyncedPayloadHash()
            preferences.recordCloudSyncError("")
        }
    }

    /**
     * One-tap immediate backup using the Keystore-stored passphrase when already linked.
     * Returns `false` via [onNeedPassphrase] if no passphrase is stored yet so the UI can ask once.
     */
    fun backupToDriveNow(
        onNeedPassphrase: () -> Unit = {},
        onResult: (BackupResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val uriStr = withContext(Dispatchers.IO) { preferences.getCloudSyncUriNow() }
            if (uriStr.isBlank()) {
                onNeedPassphrase()
                return@launch
            }
            val passphrase = withContext(Dispatchers.IO) {
                passphraseVault.decrypt(preferences.getAutoSyncPassphraseBlobNow())
            }
            if (passphrase.isNullOrBlank()) {
                onNeedPassphrase()
                return@launch
            }
            withContext(Dispatchers.IO) { preferences.setCloudSyncPending(true) }
            val res = backupManager.exportEncryptedBackupToUri(Uri.parse(uriStr), passphrase)
            if (res.succeeded) {
                withContext(Dispatchers.IO) {
                    preferences.recordCloudSyncSuccess(
                        providerName = res.providerName,
                        fileName = res.fileName,
                        payloadHash = res.payloadHash
                    )
                }
            } else {
                withContext(Dispatchers.IO) {
                    preferences.recordCloudSyncError(res.message)
                }
            }
            _uiState.update { it.copy(lastBackupResult = res) }
            onResult(res)
        }
    }

    fun syncEncryptedBackupToDrive(
        uri: Uri,
        passphrase: String,
        onResult: (BackupResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val matchesExisting = backupManager.verifyDrivePassphraseIfExisting(uri, passphrase)
            if (!matchesExisting) {
                val err = BackupResult(false, "Incorrect passphrase")
                onResult(err)
                return@launch
            }
            withContext(Dispatchers.IO) { preferences.setCloudSyncPending(true) }
            val res = backupManager.exportEncryptedBackupToUri(uri, passphrase)
            if (res.succeeded) {
                withContext(Dispatchers.IO) {
                    preferences.recordCloudSyncSuccess(
                        providerName = res.providerName,
                        fileName = res.fileName,
                        payloadHash = res.payloadHash
                    )
                    // Store passphrase securely in Android Keystore and enable instant auto-backup
                    runCatching {
                        preferences.setAutoSyncPassphraseBlob(passphraseVault.encrypt(passphrase))
                        preferences.setAutoBackupEnabled(true)
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    preferences.recordCloudSyncError(res.message)
                }
            }
            _uiState.update { it.copy(lastBackupResult = res) }
            onResult(res)
        }
    }

    fun setAutoBackupEnabled(
        enabled: Boolean,
        passphrase: String? = null,
        onResult: (BackupResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            if (!enabled) {
                withContext(Dispatchers.IO) {
                    preferences.setAutoBackupEnabled(false)
                    preferences.clearAutoSyncPassphraseBlob()
                    DriveAutoSyncScheduler.cancel(appContext)
                }
                onResult(BackupResult(true, "Auto-backup turned off"))
                return@launch
            }
            if (!passphrase.isNullOrBlank()) {
                val uriStr = withContext(Dispatchers.IO) { preferences.getCloudSyncUriNow() }
                if (uriStr.isNotBlank()) {
                    val matchesExisting = backupManager.verifyDrivePassphraseIfExisting(Uri.parse(uriStr), passphrase)
                    if (!matchesExisting) {
                        onResult(BackupResult(false, "Incorrect passphrase"))
                        return@launch
                    }
                }
                val blob = withContext(Dispatchers.IO) {
                    runCatching { passphraseVault.encrypt(passphrase) }.getOrNull()
                }
                if (blob == null) {
                    val err = BackupResult(false, "Could not save passphrase. Try again.")
                    _uiState.update { it.copy(lastBackupResult = err) }
                    onResult(err)
                    return@launch
                }
                withContext(Dispatchers.IO) { preferences.setAutoSyncPassphraseBlob(blob) }
            } else if (withContext(Dispatchers.IO) { preferences.getAutoSyncPassphraseBlobNow().isBlank() }) {
                onResult(BackupResult(false, "Enter your passphrase"))
                return@launch
            }
            withContext(Dispatchers.IO) {
                preferences.setAutoBackupEnabled(true)
                preferences.recordCloudSyncError("")
                preferences.setCloudSyncPending(true)
                DriveAutoSyncScheduler.scheduleInstantBackup(appContext, immediate = true)
            }
            val provider = _uiState.value.cloudSyncProviderName.ifBlank { "Drive" }
            val ok = BackupResult(true, "Auto-backup on for $provider")
            _uiState.update { it.copy(lastBackupResult = ok) }
            onResult(ok)
        }
    }

    fun clearBackupResult() {
        _uiState.update { it.copy(lastBackupResult = null) }
    }

    // --- Automatic Background Update Check + Manual Update Handler ---

    private fun checkAndPrefetchUpdateInBackground() {
        viewModelScope.launch {
            kotlinx.coroutines.delay(1_500L)
            if (!_uiState.value.onboardingCompleted) return@launch
            val result = try {
                updateHandler.checkForUpdates(BuildConfig.VERSION_NAME)
            } catch (_: Exception) {
                return@launch
            }
            if (result !is UpdateCheckResult.UpdateAvailable) return@launch

            val alreadyCached = updateHandler.getCachedApkFile(appContext, result.latestVersion) != null
            _uiState.update {
                it.copy(
                    updateCheckResult = result,
                    isUpdateApkReadyToInstall = alreadyCached,
                    showAutoUpdatePrompt = true
                )
            }
        }
    }

    fun dismissAutoUpdatePrompt() {
        _uiState.update { it.copy(showAutoUpdatePrompt = false) }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdates = true, updateDownloadStatus = null) }
            val result = updateHandler.checkForUpdates(BuildConfig.VERSION_NAME)
            val cachedReady = (result as? UpdateCheckResult.UpdateAvailable)?.let {
                updateHandler.getCachedApkFile(appContext, it.latestVersion) != null
            } ?: false
            _uiState.update {
                it.copy(
                    isCheckingUpdates = false,
                    updateCheckResult = result,
                    isUpdateApkReadyToInstall = cachedReady
                )
            }
        }
    }

    fun clearTransientUpdateStatus() {
        _uiState.update { state ->
            val keepResult = state.updateCheckResult as? UpdateCheckResult.UpdateAvailable
            state.copy(
                updateCheckResult = keepResult,
                updateDownloadStatus = null
            )
        }
    }

    fun downloadAndInstallUpdate() {
        val available = _uiState.value.updateCheckResult as? UpdateCheckResult.UpdateAvailable ?: return
        if (_uiState.value.updateDownloadProgress != null) return

        // If already downloaded, re-open Android installer immediately without re-downloading!
        val cached = updateHandler.getCachedApkFile(appContext, available.latestVersion)
        if (cached != null) {
            val launched = updateHandler.launchInAppInstaller(appContext, cached)
            pendingInstallApkAfterPermission = if (launched) null else cached
            _uiState.update {
                it.copy(
                    isUpdateApkReadyToInstall = true,
                    updateDownloadStatus = if (launched) "Opening installer…" else "Allow 'Install unknown apps' — install will resume automatically"
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(updateDownloadProgress = 0f, updateDownloadStatus = null) }
            when (val res = updateHandler.downloadAndVerifyApk(appContext, available) { progress ->
                _uiState.update { it.copy(updateDownloadProgress = progress) }
            }) {
                is InAppDownloadResult.ReadyToInstall -> {
                    val launched = updateHandler.launchInAppInstaller(appContext, res.apkFile)
                    pendingInstallApkAfterPermission = if (launched) null else res.apkFile
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            isUpdateApkReadyToInstall = true,
                            showAutoUpdatePrompt = if (launched) false else it.showAutoUpdatePrompt,
                            updateDownloadStatus = if (launched) "Opening installer…" else "Allow 'Install unknown apps' — install will resume automatically"
                        )
                    }
                }
                is InAppDownloadResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            updateDownloadStatus = res.reason.ifBlank { "Download failed" }
                        )
                    }
                }
            }
        }
    }

    // --- Commitment Draft & Activation ---

    fun startNewCommitmentFlow() {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "startNewCommitmentFlow")
            _uiState.update {
                it.copy(
                    isConfiguringNewCommitment = true,
                    draft = DraftCommitment(),
                    draftBlockedDomains = emptyList(),
                    draftSchedules = emptyList(),
                    draftBedtime = null,
                    draftBlockAppInstalls = false,
                    validationReport = null,
                    errorMessage = null
                )
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun addDraftBlockedDomain(domain: String) {
        val cleaned = domain.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")
        if (cleaned.isBlank() || !cleaned.contains(".")) return
        _uiState.update { state ->
            if (cleaned in state.draftBlockedDomains) state
            else state.copy(draftBlockedDomains = state.draftBlockedDomains + cleaned)
        }
    }

    fun removeDraftBlockedDomain(domain: String) {
        _uiState.update { state -> state.copy(draftBlockedDomains = state.draftBlockedDomains - domain) }
    }

    fun addDraftSchedule(window: ShieldTimeWindow) {
        _uiState.update { state ->
            if (window in state.draftSchedules) state
            else state.copy(draftSchedules = state.draftSchedules + window)
        }
    }

    fun removeDraftSchedule(window: ShieldTimeWindow) {
        _uiState.update { state -> state.copy(draftSchedules = state.draftSchedules - window) }
    }

    /** Sets (or clears, with null) the Bedtime Lock for the commitment being drafted. Invalid windows are ignored. */
    fun setDraftBedtime(config: BedtimeConfig?) {
        if (config != null && BedtimeConfig.validate(config.startMinutes, config.endMinutes) != BedtimeConfig.Validation.OK) return
        _uiState.update { state -> state.copy(draftBedtime = config) }
    }

    fun setDraftBlockAppInstalls(enabled: Boolean) {
        _uiState.update { state -> state.copy(draftBlockAppInstalls = enabled) }
    }

    fun toggleDraftApp(packageName: String) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "toggleDraftApp")
            _uiState.update { state ->
                val updated = state.draft.apps.toMutableMap()
                if (updated.containsKey(packageName)) updated.remove(packageName)
                else updated[packageName] = CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES
                state.copy(draft = state.draft.copy(apps = updated), validationReport = null, errorMessage = null)
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun updateDraftAppLimit(packageName: String, limitMinutes: Int) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "updateDraftAppLimit")
            val clamped = limitMinutes.coerceIn(CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES, CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES)
            _uiState.update { state ->
                if (!state.draft.apps.containsKey(packageName)) return@update state
                val updated = state.draft.apps.toMutableMap()
                updated[packageName] = clamped
                state.copy(draft = state.draft.copy(apps = updated), errorMessage = null)
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun updateDraftDurationDays(days: Int) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "updateDraftDurationDays")
            _uiState.update { state -> state.copy(draft = state.draft.copy(durationDays = days), errorMessage = null) }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun runPreActivationChecks() {
        viewModelScope.launch(Dispatchers.IO) {
            val storageOk = repository.verifyStorageOperational()
            val selectedPackages = _uiState.value.draft.apps.keys.sorted()
            val settingsGuardOn = isAccessibilityServiceEnabled()
            val report = policyVerifier.runPreActivationValidation(selectedPackages, storageOk, true, settingsGuardOn)
            val status = policyVerifier.getProtectionStatus(settingsGuardOn)
            _uiState.update { it.copy(validationReport = report, protectionStatus = status, errorMessage = null) }
        }
    }

    fun activateDraftCommitment() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val state = _uiState.value
                val storageOk = repository.verifyStorageOperational()
                val report = policyVerifier.runPreActivationValidation(
                    state.draft.apps.keys.sorted(), storageOk, true, isAccessibilityServiceEnabled()
                )
                _uiState.update { it.copy(validationReport = report) }

                val nowMs = System.currentTimeMillis()
                val activated = repository.activateCommitment(state.draft, report, nowMs, ZoneId.systemDefault())

                // Persist immutable blocked domains and lockdown schedules for this commitment
                if (state.draftBlockedDomains.isNotEmpty()) {
                    focusAndTodoDao.insertBlockedDomains(
                        state.draftBlockedDomains.map { BlockedDomainEntity(activated.id, it, nowMs) }
                    )
                }
                if (state.draftSchedules.isNotEmpty()) {
                    focusAndTodoDao.insertShieldSchedules(
                        state.draftSchedules.map {
                            ShieldScheduleEntity(
                                commitmentId = activated.id,
                                label = it.label,
                                startHour = it.startHour,
                                startMinute = it.startMinute,
                                endHour = it.endHour,
                                endMinute = it.endMinute
                            )
                        }
                    )
                }

                // Bedtime Lock & Install Lock are stored once against this commitment's id and never edited.
                preferences.setBedtimeConfig(activated.id, state.draftBedtime)
                preferences.setInstallLockEnabled(activated.id, state.draftBlockAppInstalls)
                bedtimeLockController.invalidateCache()

                enforcementCoordinator.applyActivationProtections(activated, nowMs)
                ForegroundMonitorService.start(appContext)
                scheduler.schedulePeriodicReconciliation()
                scheduler.scheduleNextMidnightReset(nowMs, activated.timezoneId)
                enforcementCoordinator.reconcile()
                org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)

                val bedtimeAfter = try { bedtimeLockController.currentStatus() } catch (_: Exception) { null }
                _uiState.update {
                    it.copy(
                        isConfiguringNewCommitment = false,
                        errorMessage = null,
                        bedtimeStatus = bedtimeAfter,
                        draftBedtime = null,
                        draftBlockAppInstalls = false,
                        protectionStatus = policyVerifier.getProtectionStatus(isAccessibilityServiceEnabled())
                    )
                }
            } catch (e: CommitmentException) {
                _uiState.update { it.copy(errorMessage = e.message) }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Activation failed: ${e.message}") }
            }
        }
    }

    fun addAppsToActiveCommitment(appLimits: Map<String, Int>, durationDays: Int) {
        if (appLimits.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val nowMs = System.currentTimeMillis()
                repository.addAppsToActiveCommitment(
                    appLimits = appLimits,
                    durationDays = durationDays,
                    nowWallClockMs = nowMs
                )
                if (policyController.isDeviceOwner()) {
                    appLimits.keys.forEach { pkg ->
                        policyController.setPackageUninstallBlocked(pkg, true)
                    }
                }
                usageStatsTracker.reconcileUsageAndEnforce()
                org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
                _uiState.update { it.copy(errorMessage = null) }
            } catch (e: CommitmentException) {
                _uiState.update { it.copy(errorMessage = e.message) }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Could not add apps: ${e.message}") }
            }
        }
    }

    fun addBlockedDomainToActiveCommitment(rawDomain: String) {
        val cleaned = rawDomain.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
        if (cleaned.length < 3 || !cleaned.contains('.')) return
        viewModelScope.launch(Dispatchers.IO) {
            val active = _uiState.value.activeCommitment ?: return@launch
            if (_uiState.value.activeBlockedDomains.any { it.equals(cleaned, ignoreCase = true) }) return@launch
            focusAndTodoDao.insertBlockedDomains(
                listOf(BlockedDomainEntity(active.id, cleaned, System.currentTimeMillis()))
            )
            // Re-run coordinator reconcile so DO URLBlocklist dynamically merges manual domains + locked companion web domains.
            enforcementCoordinator.reconcile()
            org.commitmentblocker.widget.NerdWidgetProvider.refreshAll(appContext)
        }
    }

    /**
     * Stricter-only mid-commitment addition: allows turning on Bedtime Lock for an active
     * commitment that does not yet have one. Once set, it cannot be changed or removed until expiration.
     */
    fun addBedtimeToActiveCommitment(config: BedtimeConfig) {
        if (BedtimeConfig.validate(config.startMinutes, config.endMinutes) != BedtimeConfig.Validation.OK) return
        viewModelScope.launch(Dispatchers.IO) {
            val active = _uiState.value.activeCommitment ?: return@launch
            if (preferences.getBedtimeConfig(active.id) != null) return@launch
            preferences.setBedtimeConfig(active.id, config)
            bedtimeLockController.invalidateCache()
            val updatedBedtime = try { bedtimeLockController.currentStatus() } catch (_: Exception) { null }
            _uiState.update { it.copy(bedtimeStatus = updatedBedtime) }
        }
    }

    fun resolveLabel(packageName: String): String =
        _uiState.value.appLabels[packageName] ?: appDiscovery.getAppLabel(packageName)

    private fun readSystemGrayscaleState(): Boolean {
        return try {
            val cr = appContext.contentResolver
            val daltonizerEnabled = Settings.Secure.getInt(cr, "accessibility_display_daltonizer_enabled", 0) == 1
            val daltonizerMode = Settings.Secure.getInt(cr, "accessibility_display_daltonizer", -1)
            val samsungGrayscale = Settings.System.getInt(cr, "greyscale_mode", 0) == 1
            (daltonizerEnabled && daltonizerMode == 0) || samsungGrayscale
        } catch (_: Exception) {
            false
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val masterEnabled = try {
            Settings.Secure.getInt(appContext.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }
        if (!masterEnabled) return false
        val enabledServices = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { raw ->
            ComponentName.unflattenFromString(raw.trim())?.packageName == appContext.packageName
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            appContext.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabledListeners.split(':').any { raw ->
            ComponentName.unflattenFromString(raw.trim())?.packageName == appContext.packageName
        }
    }
}
