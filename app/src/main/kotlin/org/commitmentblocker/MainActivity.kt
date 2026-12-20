package org.commitmentblocker

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import org.commitmentblocker.ui.ActiveCommitmentDashboard
import org.commitmentblocker.ui.AppSelectionScreen
import org.commitmentblocker.ui.DurationConfigScreen
import org.commitmentblocker.ui.ExpensesScreen
import org.commitmentblocker.ui.ExpirationScreen
import org.commitmentblocker.ui.FocusAndTodoScreen
import org.commitmentblocker.ui.LimitConfigScreen
import org.commitmentblocker.ui.MainViewModel
import org.commitmentblocker.ui.ProtectionStatusScreen
import org.commitmentblocker.ui.ReviewAndConfirmScreen
import org.commitmentblocker.ui.UsageReportsScreen
import org.commitmentblocker.ui.WelcomeAndOnboardingFlow
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    NerdAppRoot()
                }
            }
        }
    }
}

private enum class NerdTab(val label: String, val icon: ImageVector) {
    SHIELD("Shield", Icons.Default.Shield),
    FOCUS("Focus", Icons.Default.Timer),
    EXPENSES("Expenses", Icons.Default.AccountBalanceWallet),
    INSIGHTS("Insights", Icons.Default.Insights),
    SYSTEM("System", Icons.Default.Tune)
}

@Composable
private fun NerdAppRoot(
    viewModel: MainViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var setupStep by remember { mutableIntStateOf(0) }

    // Automatically refresh Usage Access, DND, and Device Owner checks whenever returning to Nerd
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemState()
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

    // Capture the live scrolling screen content so the floating Liquid Glass nav bar
    // physically refracts the actual app icons, cards, and text scrolling underneath it.
    val scrollingContentBackdrop = rememberLayerBackdrop()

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
                            protectionStatus = state.protectionStatus,
                            trustedNowEpochMs = state.trustedNowEpochMs,
                            resolveLabel = viewModel::resolveLabel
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
                                onContinue = { setupStep = 1 },
                                onRefreshApps = viewModel::refreshSystemState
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
                                onUpdateDuration = viewModel::updateDraftDurationDays,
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
                                onBack = { setupStep = 2 }
                            )
                        }
                    }
                }
            }

            1 -> FocusAndTodoScreen(
                focusState = state.focusState,
                tasks = state.tasks,
                hasDndPermission = state.hasDndPermission,
                onSelectMode = viewModel::setFocusMode,
                onEditTitle = viewModel::setFocusSessionTitle,
                onSelectDuration = viewModel::setFocusDurationMinutes,
                onLinkTask = viewModel::linkFocusTask,
                onStartFocus = viewModel::startFocusSession,
                onStopFocus = viewModel::stopFocusSession,
                onOpenDndSettings = { context.startActivity(viewModel.openDndSettingsIntent()) },
                onAddTask = viewModel::addTodoTask,
                onToggleTask = viewModel::toggleTodoTask,
                onDeleteTask = viewModel::deleteTodoTask
            )

            2 -> ExpensesScreen(
                selectedCurrency = state.selectedCurrency,
                expenses = state.expenses,
                onSelectCurrency = viewModel::selectCurrency,
                onAddExpense = viewModel::addExpense,
                onDeleteExpense = viewModel::deleteExpense
            )

            3 -> UsageReportsScreen(
                commitment = state.latestCommitment,
                historicalUsage = state.historicalUsage,
                focusSessions = state.focusSessions,
                adaptiveReport = state.adaptiveReport,
                resolveLabel = viewModel::resolveLabel
            )

            4 -> ProtectionStatusScreen(
                userDisplayName = state.userDisplayName,
                protectionStatus = state.protectionStatus,
                hasDndPermission = state.hasDndPermission,
                auditEvents = state.auditEvents,
                isCheckingUpdates = state.isCheckingUpdates,
                updateCheckResult = state.updateCheckResult,
                onOpenDndSettings = { context.startActivity(viewModel.openDndSettingsIntent()) },
                onCheckForUpdates = viewModel::checkForUpdates
            )
        }
        }

        // Floating Liquid Glass bottom navigation capsule refracting live scrolling content underneath
        LiquidGlassSurface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxWidth(),
            cornerRadius = 30.dp,
            tintColor = Color(0xFF14161E),
            tintStrength = 0.24f,
            blurRadius = 8.dp,
            refractionHeight = 18.dp,
            refractionAmount = 32.dp,
            backdropOverride = scrollingContentBackdrop
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NerdTab.entries.forEachIndexed { idx, tab ->
                    val isSelected = selectedTab == idx
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (isSelected) Color(0x26FFFFFF) else Color.Transparent)
                            .clickable { selectedTab = idx }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(18.dp),
                            tint = if (isSelected) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) NerdPalette.TextPrimary else NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
