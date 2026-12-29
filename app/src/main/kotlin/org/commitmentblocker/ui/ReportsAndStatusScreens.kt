package org.commitmentblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.analytics.AdaptiveAnalysisReport
import org.commitmentblocker.analytics.DisciplineScoreBreakdown
import org.commitmentblocker.analytics.DisciplineScoreCalculator
import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.backup.BackupResult
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.LoanEntity
import org.commitmentblocker.security.DeviceProtectionStatus
import org.commitmentblocker.ui.components.CashflowComparisonGlassChart
import org.commitmentblocker.ui.components.CircadianActivityCard
import org.commitmentblocker.ui.components.DisciplineHeatmapCard
import org.commitmentblocker.ui.components.ExpensePeriod
import org.commitmentblocker.ui.components.ExpenseQuantitativeMath
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.GlissePasswordTextField
import org.commitmentblocker.ui.components.HabitStreaksInsightsCard
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSegmentedControl
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.components.SingleAccentBarChart
import org.commitmentblocker.ui.components.SpendTrajectoryGlassChart
import org.commitmentblocker.ui.components.TrackedAppUsageInsightsCard
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.theme.BarlowCondensed
import org.commitmentblocker.ui.theme.NerdPalette
import org.commitmentblocker.update.UpdateCheckResult
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun UsageReportsScreen(
    commitment: Commitment?,
    todayUsage: List<DailyAppUsage>,
    historicalUsage: List<DailyAppUsage>,
    usageSessions: List<UsageSessionSummary>,
    focusSessions: List<FocusSessionEntity>,
    habits: List<DailyHabitEntity>,
    habitLogs: List<HabitLogEntity> = emptyList(),
    today: LocalDate = LocalDate.now(),
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    incomes: List<IncomeEntity>,
    budgets: List<ExpenseBudgetEntity>,
    loans: List<LoanEntity> = emptyList(),
    adaptiveReport: AdaptiveAnalysisReport?,
    disciplineScore: DisciplineScoreBreakdown?,
    usageTrackingAvailable: Boolean,
    resolveLabel: (String) -> String
) {
    var financeChartTab by remember { mutableIntStateOf(0) } // 0 = Trajectory, 1 = Cashflow

    val weeklyFocusBars = remember(focusSessions, today) {
        val last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }
        last7.map { date ->
            val iso = date.toString()
            val minutes = focusSessions
                .filter { it.localDateIso == iso }
                .sumOf { it.completedMillis } / 60_000f
            val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
            label to minutes
        }
    }
    val totalFocusMinutes = remember(focusSessions) {
        (focusSessions.sumOf { it.completedMillis } / 60_000L).toInt()
    }

    // Monthly spend trajectory & cashflow analytics (moved from Expenses tab so Expenses stays calm)
    val currencyExpenses = remember(expenses, selectedCurrency) {
        expenses.filter { it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) }
    }
    val currencyIncomes = remember(incomes, selectedCurrency) {
        incomes.filter { it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) }
    }
    val (monthStart, monthEnd) = remember(today) { ExpensePeriod.THIS_MONTH.dateRange(today) }
    val (prevStart, prevEnd) = remember(today) { ExpensePeriod.THIS_MONTH.previousDateRange(today) }
    val monthExpenses = remember(currencyExpenses, monthStart, monthEnd) {
        currencyExpenses.filter {
            val d = runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
            d != null && !d.isBefore(monthStart) && !d.isAfter(monthEnd)
        }
    }
    val monthIncomes = remember(currencyIncomes, monthStart, monthEnd) {
        currencyIncomes.filter {
            val d = runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
            d != null && !d.isBefore(monthStart) && !d.isAfter(monthEnd)
        }
    }
    val previousMonthSpend = remember(currencyExpenses, prevStart, prevEnd) {
        currencyExpenses.filter {
            val d = runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
            d != null && !d.isBefore(prevStart) && !d.isAfter(prevEnd)
        }.sumOf { it.amountMinorUnits }
    }
    val monthBudgetCap = remember(budgets, selectedCurrency) {
        budgets.firstOrNull {
            it.category == "__TOTAL__" && it.currencyCode.equals(selectedCurrency.code, ignoreCase = true)
        }?.monthlyLimitMinorUnits
    }
    val trajectoryAnalysis = remember(monthExpenses, monthStart, monthEnd, today) {
        val dailyTotals = monthExpenses.groupBy {
            runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
        }.mapNotNull { (date, list) ->
            date?.let { it to list.sumOf { e -> e.amountMinorUnits } }
        }.toMap()
        ExpenseQuantitativeMath.computeTrajectory(
            rangeStart = monthStart,
            rangeEnd = monthEnd,
            today = today,
            dailyTotalsMinor = dailyTotals
        )
    }
    val activeLoans = remember(loans, selectedCurrency) {
        loans.filter { it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) && !it.isSettled }
    }
    val activeOwedTotal = remember(activeLoans) {
        activeLoans.sumOf { it.remainingMinorUnits }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Insights",
                style = MaterialTheme.typography.headlineLarge,
                color = NerdPalette.TextPrimary
            )
        }

        // Hero Discipline Score Liquid Glass Card with Glowing Electric Blue Ring
        if (disciplineScore != null) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 26.dp,
                    tintColor = NerdPalette.PlumGlassTint,
                    tintStrength = 0.44f
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            DisciplineScoreRing(
                                score = disciplineScore.totalScore,
                                modifier = Modifier.size(92.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Discipline Score",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = NerdPalette.TextPrimary
                                    )
                                    Text(
                                        text = "Today",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = disciplineScore.summaryInsight,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NerdPalette.TextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFF25282D), thickness = 0.6.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            ScorePill(
                                "Shield",
                                if (disciplineScore.shieldApplicable) {
                                    "${disciplineScore.shieldPoints}/${DisciplineScoreCalculator.SHIELD_MAX}"
                                } else {
                                    "—"
                                }
                            )
                            ScorePill("Focus", "${disciplineScore.focusPoints}/${DisciplineScoreCalculator.FOCUS_MAX}")
                            ScorePill(
                                "Budget",
                                if (disciplineScore.budgetApplicable) {
                                    "${disciplineScore.budgetPoints}/${DisciplineScoreCalculator.BUDGET_MAX}"
                                } else {
                                    "—"
                                }
                            )
                        }
                    }
                }
            }
        }

        // Financial Trajectory & Cashflow Charts (home for deep financial analytics)
        if (monthExpenses.isNotEmpty() || monthIncomes.isNotEmpty() || monthBudgetCap != null || activeOwedTotal > 0L) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Money trends",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextSecondary
                        )
                        if (activeOwedTotal > 0L) {
                            Text(
                                text = "Owed: ${selectedCurrency.formatMinorUnits(activeOwedTotal)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.LimeAccent
                            )
                        }
                    }

                    LiquidGlassSegmentedControl(
                        options = listOf("Trajectory", "Cashflow"),
                        selectedIndex = financeChartTab,
                        onSelect = { financeChartTab = it }
                    )

                    if (financeChartTab == 0) {
                        SpendTrajectoryGlassChart(
                            analysis = trajectoryAnalysis,
                            currency = selectedCurrency,
                            budgetCapMinor = monthBudgetCap,
                            periodLabel = ExpensePeriod.THIS_MONTH.shortSubtitle(today)
                        )
                    } else {
                        CashflowComparisonGlassChart(
                            expenses = monthExpenses,
                            incomes = monthIncomes,
                            rangeStart = monthStart,
                            rangeEnd = monthEnd,
                            previousPeriodSpend = previousMonthSpend,
                            currency = selectedCurrency
                        )
                    }
                }
            }
        }

        // 56-Day Discipline & Habit Consistency Heatmap
        item {
            DisciplineHeatmapCard(
                focusSessions = focusSessions,
                historicalUsage = historicalUsage,
                habits = habits,
                habitLogs = habitLogs,
                today = today
            )
        }

        // Focus time (7 days)
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tintColor = NerdPalette.IndigoGlassTint,
                tintStrength = 0.36f
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Focus time (7 days)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${totalFocusMinutes / 60}h ${totalFocusMinutes % 60}m",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SingleAccentBarChart(
                        bars = weeklyFocusBars,
                        highlightIndex = weeklyFocusBars.lastIndex
                    )
                }
            }
        }

        // Tracked App Usage & Opens + 7-Day Screen-Time Trend
        if (commitment != null) {
            item {
                TrackedAppUsageInsightsCard(
                    commitment = commitment,
                    todayUsage = todayUsage,
                    historicalUsage = historicalUsage,
                    today = today,
                    resolveLabel = resolveLabel
                )
            }
        }

        // 24-Hour Circadian Rhythm (Focus vs. Tracked Apps)
        item {
            CircadianActivityCard(
                focusSessions = focusSessions,
                usageSessions = usageSessions,
                historicalUsage = historicalUsage,
                timezoneId = commitment?.timezoneId ?: ZoneId.systemDefault().id,
                usageTrackingAvailable = usageTrackingAvailable
            )
        }

        // Habit Streaks & Today's Progress
        if (habits.isNotEmpty()) {
            item {
                HabitStreaksInsightsCard(
                    habits = habits,
                    habitLogs = habitLogs,
                    today = today
                )
            }
        }

        if (commitment == null) {
            item {
                NerdEmptyStateCard(
                    icon = Icons.Default.Insights,
                    title = "No commitment data yet",
                    subtitle = "Activate a commitment on Shield to unlock Adaptive analysis"
                )
            }
            return@LazyColumn
        }

        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tintColor = Color(0xFF16181C),
                tintStrength = 0.42f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val elapsed = (adaptiveReport?.elapsedDays ?: 0L).coerceAtLeast(0L)
                    val unlocked = adaptiveReport != null && adaptiveReport.isUnlocked

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Insights,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = NerdPalette.LimeAccent
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Adaptive analysis",
                                style = MaterialTheme.typography.titleMedium,
                                color = NerdPalette.TextPrimary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NerdPalette.LimeAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (unlocked) "DAY $elapsed" else "DAY ${elapsed.coerceAtMost(14)} / 14",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.LimeAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (!unlocked) {
                        val remaining = adaptiveReport?.daysUntilUnlock ?: 14L
                        val progress = (elapsed.toFloat() / 14f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF22252A))
                        ) {
                            if (progress > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(progress)
                                        .clip(CircleShape)
                                        .background(NerdPalette.LimeAccent)
                                )
                            }
                        }
                        Text(
                            text = if (remaining == 1L) "1 day remaining" else "$remaining days remaining",
                            style = MaterialTheme.typography.labelSmall,
                            color = NerdPalette.TextSecondary
                        )
                    } else {
                        val report = adaptiveReport
                        if (report.overallPeakHours.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Peak hours",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                                report.overallPeakHours.forEach { hour ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF1D222B))
                                            .padding(horizontal = 9.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "%02d:00".format(hour),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NerdPalette.LimeAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        val recsByPkg = report.recommendations.associateBy { it.packageName }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            report.perAppAnalytics.forEachIndexed { idx, stats ->
                                val rec = recsByPkg[stats.packageName]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = resolveLabel(stats.packageName),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = NerdPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val delta = stats.trendDeltaMinutes.toInt()
                                            if (kotlin.math.abs(delta) >= 2) {
                                                val trendColor = if (delta < 0) NerdPalette.Success else Color(0xFFF59E0B)
                                                Text(
                                                    text = if (delta > 0) "+${delta}m" else "${delta}m",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = trendColor,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        val detail = buildString {
                                            append("avg ${stats.averageDailyMinutes.toInt()}m/d")
                                            append(" · ${stats.limitExhaustedDays}/${stats.daysTracked}d capped")
                                            append(" · ${stats.totalOpenCount} opens")
                                            if (stats.totalSuspendedAttempts > 0) {
                                                append(" · ${stats.totalSuspendedAttempts} blocked")
                                            }
                                        }
                                        Text(
                                            text = detail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NerdPalette.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (rec != null) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(NerdPalette.LimeAccent.copy(alpha = 0.14f))
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "→ ${rec.suggestedNextCommitmentLimitMinutes}m",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NerdPalette.LimeAccent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                                if (idx < report.perAppAnalytics.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.6.dp,
                                        color = Color(0xFF22252A)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisciplineScoreRing(
    score: Int,
    modifier: Modifier = Modifier
) {
    val fraction = (score.coerceIn(0, 100)) / 100f
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            // Subtle ambient glow behind ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(NerdPalette.LimeAccent.copy(alpha = 0.16f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.54f
                )
            )
            // Quiet glass track
            drawArc(
                color = Color(0xFF23272F),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            // Electric Blue progress sweep
            if (fraction > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            NerdPalette.LimeAccent,
                            Color(0xFF5BC0FF),
                            NerdPalette.LimeAccent
                        )
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = "%02d".format(score.coerceIn(0, 100)),
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                fontFeatureSettings = "tnum"
            ),
            color = NerdPalette.TextPrimary
        )
    }
}

@Composable
fun ExpirationScreen(
    expiredCommitment: Commitment,
    adaptiveReport: AdaptiveAnalysisReport?,
    resolveLabel: (String) -> String,
    onStartNewCommitment: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tintColor = NerdPalette.PlumGlassTint,
                tintStrength = 0.46f
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = NerdPalette.Success
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Commitment completed",
                            style = MaterialTheme.typography.headlineSmall,
                            color = NerdPalette.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your ${expiredCommitment.originalDurationDays}-day commitment has ended. All app limits and locks have been lifted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }

        if (adaptiveReport != null && adaptiveReport.recommendations.isNotEmpty()) {
            item {
                Text(
                    text = "Next commitment recommendations",
                    style = MaterialTheme.typography.titleMedium,
                    color = NerdPalette.TextPrimary
                )
            }
            items(adaptiveReport.recommendations, key = { it.packageName }) { rec ->
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.42f
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = resolveLabel(rec.packageName),
                                style = MaterialTheme.typography.titleSmall,
                                color = NerdPalette.TextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NerdPalette.LimeAccent.copy(alpha = 0.14f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${rec.suggestedNextCommitmentLimitMinutes}m/day",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.LimeAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text(
                            text = rec.rationale,
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }

        item {
            GlassPillButton(
                text = "Configure new commitment",
                accent = true,
                onClick = onStartNewCommitment,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ProtectionStatusScreen(
    userDisplayName: String,
    onUpdateUserName: (String) -> Unit,
    protectionStatus: DeviceProtectionStatus?,
    hasDndPermission: Boolean,
    grayscaleDuringFocus: Boolean,
    isSystemGrayscaleActive: Boolean,
    focusSuspendTrackedApps: Boolean,
    mindfulFrictionEnabled: Boolean,
    suppressBlockedNotifications: Boolean,
    hasNotificationListenerPermission: Boolean,
    trackedApps: List<Pair<String, String>> = emptyList(),
    biometricLockEnabled: Boolean,
    lastBackupResult: BackupResult?,
    cloudSyncUri: String,
    cloudSyncProviderName: String,
    lastCloudSyncEpochMs: Long,
    lastCloudSyncError: String,
    autoBackupEnabled: Boolean,
    cloudSyncPending: Boolean,
    hasAutoSyncPassphrase: Boolean,
    isCheckingUpdates: Boolean,
    updateCheckResult: UpdateCheckResult?,
    updateDownloadProgress: Float?,
    updateDownloadStatus: String?,
    isUpdateApkReadyToInstall: Boolean,
    onToggleGrayscale: (Boolean) -> Unit,
    onToggleFocusSuspendApps: (Boolean) -> Unit,
    onToggleMindfulFriction: (Boolean) -> Unit,
    onToggleSuppressBlockedNotifications: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onExportBackup: (String) -> Unit,
    onImportBackup: (String, String, (BackupResult) -> Unit) -> Unit,
    onLinkCloudSyncUri: (Uri) -> Unit,
    onBackupNow: (() -> Unit, (BackupResult) -> Unit) -> Unit,
    onSyncToDrive: (Uri, String, (BackupResult) -> Unit) -> Unit,
    onToggleAutoBackup: (Boolean, String?, (BackupResult) -> Unit) -> Unit,
    onClearBackupResult: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdateInApp: () -> Unit,
    onClearUpdateStatus: () -> Unit,
    onStarredOnGitHub: () -> Unit = {}
) {
    val context = LocalContext.current
    var showPermissionsSheet by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showUpdatesSheet by remember { mutableStateOf(false) }
    var showAboutSheet by remember { mutableStateOf(false) }

    var showBackupExportDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var pendingDriveSyncUri by remember { mutableStateOf<Uri?>(null) }
    var showEnableAutoBackupPassphrase by remember { mutableStateOf(false) }
    var pendingRestoreContent by remember { mutableStateOf<String?>(null) }
    var activeLegalDoc by remember { mutableStateOf<String?>(null) }
    var showBannerFlashAppsModal by remember { mutableStateOf(false) }

    val permissionsCount = 4
    val grantedPermissionsCount = listOf(
        protectionStatus?.isUsageStatsGranted == true,
        hasDndPermission,
        protectionStatus?.isAccessibilityEnabled == true,
        protectionStatus?.let { it.isDeviceOwner || it.isAdminActive } == true
    ).count { it }
    val allPermissionsActive = grantedPermissionsCount == permissionsCount

    val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }
    val backupSubtitle = when {
        cloudSyncUri.isNotBlank() && lastCloudSyncError.isNotBlank() -> "$driveLabel backup paused"
        cloudSyncUri.isNotBlank() && cloudSyncPending -> "Backing up changes to $driveLabel…"
        cloudSyncUri.isNotBlank() && lastCloudSyncEpochMs > 0L && autoBackupEnabled ->
            "Auto-backup on · ${formatSyncTimestamp(lastCloudSyncEpochMs)}"
        cloudSyncUri.isNotBlank() && lastCloudSyncEpochMs > 0L ->
            "Backed up · ${formatSyncTimestamp(lastCloudSyncEpochMs)}"
        cloudSyncUri.isNotBlank() -> "Connected to $driveLabel"
        else -> "Automatic encrypted backup to Drive"
    }
    val activeControlCount = listOf(
        focusSuspendTrackedApps,
        mindfulFrictionEnabled,
        suppressBlockedNotifications && hasNotificationListenerPermission,
        biometricLockEnabled,
        grayscaleDuringFocus || isSystemGrayscaleActive
    ).count { it }
    val updateTrailing = when {
        isCheckingUpdates -> "Checking…"
        updateCheckResult is UpdateCheckResult.UpdateAvailable -> "Update ready"
        else -> "v${BuildConfig.VERSION_NAME}"
    }
    val updateAvailable = updateCheckResult is UpdateCheckResult.UpdateAvailable

    fun openAppNotificationSettings(pkg: String) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }

    // Auto-dismiss transient backup status after 4 seconds
    LaunchedEffect(lastBackupResult) {
        if (lastBackupResult != null) {
            kotlinx.coroutines.delay(4_000L)
            onClearBackupResult()
        }
    }

    val createDriveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            showBackupSheet = false
            onLinkCloudSyncUri(uri)
            pendingDriveSyncUri = uri
        }
    }

    // Auto-dismiss transient update status messages after 3 seconds
    LaunchedEffect(updateCheckResult, updateDownloadStatus) {
        val isTransient = updateCheckResult is UpdateCheckResult.UpToDate ||
            updateCheckResult is UpdateCheckResult.Failed ||
            !updateDownloadStatus.isNullOrBlank()
        if (isTransient) {
            kotlinx.coroutines.delay(3_000L)
            onClearUpdateStatus()
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val content = try {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
            if (!content.isNullOrBlank()) {
                showBackupSheet = false
                pendingRestoreContent = content
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "System",
                style = MaterialTheme.typography.headlineLarge,
                color = NerdPalette.TextPrimary
            )
        }

        // Sleek top profile card (matching Insights Liquid Glass surface)
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tintColor = Color(0xFF16181C),
                tintStrength = 0.42f
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showEditProfileDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1C2026))
                            .border(0.8.dp, Color(0xFF2E333B), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Profile",
                            tint = NerdPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName.ifBlank { "NERD" }.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = NerdPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Private local profile",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Edit profile",
                        tint = NerdPalette.TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (lastBackupResult != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (lastBackupResult.succeeded) NerdPalette.Success.copy(alpha = 0.14f)
                            else NerdPalette.Danger.copy(alpha = 0.14f)
                        )
                        .border(
                            0.8.dp,
                            if (lastBackupResult.succeeded) NerdPalette.Success.copy(alpha = 0.35f)
                            else NerdPalette.Danger.copy(alpha = 0.35f),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (lastBackupResult.succeeded) Icons.Default.CheckCircle else Icons.Default.Error,
                        contentDescription = null,
                        tint = if (lastBackupResult.succeeded) NerdPalette.Success else NerdPalette.Danger,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = lastBackupResult.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextPrimary
                    )
                }
            }
        }

        // Apple iOS-style grouped inset list wrapped in matching LiquidGlassSurface
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tintColor = Color(0xFF16181C),
                tintStrength = 0.42f
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                SystemMenuRow(
                    icon = Icons.Default.Security,
                    title = "Permissions",
                    subtitle = "$grantedPermissionsCount of $permissionsCount granted",
                    trailingText = if (allPermissionsActive) "All Active" else "${permissionsCount - grantedPermissionsCount} needed",
                    trailingDotColor = if (allPermissionsActive) NerdPalette.Success else NerdPalette.Danger,
                    trailingColor = if (allPermissionsActive) NerdPalette.Success else NerdPalette.Danger,
                    onClick = { showPermissionsSheet = true }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.6.dp,
                    color = Color(0xFF22252A)
                )
                SystemMenuRow(
                    icon = Icons.Default.Tune,
                    title = "Controls & Privacy",
                    subtitle = "$activeControlCount active guards",
                    onClick = { showControlsSheet = true }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.6.dp,
                    color = Color(0xFF22252A)
                )
                SystemMenuRow(
                    icon = Icons.Default.CloudDone,
                    title = "Backup",
                    subtitle = backupSubtitle,
                    trailingDotColor = when {
                        cloudSyncUri.isNotBlank() && lastCloudSyncError.isNotBlank() -> NerdPalette.Danger
                        cloudSyncUri.isNotBlank() && cloudSyncPending -> NerdPalette.LimeAccent
                        cloudSyncUri.isNotBlank() && lastCloudSyncEpochMs > 0L -> NerdPalette.Success
                        else -> null
                    },
                    onClick = { showBackupSheet = true }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.6.dp,
                    color = Color(0xFF22252A)
                )
                SystemMenuRow(
                    icon = Icons.Default.SystemUpdate,
                    title = "Software Updates",
                    subtitle = "Signed GitHub Releases",
                    trailingText = updateTrailing,
                    trailingColor = if (updateAvailable) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
                    onClick = { showUpdatesSheet = true }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.6.dp,
                    color = Color(0xFF22252A)
                )
                SystemMenuRow(
                    icon = Icons.Default.Info,
                    title = "About Nerd",
                    subtitle = "100% Local · Zero Telemetry",
                    onClick = { showAboutSheet = true }
                )
                }
            }
        }
    }

    // 1. Permissions Liquid Glass Sheet
    if (showPermissionsSheet) {
        LiquidGlassModal(
            title = "Permissions",
            onDismiss = { showPermissionsSheet = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showPermissionsSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusRow("Usage Access (app limits)", protectionStatus?.isUsageStatsGranted == true)
                StatusRow("Do Not Disturb (Focus Mode)", hasDndPermission)
                StatusRow("Accessibility (app blocking + Force-stop guard)", protectionStatus?.isAccessibilityEnabled == true)
                StatusRow(
                    "Device admin (uninstall lock + Bedtime)",
                    protectionStatus?.let { it.isDeviceOwner || it.isAdminActive } == true
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassOutlinedPillButton(
                        text = "Usage",
                        modifier = Modifier.weight(0.95f),
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                    GlassOutlinedPillButton(
                        text = "DND",
                        modifier = Modifier.weight(0.85f),
                        onClick = onOpenDndSettings
                    )
                    GlassOutlinedPillButton(
                        text = "Accessibility",
                        modifier = Modifier.weight(1.25f),
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                }
                if (protectionStatus != null && !protectionStatus.isDeviceOwner && !protectionStatus.isAdminActive) {
                    GlassOutlinedPillButton(
                        text = "Turn on uninstall lock",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { ProtectionActions.requestDeviceAdmin(context) }
                    )
                }
            }
        }
    }

    // 2. Controls & Privacy Liquid Glass Sheet
    if (showControlsSheet) {
        LiquidGlassModal(
            title = "Controls & Privacy",
            onDismiss = { showControlsSheet = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showControlsSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (protectionStatus?.isDeviceOwner == true) {
                    ToggleRow("Grayscale screen during Focus", grayscaleDuringFocus, onToggleGrayscale)
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Grayscale screen", style = MaterialTheme.typography.bodyMedium)
                                if (isSystemGrayscaleActive) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Grayscale active",
                                        tint = NerdPalette.LimeAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (isSystemGrayscaleActive) "Active on this device" else "Off · tap to open color settings",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSystemGrayscaleActive) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        GlassOutlinedPillButton(
                            text = if (isSystemGrayscaleActive) "Manage" else "Open",
                            onClick = {
                                val colorIntent = Intent("com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                val fallback = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                try {
                                    context.startActivity(colorIntent)
                                } catch (_: Exception) {
                                    context.startActivity(fallback)
                                }
                            }
                        )
                    }
                }
                ToggleRow("Lock tracked apps during Focus", focusSuspendTrackedApps, onToggleFocusSuspendApps)
                ToggleRow("10s pause before tracked apps", mindfulFrictionEnabled, onToggleMindfulFriction)
                ToggleRow(
                    label = if (hasNotificationListenerPermission) {
                        "Hide notifications from locked apps"
                    } else {
                        "Hide notifications from locked apps (tap to allow)"
                    },
                    checked = suppressBlockedNotifications && hasNotificationListenerPermission,
                    onCheckedChange = { enable ->
                        if (enable && !hasNotificationListenerPermission) {
                            onToggleSuppressBlockedNotifications(true)
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Exception) {
                            }
                        } else {
                            onToggleSuppressBlockedNotifications(enable)
                        }
                    }
                )
                if (suppressBlockedNotifications && hasNotificationListenerPermission && trackedApps.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Stop banner flash", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Turn off Pop on screen for locked apps",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        GlassOutlinedPillButton(
                            text = if (trackedApps.size == 1) "Open" else "Apps",
                            onClick = {
                                if (trackedApps.size == 1) {
                                    openAppNotificationSettings(trackedApps.first().first)
                                } else {
                                    showControlsSheet = false
                                    showBannerFlashAppsModal = true
                                }
                            }
                        )
                    }
                }
                ToggleRow("Lock Expenses with PIN or Biometrics", biometricLockEnabled, onToggleBiometricLock)
            }
        }
    }

    // 3. Encrypted Backup Liquid Glass Sheet (Instant change-driven Drive backup)
    if (showBackupSheet) {
        LiquidGlassModal(
            title = "Backup",
            onDismiss = { showBackupSheet = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showBackupSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (cloudSyncUri.isNotBlank()) {
                    val hasError = lastCloudSyncError.isNotBlank()
                    val hasSynced = lastCloudSyncEpochMs > 0L
                    val statusTitle = when {
                        hasError -> "$driveLabel backup paused"
                        cloudSyncPending -> "Backing up to $driveLabel…"
                        hasSynced -> "Backed up to $driveLabel"
                        else -> "Connected to $driveLabel"
                    }
                    val statusSub = when {
                        hasError -> lastCloudSyncError
                        cloudSyncPending -> "Will finish automatically when online"
                        hasSynced -> "Last backup ${formatSyncTimestamp(lastCloudSyncEpochMs)}"
                        else -> "Ready to back up"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (cloudSyncPending && !hasError) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = NerdPalette.LimeAccent
                            )
                        } else {
                            Icon(
                                imageVector = if (hasError) Icons.Default.Error else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = when {
                                    hasError -> NerdPalette.Danger
                                    hasSynced -> NerdPalette.Success
                                    else -> NerdPalette.TextSecondary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = statusTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    hasError -> NerdPalette.Danger
                                    cloudSyncPending -> NerdPalette.LimeAccent
                                    hasSynced -> NerdPalette.Success
                                    else -> NerdPalette.TextPrimary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = statusSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Link Google Drive, OneDrive, Nextcloud, or any Drive on your phone. Nerd encrypts your data and backs up automatically whenever anything changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary
                    )
                }

                // Single primary Backup CTA
                GlassPillButton(
                    text = when {
                        cloudSyncUri.isBlank() -> "Backup"
                        cloudSyncPending -> "Backing up…"
                        else -> "Backup"
                    },
                    accent = true,
                    enabled = !cloudSyncPending,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (cloudSyncUri.isBlank()) {
                            createDriveBackupLauncher.launch("Nerd-Sync.nerdbackup")
                        } else if (hasAutoSyncPassphrase) {
                            onBackupNow(
                                {
                                    showBackupSheet = false
                                    pendingDriveSyncUri = Uri.parse(cloudSyncUri)
                                },
                                {}
                            )
                        } else {
                            showBackupSheet = false
                            pendingDriveSyncUri = Uri.parse(cloudSyncUri)
                        }
                    }
                )

                if (cloudSyncUri.isNotBlank()) {
                    HorizontalDivider(color = Color(0xFF25282D), thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-backup",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NerdPalette.TextPrimary
                            )
                            Text(
                                text = "Instantly backs up to $driveLabel when data changes",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = autoBackupEnabled,
                            onCheckedChange = { enable ->
                                if (!enable) {
                                    onToggleAutoBackup(false, null) {}
                                } else if (hasAutoSyncPassphrase) {
                                    onToggleAutoBackup(true, null) {}
                                } else {
                                    showBackupSheet = false
                                    showEnableAutoBackupPassphrase = true
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = NerdPalette.LimeAccent,
                                checkedBorderColor = NerdPalette.LimeAccent,
                                uncheckedThumbColor = Color(0xFF71767B),
                                uncheckedTrackColor = Color(0xFF16181C),
                                uncheckedBorderColor = Color(0xFF2F3336)
                            )
                        )
                    }
                }

                HorizontalDivider(color = Color(0xFF25282D), thickness = 0.6.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassOutlinedPillButton(
                        text = "Restore",
                        modifier = Modifier.weight(1f),
                        onClick = { openBackupLauncher.launch(arrayOf("*/*")) }
                    )
                    GlassOutlinedPillButton(
                        text = "Local file",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showBackupSheet = false
                            showBackupExportDialog = true
                        }
                    )
                }

                if (cloudSyncUri.isNotBlank()) {
                    GlassOutlinedPillButton(
                        text = "Change Drive",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { createDriveBackupLauncher.launch("Nerd-Sync.nerdbackup") }
                    )
                }

                if (lastBackupResult != null) {
                    Text(
                        text = lastBackupResult.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastBackupResult.succeeded) NerdPalette.Success else NerdPalette.Danger
                    )
                }
            }
        }
    }

    // 4. Software Updates Liquid Glass Sheet
    if (showUpdatesSheet) {
        LiquidGlassModal(
            title = "Software Updates",
            onDismiss = { showUpdatesSheet = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showUpdatesSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Current version", style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextSecondary)
                        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, color = NerdPalette.TextPrimary)
                    }
                    if (isCheckingUpdates) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        GlassOutlinedPillButton(text = "Check now", onClick = onCheckForUpdates)
                    }
                }
                when (updateCheckResult) {
                    is UpdateCheckResult.UpToDate -> {
                        Text(
                            text = "You're up to date",
                            style = MaterialTheme.typography.labelMedium,
                            color = NerdPalette.Success
                        )
                    }
                    is UpdateCheckResult.UpdateAvailable -> {
                        Text(
                            text = "Update ready: ${updateCheckResult.latestVersion}",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.LimeAccent
                        )
                        if (updateDownloadProgress != null) {
                            LinearProgressIndicator(
                                progress = { updateDownloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = NerdPalette.LimeAccent,
                                trackColor = Color(0x22FFFFFF),
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                            Text(
                                text = "Downloading… ${(updateDownloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        } else if (updateCheckResult.releaseUrl.isNotBlank()) {
                            GlassPillButton(
                                text = if (isUpdateApkReadyToInstall) "Install update" else "Download update",
                                accent = true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onInstallUpdateInApp
                            )
                        }
                        if (!updateDownloadStatus.isNullOrBlank()) {
                            Text(
                                text = updateDownloadStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                    is UpdateCheckResult.Failed -> {
                        Text(
                            text = "Couldn't check for updates",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.Danger
                        )
                    }
                    null -> {
                        Text(
                            text = "Anonymous check against signed GitHub Releases with zero user identifiers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                    }
                }
            }
        }
    }

    // 5. About Nerd Liquid Glass Sheet
    if (showAboutSheet) {
        LiquidGlassModal(
            title = "About Nerd",
            onDismiss = { showAboutSheet = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showAboutSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutInfoRow("Version", "v${BuildConfig.VERSION_NAME}")
                AboutInfoRow("Built by", "Bagomwa Raphael")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "License",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary,
                        modifier = Modifier.width(72.dp)
                    )
                    Text(
                        text = "PolyForm Noncommercial License 1.0.0",
                        style = MaterialTheme.typography.labelMedium.copy(
                            textDecoration = TextDecoration.Underline
                        ),
                        color = NerdPalette.LimeAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(1f)
                            .basicMarquee()
                            .clickable {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://polyformproject.org/licenses/noncommercial/1.0.0")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                    )
                }
                HorizontalDivider(color = Color(0xFF2F3336))
                AboutInfoRow("Privacy", "100% Local · Zero Telemetry")
                Spacer(Modifier.height(4.dp))
                GlassPillButton(
                    text = "Star Nerd on GitHub",
                    accent = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onStarredOnGitHub()
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/realmadede/Nerd"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassOutlinedPillButton(
                        text = "Privacy Policy",
                        onClick = {
                            showAboutSheet = false
                            activeLegalDoc = "privacy"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassOutlinedPillButton(
                        text = "Terms of Service",
                        onClick = {
                            showAboutSheet = false
                            activeLegalDoc = "terms"
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Email the developer",
                        style = MaterialTheme.typography.labelMedium.copy(textDecoration = TextDecoration.Underline),
                        color = NerdPalette.LimeAccent,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clickable {
                                val mailIntent = Intent(
                                    Intent.ACTION_SENDTO,
                                    Uri.parse("mailto:bagomwaraphael@gmail.com?subject=Nerd%20App%20Feedback")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                try {
                                    context.startActivity(mailIntent)
                                } catch (_: Exception) {
                                }
                            }
                    )
                }
            }
        }
    }

    if (pendingDriveSyncUri != null) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }
        val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }

        LiquidGlassModal(
            title = "Back up to $driveLabel",
            onDismiss = { if (!isVerifying) pendingDriveSyncUri = null },
            confirmText = if (isVerifying) "Backing up…" else "Backup",
            confirmAccent = true,
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Passphrase must be at least 6 characters"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onSyncToDrive(pendingDriveSyncUri!!, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        pendingDriveSyncUri = null
                    } else {
                        inlineError = result.message.ifBlank { "Incorrect passphrase" }
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Set your backup passphrase once. Nerd will encrypt and back up to $driveLabel automatically whenever your data changes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (showEnableAutoBackupPassphrase) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }
        val driveLabel = cloudSyncProviderName.ifBlank { "Drive" }

        LiquidGlassModal(
            title = "Enable auto-backup",
            onDismiss = { if (!isVerifying) showEnableAutoBackupPassphrase = false },
            confirmText = if (isVerifying) "Checking…" else "Enable",
            confirmAccent = true,
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Passphrase must be at least 6 characters"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onToggleAutoBackup(true, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        showEnableAutoBackupPassphrase = false
                    } else {
                        inlineError = result.message.ifBlank { "Incorrect passphrase" }
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Automatically backs up encrypted changes to $driveLabel as soon as they happen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (showBackupExportDialog) {
        var pass by remember { mutableStateOf("") }
        var confirmPass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        val passphrasesMatch = pass.length >= 6 && pass == confirmPass
        val mismatchVisible = confirmPass.isNotEmpty() && pass != confirmPass

        LiquidGlassModal(
            title = "Local backup",
            onDismiss = { showBackupExportDialog = false },
            confirmText = "Export",
            confirmEnabled = pass.isNotEmpty() && confirmPass.isNotEmpty(),
            onConfirm = {
                when {
                    pass.length < 6 -> {
                        inlineError = "Passphrase must be at least 6 characters"
                        shakeTrigger++
                    }
                    pass != confirmPass -> {
                        inlineError = "Passphrases don't match"
                        shakeTrigger++
                    }
                    else -> {
                        onExportBackup(pass)
                        showBackupExportDialog = false
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Passphrase (min 6 chars)",
                    isError = inlineError != null && pass.length < 6,
                    shakeTrigger = if (pass.length < 6) shakeTrigger else 0
                )
                GlissePasswordTextField(
                    value = confirmPass,
                    onValueChange = {
                        confirmPass = it
                        inlineError = null
                    },
                    placeholder = "Confirm passphrase",
                    isError = mismatchVisible || (inlineError != null && pass != confirmPass),
                    shakeTrigger = if (pass != confirmPass) shakeTrigger else 0
                )
                PassphraseMatchFeedbackRow(
                    matched = passphrasesMatch,
                    errorText = inlineError ?: if (mismatchVisible) "Passphrases don't match" else null
                )
            }
        }
    }

    if (pendingRestoreContent != null) {
        var pass by remember { mutableStateOf("") }
        var shakeTrigger by remember { mutableStateOf(0) }
        var inlineError by remember { mutableStateOf<String?>(null) }
        var isVerifying by remember { mutableStateOf(false) }

        LiquidGlassModal(
            title = "Restore backup",
            onDismiss = { if (!isVerifying) pendingRestoreContent = null },
            confirmText = if (isVerifying) "Checking…" else "Restore",
            confirmEnabled = pass.isNotEmpty() && !isVerifying,
            onConfirm = {
                if (pass.length < 6) {
                    inlineError = "Incorrect passphrase"
                    shakeTrigger++
                    return@LiquidGlassModal
                }
                isVerifying = true
                inlineError = null
                onImportBackup(pendingRestoreContent!!, pass) { result ->
                    isVerifying = false
                    if (result.succeeded) {
                        pendingRestoreContent = null
                    } else {
                        inlineError = when {
                            result.message.contains("Unsupported backup format", ignoreCase = true) ->
                                "Unsupported or invalid backup file"
                            result.message.contains("JSONException", ignoreCase = true) ||
                                result.message.contains("No value for", ignoreCase = true) ->
                                "Invalid or corrupted backup file"
                            else -> "Incorrect passphrase"
                        }
                        shakeTrigger++
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlissePasswordTextField(
                    value = pass,
                    onValueChange = {
                        pass = it
                        inlineError = null
                    },
                    placeholder = "Backup passphrase",
                    isError = inlineError != null,
                    shakeTrigger = shakeTrigger
                )
                PassphraseMatchFeedbackRow(
                    matched = false,
                    errorText = inlineError
                )
            }
        }
    }

    if (showEditProfileDialog) {
        var nameDraft by remember(userDisplayName) { mutableStateOf(userDisplayName) }
        LiquidGlassModal(
            title = "Edit profile",
            onDismiss = { showEditProfileDialog = false },
            confirmText = "Save",
            confirmAccent = true,
            confirmEnabled = nameDraft.trim().isNotEmpty(),
            onConfirm = {
                onUpdateUserName(nameDraft)
                showEditProfileDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlisseGlassTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Your name"
                )
                Text(
                    text = "Stored locally on this device in uppercase.",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.TextSecondary
                )
            }
        }
    }

    if (showBannerFlashAppsModal) {
        LiquidGlassModal(
            title = "Stop banner flash",
            onDismiss = { showBannerFlashAppsModal = false },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { showBannerFlashAppsModal = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Turn off \"Pop on screen\" or \"Floating notifications\" for each locked app so banners never flash before Nerd clears them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                trackedApps.forEach { (pkg, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NerdPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(10.dp))
                        GlassOutlinedPillButton(
                            text = "Open",
                            onClick = { openAppNotificationSettings(pkg) }
                        )
                    }
                }
            }
        }
    }

    if (activeLegalDoc != null) {
        val isPrivacy = activeLegalDoc == "privacy"
        LiquidGlassModal(
            title = if (isPrivacy) "Privacy Policy" else "Terms of Service",
            onDismiss = { activeLegalDoc = null },
            confirmText = "Done",
            cancelText = null,
            onConfirm = { activeLegalDoc = null }
        ) {
            Text(
                text = if (isPrivacy) PRIVACY_POLICY_SUMMARY else TERMS_OF_SERVICE_SUMMARY,
                style = MaterialTheme.typography.bodySmall,
                color = NerdPalette.TextSecondary
            )
        }
    }
}

private const val PRIVACY_POLICY_SUMMARY =
    "Your data belongs to you.\n\n" +
        "1. Stays on your phone: Your profile name, app limits, Focus sessions, and expenses are saved privately on your device.\n\n" +
        "2. No accounts, no tracking: Nerd does not require sign-in, shows no ads, and never collects analytics or personal information.\n\n" +
        "3. Optional backups & updates: Nerd makes an anonymous request to GitHub Releases on launch (and when you tap Check for updates) to see if a newer signed APK is available—sending zero user identifiers—and optionally writes an encrypted backup to your own cloud drive locked with your passphrase.\n\n" +
        "4. You're in control: Export your backups or PDF statements anytime, or delete everything simply by uninstalling Nerd."

private const val TERMS_OF_SERVICE_SUMMARY =
    "Simple, fair terms for using Nerd.\n\n" +
        "1. Locked commitments: You choose which apps to limit, your daily allowances, and how long your commitment lasts. Once started, a commitment cannot be edited, paused, or cancelled until it ends.\n\n" +
        "2. Safety first: Phone calls, emergency calling, and your device Settings always remain accessible.\n\n" +
        "3. Personal use: Nerd is provided as-is to help with personal focus and budgeting. The Expenses tab is a personal tracker and does not provide financial advice."

@Composable
private fun PassphraseMatchFeedbackRow(
    matched: Boolean,
    errorText: String?
) {
    when {
        !errorText.isNullOrBlank() -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Error,
                    contentDescription = null,
                    tint = NerdPalette.Danger,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.Danger
                )
            }
        }
        matched -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = NerdPalette.LimeAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Passphrases match",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.LimeAccent
                )
            }
        }
    }
}

private fun formatSyncTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val zoned = Instant.ofEpochMilli(epochMs).atZone(zone)
    val today = LocalDate.now(zone)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val dateFmt = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
    return when (zoned.toLocalDate()) {
        today -> "Today, ${zoned.format(timeFmt)}"
        today.minusDays(1) -> "Yesterday, ${zoned.format(timeFmt)}"
        else -> zoned.format(dateFmt)
    }
}

@Composable
private fun SystemMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingText: String? = null,
    trailingDotColor: Color? = null,
    trailingColor: Color = NerdPalette.TextSecondary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1A1D23)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NerdPalette.TextPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = NerdPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (trailingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(trailingDotColor)
                )
            }
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = trailingColor,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = NerdPalette.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextPrimary)
    }
    HorizontalDivider(color = Color(0xFF2F3336))
}

@Composable
private fun ScorePill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = NerdPalette.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NerdPalette.LimeAccent,
                checkedBorderColor = NerdPalette.LimeAccent,
                uncheckedThumbColor = Color(0xFF71767B),
                uncheckedTrackColor = Color(0xFF16181C),
                uncheckedBorderColor = Color(0xFF2F3336)
            )
        )
    }
}

@Composable
private fun StatusRow(label: String, passed: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Error,
            contentDescription = null,
            tint = if (passed) NerdPalette.LimeAccent else NerdPalette.Danger,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = Color(0xFF2F3336))
}
