package org.commitmentblocker

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.core.app.ActivityCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dagger.hilt.android.AndroidEntryPoint
import org.commitmentblocker.focus.FocusTimerService
import org.commitmentblocker.ui.ActiveCommitmentDashboard
import org.commitmentblocker.ui.AppSelectionScreen
import org.commitmentblocker.ui.DurationConfigScreen
import org.commitmentblocker.ui.ExpensesScreen
import org.commitmentblocker.ui.ExpirationScreen
import org.commitmentblocker.ui.FocusAndTodoScreen
import org.commitmentblocker.ui.LimitConfigScreen
import org.commitmentblocker.ui.MainViewModel
import org.commitmentblocker.ui.ProtectionActions
import org.commitmentblocker.ui.ProtectionStatusScreen
import org.commitmentblocker.ui.ReviewAndConfirmScreen
import org.commitmentblocker.ui.UsageReportsScreen
import org.commitmentblocker.ui.WelcomeAndOnboardingFlow
import org.commitmentblocker.ui.components.DockIconKind
import org.commitmentblocker.ui.components.GlassTabItem
import org.commitmentblocker.ui.components.LiquidGlassBottomDock
import org.commitmentblocker.ui.components.LocalScrollingContentBackdrop
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var quickExpenseLaunchTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_QUICK_EXPENSE, false) == true) {
            quickExpenseLaunchTrigger++
            intent.removeExtra(EXTRA_OPEN_QUICK_EXPENSE)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    NerdAppRoot(
                        quickExpenseTrigger = quickExpenseLaunchTrigger
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_QUICK_EXPENSE, false)) {
            quickExpenseLaunchTrigger++
            intent.removeExtra(EXTRA_OPEN_QUICK_EXPENSE)
        }
    }

    companion object {
        const val EXTRA_OPEN_QUICK_EXPENSE = "extra_open_quick_expense"
    }
}

private enum class NerdTab(val label: String, val icon: ImageVector, val animatedKind: DockIconKind) {
    SHIELD("Shield", Icons.Default.Shield, DockIconKind.SHIELD),
    FOCUS("Focus", Icons.Default.Timer, DockIconKind.FOCUS),
    EXPENSES("Expenses", Icons.Default.AccountBalanceWallet, DockIconKind.EXPENSES),
    INSIGHTS("Insights", Icons.Default.Insights, DockIconKind.INSIGHTS),
    SYSTEM("System", Icons.Default.Tune, DockIconKind.SYSTEM)
}

@Composable
private fun NerdAppRoot(
    quickExpenseTrigger: Int = 0,
    viewModel: MainViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabBackStack = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf(0) }
    var setupStep by rememberSaveable { mutableIntStateOf(0) }
    var expensesUnlocked by remember { mutableStateOf(false) }
    var pendingQuickExpenseDialog by remember { mutableStateOf(false) }
    var hasRequestedNotificationsOnce by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(quickExpenseTrigger) {
        if (quickExpenseTrigger > 0) {
            tabBackStack.remove(2)
            tabBackStack.add(2)
            selectedTab = 2
            pendingQuickExpenseDialog = true
        }
    }

    fun navigateToTab(tab: Int) {
        if (tab == selectedTab) return
        tabBackStack.remove(tab)
        tabBackStack.add(tab)
        selectedTab = tab
    }

    // Proper backstack: step back through Shield setup -> pop previous tabs -> exit only at root
    BackHandler(enabled = (selectedTab == 0 && setupStep > 0) || tabBackStack.size > 1) {
        when {
            selectedTab == 0 && setupStep > 0 -> setupStep -= 1
            tabBackStack.size > 1 -> {
                tabBackStack.removeAt(tabBackStack.lastIndex)
                selectedTab = tabBackStack.last()
            }
        }
    }

    val unlockExpensesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            expensesUnlocked = true
        }
    }

    val verifyPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.verifyExportedPdf(uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        hasRequestedNotificationsOnce = true
        viewModel.refreshSystemState()
        viewModel.runPreActivationChecks()
    }

    LaunchedEffect(state.onboardingCompleted) {
        if (state.onboardingCompleted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted && !hasRequestedNotificationsOnce) {
                hasRequestedNotificationsOnce = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Automatically refresh Usage Access, DND, midnight rollover, and re-attach Focus FGS if hydrated
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemState()
        if (state.focusState.isRunning) {
            FocusTimerService.recoverIfNeeded(context)
        }
    }

    // Re-lock Expenses immediately when leaving Nerd or switching away from the Expenses tab
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        expensesUnlocked = false
    }
    LaunchedEffect(selectedTab) {
        if (selectedTab != 2) {
            expensesUnlocked = false
            pendingQuickExpenseDialog = false
        }
    }

    if (state.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = NerdPalette.LimeAccent)
        }
        return
    }

    if (!state.onboardingCompleted) {
        WelcomeAndOnboardingFlow(
            protectionStatus = state.protectionStatus,
            hasDndPermission = state.hasDndPermission,
            onOpenDndSettings = { context.startActivity(viewModel.openDndSettingsIntent()) },
            onRefreshPermissions = viewModel::refreshSystemState,
            onCompleteOnboarding = viewModel::completeOnboarding
        )
        return
    }

    val scrollingContentBackdrop = rememberLayerBackdrop()
    val dockTabs = remember {
        NerdTab.entries.map { GlassTabItem(label = it.label, icon = it.icon, animatedKind = it.animatedKind) }
    }

    CompositionLocalProvider(LocalScrollingContentBackdrop provides scrollingContentBackdrop) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(scrollingContentBackdrop)
            ) {
                when (selectedTab) {
            0 -> {
                val active = state.activeCommitment
                val expired = state.expiredCommitment
                when {
                    active != null -> {
                        ActiveCommitmentDashboard(
                            userDisplayName = state.userDisplayName,
                            commitment = active,
                            todayUsage = state.todayUsage,
                            blockedDomains = state.activeBlockedDomains,
                            schedules = state.activeSchedules,
                            protectionStatus = state.protectionStatus,
                            bedtimeStatus = state.bedtimeStatus,
                            trustedNowEpochMs = state.trustedNowEpochMs,
                            errorMessage = state.errorMessage,
                            installedApps = state.installedApps,
                            resolveLabel = viewModel::resolveLabel,
                            onAddAppsToActive = viewModel::addAppsToActiveCommitment,
                            onAddBlockedDomainToActive = viewModel::addBlockedDomainToActiveCommitment,
                            onAddBedtimeToActive = viewModel::addBedtimeToActiveCommitment
                        )
                    }
                    expired != null && !state.isConfiguringNewCommitment -> {
                        ExpirationScreen(
                            expiredCommitment = expired,
                            adaptiveReport = state.adaptiveReport,
                            resolveLabel = viewModel::resolveLabel,
                            onStartNewCommitment = {
                                setupStep = 0
                                viewModel.startNewCommitmentFlow()
                            }
                        )
                    }
                    else -> {
                        when (setupStep) {
                            0 -> AppSelectionScreen(
                                installedApps = state.installedApps,
                                selectedPackages = state.draft.apps.keys,
                                onToggleApp = viewModel::toggleDraftApp,
                                onContinue = { setupStep = 1 }
                            )
                            1 -> LimitConfigScreen(
                                draft = state.draft,
                                resolveLabel = viewModel::resolveLabel,
                                onUpdateLimit = viewModel::updateDraftAppLimit,
                                onBack = { setupStep = 0 },
                                onContinue = { setupStep = 2 }
                            )
                            2 -> DurationConfigScreen(
                                durationDays = state.draft.durationDays,
                                blockedDomains = state.draftBlockedDomains,
                                schedules = state.draftSchedules,
                                bedtime = state.draftBedtime,
                                blockAppInstalls = state.draftBlockAppInstalls,
                                onUpdateDuration = viewModel::updateDraftDurationDays,
                                onAddBlockedDomain = viewModel::addDraftBlockedDomain,
                                onRemoveBlockedDomain = viewModel::removeDraftBlockedDomain,
                                onAddSchedule = viewModel::addDraftSchedule,
                                onRemoveSchedule = viewModel::removeDraftSchedule,
                                onSetBedtime = viewModel::setDraftBedtime,
                                onSetBlockAppInstalls = viewModel::setDraftBlockAppInstalls,
                                onBack = { setupStep = 1 },
                                onContinue = { setupStep = 3 }
                            )
                            else -> ReviewAndConfirmScreen(
                                draft = state.draft,
                                validationReport = state.validationReport,
                                errorMessage = state.errorMessage,
                                resolveLabel = viewModel::resolveLabel,
                                onRunChecks = viewModel::runPreActivationChecks,
                                onActivate = viewModel::activateDraftCommitment,
                                onBack = { setupStep = 2 },
                                blockedDomains = state.draftBlockedDomains,
                                schedules = state.draftSchedules,
                                bedtime = state.draftBedtime,
                                blockAppInstalls = state.draftBlockAppInstalls,
                                onEnableUsageAccess = {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Exception) {
                                    }
                                },
                                onEnableDeviceAdmin = { ProtectionActions.requestDeviceAdmin(context) },
                                onEnableSettingsGuard = { ProtectionActions.openAccessibilitySettings(context) },
                                onEnableDnd = {
                                    try {
                                        context.startActivity(viewModel.openDndSettingsIntent())
                                    } catch (_: Exception) {
                                    }
                                },
                                onEnableNotifications = {
                                    val activity = context as? Activity
                                    val needsRuntimePrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) != PackageManager.PERMISSION_GRANTED &&
                                        (
                                            !hasRequestedNotificationsOnce ||
                                                (
                                                    activity != null &&
                                                        ActivityCompat.shouldShowRequestPermissionRationale(
                                                            activity,
                                                            Manifest.permission.POST_NOTIFICATIONS
                                                        )
                                                    )
                                            )
                                    if (needsRuntimePrompt) {
                                        hasRequestedNotificationsOnce = true
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            1 -> FocusAndTodoScreen(
                focusState = state.focusState,
                tasks = state.tasks,
                habits = state.habits,
                habitLogs = state.habitLogs,
                timetableEntries = state.timetableEntries,
                hasDndPermission = state.hasDndPermission,
                isSystemDndActive = state.isSystemDndActive,
                breathArrivalEnabled = state.breathArrivalEnabled,
                currentDate = state.currentDate,
                onToggleBreathArrival = viewModel::toggleBreathArrival,
                onSelectMode = viewModel::setFocusMode,
                onEditTitle = viewModel::setFocusSessionTitle,
                onSelectDuration = viewModel::setFocusDurationMinutes,
                onSelectPomodoroBreaks = viewModel::setPomodoroBreakLengths,
                onLinkTask = viewModel::linkFocusTask,
                onStartFocus = viewModel::startFocusSession,
                onPauseFocus = viewModel::pauseFocusSession,
                onResumeFocus = viewModel::resumeFocusSession,
                onExtendFiveMinutes = viewModel::extendFocusFiveMinutes,
                onStopFocus = viewModel::stopFocusSession,
                onSkipBreak = viewModel::skipPomodoroBreak,
                onSaveFocusCompletionFeedback = viewModel::saveFocusCompletionFeedback,
                onDismissFocusCompletionSummary = viewModel::dismissFocusCompletionSummary,
                onContinueFocusTenMinutes = viewModel::continueFocusTenMinutes,
                onOpenDndSettings = { context.startActivity(viewModel.openDndSettingsIntent()) },
                onAddTask = viewModel::addTodoTask,
                onToggleTask = viewModel::toggleTodoTask,
                onDeleteTask = viewModel::deleteTodoTask,
                onSaveHabit = viewModel::saveHabit,
                onToggleHabit = viewModel::toggleHabitToday,
                onIncrementHabitCount = viewModel::incrementHabitCountToday,
                onStartHabitFocus = viewModel::startTimedHabitFocus,
                onDeleteHabit = viewModel::deleteHabit,
                onSaveTimetableEntry = viewModel::saveTimetableEntry,
                onImportTimetableEntries = viewModel::importTimetableEntries,
                onDeleteTimetableEntry = viewModel::deleteTimetableEntry,
                onClearAllTimetableEntries = viewModel::clearAllTimetableEntries,
                onStartTimetableFocus = viewModel::startTimetablePrepFocus,
                onEnableClassDnd = viewModel::enableDndForTimetableClass,
                onRefreshDndState = viewModel::refreshDndState
            )

            2 -> {
                if (state.biometricLockEnabled && !expensesUnlocked) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Expenses locked", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(12.dp))
                            org.commitmentblocker.ui.components.GlassPillButton(
                                text = "Unlock with device PIN / Biometric",
                                accent = true,
                                onClick = {
                                    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                                    @Suppress("DEPRECATION")
                                    val intent = km.createConfirmDeviceCredentialIntent("Unlock Nerd Expenses", "Confirm your device PIN or biometric")
                                    if (intent != null) unlockExpensesLauncher.launch(intent)
                                    else expensesUnlocked = true
                                }
                            )
                        }
                    }
                } else {
                    ExpensesScreen(
                        selectedCurrency = state.selectedCurrency,
                        expenses = state.expenses,
                        budgets = state.budgets,
                        incomes = state.incomes,
                        recurringExpenses = state.recurringExpenses,
                        loans = state.loans,
                        today = state.currentDate,
                        lastPdfExportResult = state.lastPdfExportResult,
                        lastPdfVerificationResult = state.lastPdfVerificationResult,
                        openQuickAddOnLaunch = pendingQuickExpenseDialog,
                        onQuickAddConsumed = { pendingQuickExpenseDialog = false },
                        onSelectCurrency = viewModel::selectCurrency,
                        onAddExpense = viewModel::addExpense,
                        onUpdateExpense = viewModel::updateExpense,
                        onDeleteExpense = viewModel::deleteExpense,
                        onAddIncome = viewModel::addIncome,
                        onDeleteIncome = viewModel::deleteIncome,
                        onSetMonthlyBudget = viewModel::setMonthlyBudget,
                        onDeleteMonthlyBudget = viewModel::deleteMonthlyBudget,
                        onSaveSubscription = viewModel::upsertSubscription,
                        onDeleteRecurringExpense = viewModel::deleteRecurringExpense,
                        onSaveLoan = viewModel::upsertLoan,
                        onRecordLoanRepayment = viewModel::recordLoanRepayment,
                        onMarkLoanSettled = viewModel::markLoanSettled,
                        onWriteOffLoanAsExpense = viewModel::writeOffLoanAsExpense,
                        onDeleteLoan = viewModel::deleteLoan,
                        onExportPdf = viewModel::exportMonthPdf,
                        onClearPdfExportResult = viewModel::clearPdfExportResult,
                        onVerifyPdf = { verifyPdfLauncher.launch(arrayOf("application/pdf")) },
                        onDismissPdfVerification = viewModel::clearPdfVerificationResult
                    )
                }
            }

            3 -> UsageReportsScreen(
                commitment = state.latestCommitment,
                todayUsage = state.todayUsage,
                historicalUsage = state.historicalUsage,
                usageSessions = state.usageSessions,
                focusSessions = state.focusSessions,
                habits = state.habits,
                habitLogs = state.habitLogs,
                today = state.currentDate,
                selectedCurrency = state.selectedCurrency,
                expenses = state.expenses,
                incomes = state.incomes,
                budgets = state.budgets,
                loans = state.loans,
                adaptiveReport = state.adaptiveReport,
                disciplineScore = state.disciplineScore,
                usageTrackingAvailable = state.protectionStatus?.let {
                    it.isUsageStatsGranted || it.isAccessibilityEnabled
                } == true,
                resolveLabel = viewModel::resolveLabel
            )

            4 -> ProtectionStatusScreen(
                userDisplayName = state.userDisplayName,
                onUpdateUserName = viewModel::updateUserDisplayName,
                protectionStatus = state.protectionStatus,
                hasDndPermission = state.hasDndPermission,
                grayscaleDuringFocus = state.grayscaleDuringFocus,
                isSystemGrayscaleActive = state.isSystemGrayscaleActive,
                focusSuspendTrackedApps = state.focusSuspendTrackedApps,
                mindfulFrictionEnabled = state.mindfulFrictionEnabled,
                suppressBlockedNotifications = state.suppressBlockedNotifications,
                hasNotificationListenerPermission = state.hasNotificationListenerPermission,
                trackedApps = state.activeCommitment?.apps.orEmpty().map {
                    it.packageName to viewModel.resolveLabel(it.packageName)
                },
                biometricLockEnabled = state.biometricLockEnabled,
                lastBackupResult = state.lastBackupResult,
                cloudSyncUri = state.cloudSyncUri,
                cloudSyncProviderName = state.cloudSyncProviderName,
                lastCloudSyncEpochMs = state.lastCloudSyncEpochMs,
                lastCloudSyncError = state.lastCloudSyncError,
                autoBackupEnabled = state.autoBackupEnabled,
                cloudSyncPending = state.cloudSyncPending,
                hasAutoSyncPassphrase = state.hasAutoSyncPassphrase,
                isCheckingUpdates = state.isCheckingUpdates,
                updateCheckResult = state.updateCheckResult,
                updateDownloadProgress = state.updateDownloadProgress,
                updateDownloadStatus = state.updateDownloadStatus,
                isUpdateApkReadyToInstall = state.isUpdateApkReadyToInstall,
                onToggleGrayscale = viewModel::toggleGrayscaleDuringFocus,
                onToggleFocusSuspendApps = viewModel::toggleFocusSuspendTrackedApps,
                onToggleMindfulFriction = viewModel::toggleMindfulFriction,
                onToggleSuppressBlockedNotifications = viewModel::toggleSuppressBlockedNotifications,
                onToggleBiometricLock = viewModel::toggleBiometricLock,
                onExportBackup = viewModel::exportEncryptedBackup,
                onImportBackup = { content, pass, cb -> viewModel.importEncryptedBackup(content, pass, cb) },
                onLinkCloudSyncUri = viewModel::linkCloudSyncUri,
                onBackupNow = { onNeedPass, cb -> viewModel.backupToDriveNow(onNeedPass, cb) },
                onSyncToDrive = { uri, pass, cb -> viewModel.syncEncryptedBackupToDrive(uri, pass, cb) },
                onToggleAutoBackup = { enabled, pass, cb -> viewModel.setAutoBackupEnabled(enabled, pass, cb) },
                onClearBackupResult = viewModel::clearBackupResult,
                onOpenDndSettings = { context.startActivity(viewModel.openDndSettingsIntent()) },
                onCheckForUpdates = viewModel::checkForUpdates,
                onInstallUpdateInApp = viewModel::downloadAndInstallUpdate,
                onClearUpdateStatus = viewModel::clearTransientUpdateStatus,
                onStarredOnGitHub = viewModel::confirmStarredOnGitHub
            )
            }
            }

            // Dynamic stretching iOS 26-style Liquid Glass Bottom Dock
            LiquidGlassBottomDock(
                tabs = dockTabs,
                selectedIndex = selectedTab,
                onSelectTab = { navigateToTab(it) },
                scrollingContentBackdrop = scrollingContentBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

            // Cold-start iOS-style Liquid Glass "Update available" modal showing plain-language What's New
            val availableUpdate = state.updateCheckResult as? org.commitmentblocker.update.UpdateCheckResult.UpdateAvailable
            if (state.showAutoUpdatePrompt && availableUpdate != null) {
                val isDownloading = state.updateDownloadProgress != null
                val highlights = remember(availableUpdate.latestVersion, availableUpdate.releaseNotes) {
                    org.commitmentblocker.update.UpdateHandler.formatReleaseNotesForUser(availableUpdate.releaseNotes)
                }
                val cleanVersion = "v${availableUpdate.latestVersion.removePrefix("v")}"

                org.commitmentblocker.ui.components.LiquidGlassModal(
                    title = "Update available",
                    onDismiss = {
                        if (!isDownloading) viewModel.dismissAutoUpdatePrompt()
                    },
                    confirmText = when {
                        isDownloading -> "Updating…"
                        state.isUpdateApkReadyToInstall -> "Install"
                        else -> "Update"
                    },
                    confirmEnabled = !isDownloading,
                    cancelText = if (isDownloading) null else "Not now",
                    confirmAccent = true,
                    onConfirm = {
                        viewModel.downloadAndInstallUpdate()
                    }
                ) {
                    androidx.compose.foundation.layout.Column(
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                    ) {
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(Color(0x241D9BF0))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = cleanVersion,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NerdPalette.LimeAccent
                                )
                            }
                            Text(
                                text = "What's new",
                                style = MaterialTheme.typography.titleSmall,
                                color = NerdPalette.TextPrimary
                            )
                        }

                        highlights.forEach { bullet ->
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(6.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(NerdPalette.LimeAccent)
                                )
                                Text(
                                    text = bullet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NerdPalette.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        val downloadProgress = state.updateDownloadProgress
                        val downloadStatus = state.updateDownloadStatus
                        if (downloadProgress != null) {
                            androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape),
                                color = NerdPalette.LimeAccent,
                                trackColor = Color(0x22FFFFFF),
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                            Text(
                                text = "Downloading… ${(downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        } else if (!downloadStatus.isNullOrBlank()) {
                            Text(
                                text = downloadStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                }
            }

            // "Star Nerd on GitHub" Liquid Glass modal (repeats every 30 days if dismissed; stops once starred)
            if (state.showStarPrompt && !state.showAutoUpdatePrompt) {
                org.commitmentblocker.ui.components.LiquidGlassModal(
                    title = "Enjoying Nerd?",
                    onDismiss = viewModel::dismissStarPrompt,
                    confirmText = "Star on GitHub",
                    cancelText = "Later",
                    confirmAccent = true,
                    onConfirm = {
                        viewModel.confirmStarredOnGitHub()
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/realmadede/Nerd"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                ) {
                    Text(
                        text = "Nerd's source is publicly available for noncommercial purposes under the PolyForm Noncommercial License 1.0.0. It works locally with zero ads or tracking. If it helps you stay focused, give us a star on GitHub.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }
    }
}
