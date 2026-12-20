package org.commitmentblocker.ui

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisEngine
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentConstraints
import org.commitmentblocker.commitment.CommitmentEngine
import org.commitmentblocker.commitment.CommitmentException
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.ValidationReport
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.focus.DndController
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.EnforcementAuditEntity
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.commitmentblocker.scheduler.CommitmentScheduler
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.security.PolicyVerifier
import org.commitmentblocker.update.UpdateCheckResult
import org.commitmentblocker.update.UpdateHandler
import org.commitmentblocker.usage.ForegroundMonitorService
import org.commitmentblocker.usage.InstalledAppDiscovery
import org.commitmentblocker.usage.InstalledAppInfo
import org.commitmentblocker.usage.UsageStatsTracker
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class ActiveFocusState(
    val isRunning: Boolean = false,
    val mode: String = "Timer",
    val plannedMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val elapsedStopwatchSeconds: Int = 0,
    val linkedTaskId: Long? = null,
    val linkedTaskTitle: String = "Deep Focus",
    val linkedCategory: String = "",
    val dndActive: Boolean = false,
    val startedAtEpochMs: Long = 0L
) {
    val progress: Float
        get() {
            if (mode == "Stopwatch") return ((elapsedStopwatchSeconds % 60) / 60f)
            val total = (plannedMinutes * 60).coerceAtLeast(1)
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
    val adaptiveReport: AdaptiveAnalysisReport? = null,
    val auditEvents: List<EnforcementAuditEntity> = emptyList(),
    val protectionStatus: DeviceProtectionStatus? = null,
    val hasDndPermission: Boolean = false,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appLabels: Map<String, String> = emptyMap(),
    val draft: DraftCommitment = DraftCommitment(),
    val validationReport: ValidationReport? = null,
    val trustedNowEpochMs: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val isConfiguringNewCommitment: Boolean = false,
    // Expenses (6 currencies, TZS default)
    val selectedCurrency: SupportedCurrency = SupportedCurrency.DEFAULT,
    val expenses: List<ExpenseEntity> = emptyList(),
    // Focus + To-Do + DND
    val tasks: List<TodoTaskEntity> = emptyList(),
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val focusState: ActiveFocusState = ActiveFocusState(),
    // Opt-in Update Handler
    val isCheckingUpdates: Boolean = false,
    val updateCheckResult: UpdateCheckResult? = null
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
    private val dndController: DndController,
    private val updateHandler: UpdateHandler,
    private val engine: CommitmentEngine,
    private val policyVerifier: PolicyVerifier,
    private val enforcementCoordinator: EnforcementCoordinator,
    private val usageStatsTracker: UsageStatsTracker,
    private val appDiscovery: InstalledAppDiscovery,
    private val scheduler: CommitmentScheduler,
    private val dailyResetEvaluator: DailyResetEvaluator
) : ViewModel() {

    private val analyticsEngine = AdaptiveAnalysisEngine()
    private val _uiState = MutableStateFlow(CommitmentUiState())
    val uiState: StateFlow<CommitmentUiState> = _uiState.asStateFlow()

    private var focusTimerJob: Job? = null

    init {
        observePreferences()
        observeExpensesAndFocus()
        refreshSystemState()
        observeCommitmentState()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferences.onboardingCompleted.collectLatest { done ->
                _uiState.update { it.copy(onboardingCompleted = done) }
            }
        }
        viewModelScope.launch {
            preferences.userDisplayName.collectLatest { name ->
                _uiState.update { it.copy(userDisplayName = name) }
            }
        }
        viewModelScope.launch {
            preferences.defaultCurrencyCode.collectLatest { code ->
                _uiState.update { it.copy(selectedCurrency = SupportedCurrency.fromCode(code)) }
            }
        }
    }

    private fun observeExpensesAndFocus() {
        viewModelScope.launch {
            expenseDao.observeAllExpenses().collectLatest { list ->
                _uiState.update { it.copy(expenses = list) }
            }
        }
        viewModelScope.launch {
            focusAndTodoDao.observeAllTasks().collectLatest { list ->
                _uiState.update { it.copy(tasks = list) }
            }
        }
        viewModelScope.launch {
            focusAndTodoDao.observeFocusSessions().collectLatest { list ->
                _uiState.update { it.copy(focusSessions = list) }
            }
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
                        isConfiguringNewCommitment = if (commitment?.status == CommitmentStatus.ACTIVE) {
                            false
                        } else {
                            it.isConfiguringNewCommitment
                        }
                    )
                }

                if (commitment != null) {
                    observeCommitmentDetails(commitment, trustedNow)
                }
            }
        }

        viewModelScope.launch {
            repository.observeRecentAuditEvents(40).collectLatest { events ->
                _uiState.update { it.copy(auditEvents = events) }
            }
        }
    }

    private fun observeCommitmentDetails(commitment: Commitment, trustedNow: Long) {
        val todayIso = dailyResetEvaluator.currentLocalDate(trustedNow, commitment.timezoneId).toString()

        viewModelScope.launch {
            repository.observeDailyUsageForDate(commitment.id, todayIso).collectLatest { usageList ->
                _uiState.update { it.copy(todayUsage = usageList) }
            }
        }

        viewModelScope.launch {
            repository.observeAllDailyUsage(commitment.id).collectLatest { allUsage ->
                val sessions = withContext(Dispatchers.IO) {
                    repository.getUsageSessions(commitment.id).map { s ->
                        UsageSessionSummary(
                            packageName = s.packageName,
                            localDateIso = s.localDateIso,
                            hourOfDay = s.hourOfDay,
                            durationMillis = s.durationMillis
                        )
                    }
                }
                val report = analyticsEngine.analyze(
                    commitment = commitment,
                    dailyRecords = allUsage,
                    sessions = sessions,
                    trustedNowEpochMs = _uiState.value.trustedNowEpochMs
                )
                _uiState.update {
                    it.copy(
                        historicalUsage = allUsage,
                        adaptiveReport = report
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

    fun refreshSystemState() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = appDiscovery.discoverApplications(includeIneligible = false)
            val labels = apps.associate { it.packageName to it.displayName }
            val accessibilityEnabled = isAccessibilityServiceEnabled()
            val status = policyVerifier.getProtectionStatus(accessibilityEnabled)
            val dndGranted = dndController.hasDndPermission()

            val outcome = enforcementCoordinator.reconcile()
            if (outcome.commitmentStatus == CommitmentStatus.ACTIVE) {
                usageStatsTracker.reconcileUsageAndEnforce()
            }

            _uiState.update { state ->
                state.copy(
                    installedApps = apps,
                    appLabels = state.appLabels + labels,
                    protectionStatus = status,
                    hasDndPermission = dndGranted,
                    trustedNowEpochMs = outcome.trustedNowEpochMs
                )
            }
        }
    }

    // --- Focus Mode + To-Do + Automatic DND ---

    fun setFocusMode(mode: String) {
        if (_uiState.value.focusState.isRunning) return
        val defaultMins = when (mode) {
            "Pomodoro" -> 25
            "Stopwatch" -> 0
            else -> _uiState.value.focusState.plannedMinutes.coerceAtLeast(5)
        }
        _uiState.update {
            it.copy(
                focusState = it.focusState.copy(
                    mode = mode,
                    plannedMinutes = if (mode == "Stopwatch") it.focusState.plannedMinutes else defaultMins,
                    remainingSeconds = defaultMins * 60,
                    elapsedStopwatchSeconds = 0
                )
            )
        }
    }

    fun setFocusSessionTitle(title: String) {
        if (_uiState.value.focusState.isRunning) return
        _uiState.update {
            it.copy(focusState = it.focusState.copy(linkedTaskTitle = title.ifBlank { "Deep Focus" }))
        }
    }

    fun setFocusDurationMinutes(minutes: Int) {
        if (_uiState.value.focusState.isRunning) return
        val clamped = minutes.coerceIn(5, 180)
        _uiState.update {
            it.copy(
                focusState = it.focusState.copy(
                    plannedMinutes = clamped,
                    remainingSeconds = clamped * 60
                )
            )
        }
    }

    fun linkFocusTask(task: TodoTaskEntity?) {
        if (_uiState.value.focusState.isRunning) return
        _uiState.update {
            it.copy(
                focusState = it.focusState.copy(
                    linkedTaskId = task?.id,
                    linkedTaskTitle = task?.title ?: "Deep Focus",
                    linkedCategory = task?.category ?: "",
                    plannedMinutes = task?.estimatedMinutes ?: it.focusState.plannedMinutes,
                    remainingSeconds = (task?.estimatedMinutes ?: it.focusState.plannedMinutes) * 60
                )
            )
        }
    }

    fun startFocusSession() {
        val current = _uiState.value.focusState
        if (current.isRunning) return

        val dndEnabled = dndController.enableFocusDnd()
        val nowMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                hasDndPermission = dndController.hasDndPermission(),
                focusState = current.copy(
                    isRunning = true,
                    remainingSeconds = current.plannedMinutes * 60,
                    elapsedStopwatchSeconds = 0,
                    dndActive = dndEnabled,
                    startedAtEpochMs = nowMs
                )
            )
        }

        focusTimerJob?.cancel()
        focusTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val stateNow = _uiState.value.focusState
                if (stateNow.mode == "Stopwatch") {
                    _uiState.update {
                        it.copy(focusState = it.focusState.copy(elapsedStopwatchSeconds = stateNow.elapsedStopwatchSeconds + 1))
                    }
                } else {
                    val nextRemaining = (stateNow.remainingSeconds - 1).coerceAtLeast(0)
                    if (nextRemaining == 0) {
                        finishFocusSession(completedFully = true)
                        break
                    } else {
                        _uiState.update {
                            it.copy(focusState = it.focusState.copy(remainingSeconds = nextRemaining))
                        }
                    }
                }
            }
        }
    }

    fun stopFocusSession() {
        if (!_uiState.value.focusState.isRunning) return
        finishFocusSession(completedFully = false)
    }

    private fun finishFocusSession(completedFully: Boolean) {
        focusTimerJob?.cancel()
        focusTimerJob = null
        val snapshot = _uiState.value.focusState
        dndController.restorePreviousDndState()

        val endedMs = System.currentTimeMillis()
        val elapsedMillis = (endedMs - snapshot.startedAtEpochMs).coerceAtLeast(0L)

        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.insertFocusSession(
                FocusSessionEntity(
                    taskId = snapshot.linkedTaskId,
                    taskTitle = snapshot.linkedTaskTitle,
                    category = snapshot.linkedCategory,
                    plannedMinutes = snapshot.plannedMinutes,
                    completedMillis = elapsedMillis,
                    dndEnabled = snapshot.dndActive,
                    completedFully = completedFully,
                    startedAtEpochMs = snapshot.startedAtEpochMs,
                    endedAtEpochMs = endedMs,
                    localDateIso = LocalDate.now().toString()
                )
            )
            if (completedFully && snapshot.linkedTaskId != null) {
                focusAndTodoDao.setTaskCompleted(snapshot.linkedTaskId, true, endedMs)
            }
        }

        _uiState.update {
            it.copy(
                focusState = snapshot.copy(
                    isRunning = false,
                    dndActive = false,
                    remainingSeconds = snapshot.plannedMinutes * 60
                )
            )
        }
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
            focusAndTodoDao.setTaskCompleted(
                id = task.id,
                completed = nextDone,
                completedAtEpochMs = if (nextDone) System.currentTimeMillis() else null
            )
        }
    }

    fun deleteTodoTask(taskId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            focusAndTodoDao.deleteTask(taskId)
        }
    }

    fun openDndSettingsIntent() = dndController.createDndSettingsIntent()

    // --- Expenses (6 currencies, TZS default) ---

    fun selectCurrency(currency: SupportedCurrency) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences.setDefaultCurrencyCode(currency.code)
        }
    }

    fun addExpense(title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String) {
        val cleanedTitle = title.trim()
        val minorUnits = currency.parseToMinorUnits(rawAmount) ?: return
        if (cleanedTitle.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.insertExpense(
                ExpenseEntity(
                    title = cleanedTitle,
                    amountMinorUnits = minorUnits,
                    currencyCode = currency.code,
                    category = category,
                    note = note.trim(),
                    timestampEpochMs = System.currentTimeMillis(),
                    localDateIso = LocalDate.now().toString()
                )
            )
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            expenseDao.deleteExpense(id)
        }
    }

    // --- Opt-in Update Handler ---

    fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdates = true) }
            val result = updateHandler.checkForUpdates(BuildConfig.VERSION_NAME)
            _uiState.update {
                it.copy(
                    isCheckingUpdates = false,
                    updateCheckResult = result
                )
            }
        }
    }

    // --- Commitment Draft & Activation (Immutable once ACTIVE) ---

    fun startNewCommitmentFlow() {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "startNewCommitmentFlow")
            _uiState.update {
                it.copy(
                    isConfiguringNewCommitment = true,
                    draft = DraftCommitment(),
                    validationReport = null,
                    errorMessage = null
                )
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun toggleDraftApp(packageName: String) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "toggleDraftApp")
            _uiState.update { state ->
                val updated = state.draft.apps.toMutableMap()
                if (updated.containsKey(packageName)) {
                    updated.remove(packageName)
                } else {
                    updated[packageName] = CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES
                }
                state.copy(
                    draft = state.draft.copy(apps = updated),
                    validationReport = null,
                    errorMessage = null
                )
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun updateDraftAppLimit(packageName: String, limitMinutes: Int) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "updateDraftAppLimit")
            val clamped = limitMinutes.coerceIn(
                CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES,
                CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES
            )
            _uiState.update { state ->
                if (!state.draft.apps.containsKey(packageName)) return@update state
                val updated = state.draft.apps.toMutableMap()
                updated[packageName] = clamped
                state.copy(
                    draft = state.draft.copy(apps = updated),
                    errorMessage = null
                )
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun updateDraftDurationDays(days: Int) {
        try {
            engine.requireMutableForDraftEdit(_uiState.value.activeCommitment, "updateDraftDurationDays")
            _uiState.update { state ->
                state.copy(
                    draft = state.draft.copy(durationDays = days),
                    errorMessage = null
                )
            }
        } catch (e: CommitmentException) {
            _uiState.update { it.copy(errorMessage = e.message) }
        }
    }

    fun runPreActivationChecks() {
        viewModelScope.launch(Dispatchers.IO) {
            val storageOk = repository.verifyStorageOperational()
            val selectedPackages = _uiState.value.draft.apps.keys.sorted()
            val report = policyVerifier.runPreActivationValidation(
                selectedPackages = selectedPackages,
                storageOperational = storageOk,
                rebootRecoveryConfigured = true
            )
            val status = policyVerifier.getProtectionStatus(isAccessibilityServiceEnabled())
            _uiState.update {
                it.copy(
                    validationReport = report,
                    protectionStatus = status,
                    errorMessage = null
                )
            }
        }
    }

    fun activateDraftCommitment() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val draft = _uiState.value.draft
                val storageOk = repository.verifyStorageOperational()
                val report = policyVerifier.runPreActivationValidation(
                    selectedPackages = draft.apps.keys.sorted(),
                    storageOperational = storageOk,
                    rebootRecoveryConfigured = true
                )
                _uiState.update { it.copy(validationReport = report) }

                val nowMs = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val activated = repository.activateCommitment(
                    draft = draft,
                    validationReport = report,
                    nowWallClockMs = nowMs,
                    zoneId = zone
                )

                val selfProtected = enforcementCoordinator.applyActivationProtections(activated, nowMs)
                if (!selfProtected) {
                    _uiState.update {
                        it.copy(errorMessage = "DevicePolicyManager did not confirm self-uninstall protection.")
                    }
                }

                ForegroundMonitorService.start(appContext)
                scheduler.schedulePeriodicReconciliation()
                scheduler.scheduleNextMidnightReset(nowMs, activated.timezoneId)
                enforcementCoordinator.reconcile()

                _uiState.update {
                    it.copy(
                        isConfiguringNewCommitment = false,
                        errorMessage = null,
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

    fun resolveLabel(packageName: String): String =
        _uiState.value.appLabels[packageName] ?: appDiscovery.getAppLabel(packageName)

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.contains(appContext.packageName, ignoreCase = true)
    }

    override fun onCleared() {
        if (_uiState.value.focusState.isRunning) {
            dndController.restorePreviousDndState()
        }
        super.onCleared()
    }
}
