package org.commitmentblocker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.commitmentblocker.expenses.BillingCycle
import org.commitmentblocker.expenses.ExpenseCategories
import org.commitmentblocker.expenses.NerdPdfExporter
import org.commitmentblocker.expenses.PdfExportResult
import org.commitmentblocker.expenses.PdfVerificationResult
import org.commitmentblocker.expenses.PdfVerificationStatus
import org.commitmentblocker.expenses.SubscriptionReminderMath
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.ui.components.CashflowComparisonGlassChart
import org.commitmentblocker.ui.components.ExpensePeriod
import org.commitmentblocker.ui.components.ExpenseQuantitativeMath
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.InlineLiquidGlassDatePicker
import org.commitmentblocker.ui.components.LiquidGlassDestructiveDialog
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassMenuPopup
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.components.SpendTrajectoryGlassChart
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

@Composable
fun ExpensesScreen(
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    budgets: List<ExpenseBudgetEntity>,
    incomes: List<IncomeEntity>,
    recurringExpenses: List<RecurringExpenseEntity>,
    lastPdfExportResult: PdfExportResult?,
    lastPdfVerificationResult: PdfVerificationResult?,
    openQuickAddOnLaunch: Boolean = false,
    onQuickAddConsumed: () -> Unit = {},
    onSelectCurrency: (SupportedCurrency) -> Unit,
    onAddExpense: (title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String, localDateIso: String) -> Unit,
    onUpdateExpense: (existing: ExpenseEntity, title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String, localDateIso: String) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onAddIncome: (title: String, rawAmount: String, currency: SupportedCurrency) -> Unit,
    onDeleteIncome: (Long) -> Unit,
    onSetMonthlyBudget: (rawLimit: String, currency: SupportedCurrency) -> Unit,
    onDeleteMonthlyBudget: (currency: SupportedCurrency) -> Unit,
    onSaveSubscription: (
        existingId: Long,
        title: String,
        rawAmount: String,
        currency: SupportedCurrency,
        category: String,
        billingCycleDays: Int,
        startDateIso: String,
        notify7DaysBefore: Boolean,
        notify3DaysBefore: Boolean
    ) -> Unit,
    onDeleteRecurringExpense: (Long) -> Unit,
    onExportPdf: (monthIso: String) -> Unit,
    onClearPdfExportResult: () -> Unit,
    onVerifyPdf: () -> Unit,
    onDismissPdfVerification: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showAllEntriesDialog by remember { mutableStateOf(false) }
    var showAllIncomes by remember { mutableStateOf(false) }
    var showIncomeDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var pendingDeleteBudget by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var editingSubscription by remember { mutableStateOf<RecurringExpenseEntity?>(null) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }
    var periodMenuExpanded by remember { mutableStateOf(false) }
    var pendingDeleteExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var pendingDeleteIncome by remember { mutableStateOf<IncomeEntity?>(null) }
    var pendingDeleteRecurring by remember { mutableStateOf<RecurringExpenseEntity?>(null) }
    val today = remember { LocalDate.now() }
    var selectedPeriod by remember { mutableStateOf(ExpensePeriod.THIS_MONTH) }

    LaunchedEffect(openQuickAddOnLaunch) {
        if (openQuickAddOnLaunch) {
            showAddDialog = true
            onQuickAddConsumed()
        }
    }

    LaunchedEffect(lastPdfExportResult) {
        if (lastPdfExportResult != null) {
            kotlinx.coroutines.delay(4_000L)
            onClearPdfExportResult()
        }
    }

    val (rangeStart, rangeEnd) = remember(selectedPeriod, today) { selectedPeriod.dateRange(today) }
    val (prevStart, prevEnd) = remember(selectedPeriod, today) { selectedPeriod.previousDateRange(today) }
    val rangeStartIso = remember(rangeStart) { rangeStart.toString() }
    val rangeEndIso = remember(rangeEnd) { rangeEnd.toString() }
    val prevStartIso = remember(prevStart) { prevStart.toString() }
    val prevEndIso = remember(prevEnd) { prevEnd.toString() }
    val exportMonthIso = remember(rangeEnd) { YearMonth.from(rangeEnd).toString() }

    val filtered = remember(expenses, selectedCurrency, rangeStartIso, rangeEndIso) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.length == 10 &&
                it.localDateIso >= rangeStartIso &&
                it.localDateIso <= rangeEndIso
        }
    }
    val previousPeriodSpend = remember(expenses, selectedCurrency, prevStartIso, prevEndIso) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.length == 10 &&
                it.localDateIso >= prevStartIso &&
                it.localDateIso <= prevEndIso
        }.sumOf { it.amountMinorUnits }
    }
    val filteredIncomes = remember(incomes, selectedCurrency, rangeStartIso, rangeEndIso) {
        incomes.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.length == 10 &&
                it.localDateIso >= rangeStartIso &&
                it.localDateIso <= rangeEndIso
        }
    }
    val recentExpenses = remember(filtered) { filtered.take(RECENT_ENTRIES_LIMIT) }
    val todayIso = remember(today) { today.toString() }

    val todayTotal = remember(expenses, selectedCurrency, todayIso) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) && it.localDateIso == todayIso
        }.sumOf { it.amountMinorUnits }
    }
    val periodTotal = remember(filtered) {
        filtered.sumOf { it.amountMinorUnits }
    }
    val periodIncomeTotal = remember(filteredIncomes) {
        filteredIncomes.sumOf { it.amountMinorUnits }
    }
    val monthBudgetCap = remember(budgets, selectedCurrency) {
        budgets.firstOrNull {
            it.currencyCode.equals(selectedCurrency.code, true) && it.category == NerdPdfExporter.TOTAL_BUDGET_KEY
        }?.monthlyLimitMinorUnits
    }
    val netBalance = periodIncomeTotal - periodTotal
    val currencyRecurring = remember(recurringExpenses, selectedCurrency) {
        recurringExpenses.filter { it.currencyCode.equals(selectedCurrency.code, true) }
    }
    val categoryTotals = remember(filtered) {
        filtered
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountMinorUnits } }
            .entries
            .sortedByDescending { it.value }
    }
    val trajectoryAnalysis = remember(filtered, rangeStart, rangeEnd, today) {
        val dailyMap = filtered
            .mapNotNull { exp -> runCatching { LocalDate.parse(exp.localDateIso) }.getOrNull()?.let { it to exp.amountMinorUnits } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.sum() }
        ExpenseQuantitativeMath.computeTrajectory(rangeStart, rangeEnd, today, dailyMap)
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
        // Header + compact currency dropdown + Calendar period popup + Add pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Expenses",
                        style = MaterialTheme.typography.headlineLarge,
                        color = NerdPalette.TextPrimary
                    )
                    Text(
                        text = "${selectedPeriod.label} · ${selectedPeriod.shortSubtitle(today)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        GlassOutlinedPillButton(
                            text = selectedCurrency.code,
                            onClick = { currencyMenuExpanded = !currencyMenuExpanded },
                            trailing = {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Select currency",
                                    modifier = Modifier.size(16.dp),
                                    tint = NerdPalette.TextSecondary
                                )
                            }
                        )

                        LiquidGlassMenuPopup(
                            expanded = currencyMenuExpanded,
                            onDismiss = { currencyMenuExpanded = false },
                            items = SupportedCurrency.entries,
                            selectedItem = selectedCurrency,
                            itemLabel = { it.code },
                            itemSublabel = { it.displayName },
                            onSelect = onSelectCurrency
                        )
                    }

                    Box {
                        LiquidGlassIconButton(
                            size = 42.dp,
                            onClick = { periodMenuExpanded = !periodMenuExpanded }
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Select period",
                                modifier = Modifier.size(19.dp),
                                tint = NerdPalette.LimeAccent
                            )
                        }

                        LiquidGlassMenuPopup(
                            expanded = periodMenuExpanded,
                            onDismiss = { periodMenuExpanded = false },
                            items = ExpensePeriod.entries,
                            selectedItem = selectedPeriod,
                            itemLabel = { it.label },
                            itemSublabel = { it.shortSubtitle(today) },
                            onSelect = { selectedPeriod = it }
                        )
                    }

                    GlassPillButton(
                        text = "Add",
                        onClick = { showAddDialog = true },
                        accent = true,
                        leading = {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    )
                }
            }
        }

        // Compact Glass Tools Row: Budget, Income, Recurring, Export PDF, Verify PDF
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassOutlinedPillButton(text = "Budget", onClick = { showBudgetDialog = true })
                GlassOutlinedPillButton(text = "Income", onClick = { showIncomeDialog = true })
                GlassOutlinedPillButton(text = "Subscriptions", onClick = { showSubscriptionDialog = true })
                GlassOutlinedPillButton(text = "Export PDF", onClick = { onExportPdf(exportMonthIso) })
                GlassOutlinedPillButton(text = "Verify PDF", onClick = onVerifyPdf)
            }
        }

        if (lastPdfExportResult != null) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClearPdfExportResult() },
                    cornerRadius = 16.dp,
                    tintColor = if (lastPdfExportResult.succeeded) Color(0xFF1F3824) else Color(0xFF4D1F1F),
                    tintStrength = 0.42f
                ) {
                    Text(
                        text = if (lastPdfExportResult.succeeded) {
                            "Statement saved to Downloads/Nerd"
                        } else {
                            lastPdfExportResult.error ?: "Could not save PDF"
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastPdfExportResult.succeeded) NerdPalette.LimeAccent else NerdPalette.Danger,
                        maxLines = 1
                    )
                }
            }
        }

        // Glass summary cards (Spent, Today, Net Balance, Budget Progress)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 20.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.35f
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(selectedPeriod.label, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                            Spacer(Modifier.height(6.dp))
                            Text(selectedCurrency.formatMinorUnits(periodTotal), style = MaterialTheme.typography.titleLarge)
                            if (periodIncomeTotal > 0L) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Net: ${if (netBalance < 0) "-" else ""}${selectedCurrency.formatMinorUnits(abs(netBalance))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (netBalance >= 0) NerdPalette.LimeAccent else NerdPalette.Danger
                                )
                            }
                        }
                    }
                    LiquidGlassSurface(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 20.dp,
                        tintColor = NerdPalette.AmberGlassTint,
                        tintStrength = 0.35f
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Today", style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                            Spacer(Modifier.height(6.dp))
                            Text(selectedCurrency.formatMinorUnits(todayTotal), style = MaterialTheme.typography.titleLarge, color = NerdPalette.LimeAccent)
                            if (periodIncomeTotal > 0L) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Income: ${selectedCurrency.formatMinorUnits(periodIncomeTotal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                            }
                        }
                    }
                }

                if (monthBudgetCap != null && monthBudgetCap > 0L) {
                    val ratio = (periodTotal.toFloat() / monthBudgetCap.toFloat()).coerceIn(0f, 1f)
                    val overBudget = periodTotal > monthBudgetCap
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Monthly budget", style = MaterialTheme.typography.labelLarge)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${selectedCurrency.formatMinorUnits(periodTotal)} / ${selectedCurrency.formatMinorUnits(monthBudgetCap)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (overBudget) NerdPalette.Danger else NerdPalette.LimeAccent
                                    )
                                    IconButton(
                                        onClick = { showBudgetDialog = true },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit monthly budget",
                                            modifier = Modifier.size(15.dp),
                                            tint = NerdPalette.TextSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteBudget = true },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete monthly budget",
                                            modifier = Modifier.size(16.dp),
                                            tint = NerdPalette.TextMuted
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = if (overBudget) NerdPalette.Danger else NerdPalette.LimeAccent,
                                trackColor = Color(0x1EFFFFFF),
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                        }
                    }
                }
            }
        }

        // Quantitative Financial Charts: Cubic Spline + OLS Projection + ±1σ Volatility Band
        item {
            SpendTrajectoryGlassChart(
                analysis = trajectoryAnalysis,
                currency = selectedCurrency,
                budgetCapMinor = if (selectedPeriod == ExpensePeriod.THIS_MONTH || selectedPeriod == ExpensePeriod.LAST_MONTH) monthBudgetCap else null,
                periodLabel = selectedPeriod.label
            )
        }

        // Dual-series Income vs. Spend Comparison Chart
        item {
            CashflowComparisonGlassChart(
                expenses = filtered,
                incomes = filteredIncomes,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                previousPeriodSpend = previousPeriodSpend,
                currency = selectedCurrency
            )
        }

        if (currencyRecurring.isNotEmpty()) {
            item {
                val subDateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
                val monthlyTotal = remember(currencyRecurring) {
                    currencyRecurring.sumOf {
                        SubscriptionReminderMath.monthlyEquivalentMinorUnits(it.amountMinorUnits, it.billingCycleDays)
                    }
                }
                val sortedSubs = remember(currencyRecurring, today) {
                    currencyRecurring.map { sub ->
                        val nextRenewal = runCatching { LocalDate.parse(sub.nextRenewalDateIso) }.getOrNull()
                            ?: SubscriptionReminderMath.computeNextRenewalDate(
                                startDate = runCatching { LocalDate.parse(sub.startDateIso) }.getOrDefault(today),
                                cycleDays = sub.billingCycleDays,
                                today = today
                            )
                        val daysLeft = ChronoUnit.DAYS.between(today, nextRenewal).coerceAtLeast(0L)
                        Triple(sub, nextRenewal, daysLeft)
                    }.sortedBy { it.third }
                }

                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Subscriptions", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${selectedCurrency.formatMinorUnits(monthlyTotal)}/mo",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.LimeAccent
                            )
                        }
                        sortedSubs.forEach { (sub, nextRenewal, daysLeft) ->
                            val cycle = BillingCycle.fromDays(sub.billingCycleDays)
                            val badgeColor = when {
                                daysLeft <= 3L -> NerdPalette.Danger
                                daysLeft <= 7L -> Color(0xFFFBBF24)
                                else -> NerdPalette.TextSecondary
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingSubscription = sub }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sub.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "${cycle.label} · Renews ${nextRenewal.format(subDateFmt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = if (daysLeft == 0L) "Today" else "${daysLeft}d left",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = selectedCurrency.formatMinorUnits(sub.amountMinorUnits),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(Modifier.width(8.dp))
                                LiquidGlassIconButton(
                                    size = 32.dp,
                                    onClick = { pendingDeleteRecurring = sub }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete subscription", modifier = Modifier.size(16.dp), tint = NerdPalette.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Logged Income entries for the selected period (capped by default for large histories)
        if (filteredIncomes.isNotEmpty()) {
            item {
                val visibleIncomes = if (showAllIncomes) filteredIncomes else filteredIncomes.take(RECENT_INCOMES_LIMIT)
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Income", style = MaterialTheme.typography.titleSmall)
                            if (filteredIncomes.size > RECENT_INCOMES_LIMIT) {
                                Text(
                                    text = if (showAllIncomes) "Show less" else "Show all (${filteredIncomes.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.LimeAccent,
                                    modifier = Modifier.clickable { showAllIncomes = !showAllIncomes }
                                )
                            }
                        }
                        visibleIncomes.forEachIndexed { idx, inc ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = inc.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formatFriendlyExpenseDate(inc.localDateIso, today),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                Text(
                                    "+${selectedCurrency.formatMinorUnits(inc.amountMinorUnits)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NerdPalette.Success
                                )
                                IconButton(
                                    onClick = { pendingDeleteIncome = inc },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete income",
                                        modifier = Modifier.size(16.dp),
                                        tint = NerdPalette.TextMuted
                                    )
                                }
                            }
                            if (idx < visibleIncomes.lastIndex) {
                                HorizontalDivider(color = Color(0xFF2F3336))
                            }
                        }
                    }
                }
            }
        }

        // Category breakdown with proportional stacked bar & Shannon concentration index
        if (categoryTotals.isNotEmpty() && periodTotal > 0L) {
            item {
                val concentration = remember(categoryTotals) {
                    ExpenseQuantitativeMath.categoryConcentrationIndex(categoryTotals.map { it.value })
                }
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Spend by category", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Concentration ${String.format(Locale.US, "%.2f", concentration)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                        categoryTotals.forEachIndexed { idx, (cat, total) ->
                            val ratio = (total.toFloat() / periodTotal.toFloat()).coerceIn(0f, 1f)
                            val pct = String.format(Locale.US, "%.1f%%", ratio * 100f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(cat, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "$pct · ${selectedCurrency.formatMinorUnits(total)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape),
                                    color = if (idx == 0) NerdPalette.LimeAccent else Color(0x55FFFFFF),
                                    trackColor = Color(0x1AFFFFFF),
                                    gapSize = 0.dp,
                                    drawStopIndicator = {}
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent entries",
                    style = MaterialTheme.typography.titleMedium
                )
                if (filtered.isNotEmpty()) {
                    Text(
                        text = if (filtered.size > RECENT_ENTRIES_LIMIT) {
                            "See all (${filtered.size})"
                        } else {
                            "Search (${filtered.size})"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = NerdPalette.LimeAccent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showAllEntriesDialog = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                NerdEmptyStateCard(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "No ${selectedCurrency.code} expenses logged yet"
                )
            }
        } else {
            // Single grouped Liquid Glass card for smooth 120fps scrolling even with 500+ records
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        recentExpenses.forEachIndexed { idx, expense ->
                            ExpenseEntryRow(
                                expense = expense,
                                currency = selectedCurrency,
                                today = today,
                                onEdit = { editingExpense = expense },
                                onDelete = { pendingDeleteExpense = expense }
                            )
                            if (idx < recentExpenses.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = Color(0xFF2F3336)
                                )
                            }
                        }
                    }
                }
            }

            if (filtered.size > RECENT_ENTRIES_LIMIT) {
                item {
                    GlassOutlinedPillButton(
                        text = "View all ${filtered.size} entries",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showAllEntriesDialog = true }
                    )
                }
            }
        }
    }

    if (showAllEntriesDialog) {
        AllExpensesModal(
            expenses = filtered,
            currency = selectedCurrency,
            periodLabel = selectedPeriod.label,
            today = today,
            onDismiss = { showAllEntriesDialog = false },
            onEditExpense = { exp ->
                showAllEntriesDialog = false
                editingExpense = exp
            },
            onDeleteExpense = { exp ->
                pendingDeleteExpense = exp
            }
        )
    }

    if (showAddDialog) {
        AddExpenseDialog(
            initialCurrency = selectedCurrency,
            onDismiss = { showAddDialog = false },
            onConfirm = { title, amount, currency, category, note, dateIso ->
                onAddExpense(title, amount, currency, category, note, dateIso)
                showAddDialog = false
            }
        )
    }

    editingExpense?.let { exp ->
        val expCurrency = SupportedCurrency.fromCode(exp.currencyCode)
        val initialAmt = if (expCurrency.decimals == 0) {
            exp.amountMinorUnits.toString()
        } else {
            val whole = exp.amountMinorUnits / 100
            val frac = abs(exp.amountMinorUnits % 100)
            "$whole.${frac.toString().padStart(2, '0')}"
        }
        val initialDate = runCatching { LocalDate.parse(exp.localDateIso) }.getOrDefault(LocalDate.now())
        AddExpenseDialog(
            initialCurrency = expCurrency,
            dialogTitle = "Edit expense",
            initialTitle = exp.title,
            initialAmount = initialAmt,
            initialCategory = exp.category,
            initialNote = exp.note,
            initialDate = initialDate,
            onDismiss = { editingExpense = null },
            onConfirm = { title, amount, currency, category, note, dateIso ->
                onUpdateExpense(exp, title, amount, currency, category, note, dateIso)
                editingExpense = null
            }
        )
    }

    pendingDeleteIncome?.let { inc ->
        LiquidGlassDestructiveDialog(
            title = "Delete “${inc.title}”?",
            onDismiss = { pendingDeleteIncome = null },
            onConfirm = {
                onDeleteIncome(inc.id)
                pendingDeleteIncome = null
            }
        )
    }

    pendingDeleteExpense?.let { exp ->
        LiquidGlassDestructiveDialog(
            title = "Delete “${exp.title}”?",
            onDismiss = { pendingDeleteExpense = null },
            onConfirm = {
                onDeleteExpense(exp.id)
                pendingDeleteExpense = null
            }
        )
    }

    pendingDeleteRecurring?.let { rec ->
        LiquidGlassDestructiveDialog(
            title = "Delete “${rec.title}”?",
            onDismiss = { pendingDeleteRecurring = null },
            onConfirm = {
                onDeleteRecurringExpense(rec.id)
                pendingDeleteRecurring = null
            }
        )
    }

    if (pendingDeleteBudget) {
        LiquidGlassDestructiveDialog(
            title = "Delete monthly budget (${selectedCurrency.code})?",
            description = "This removes your ${selectedCurrency.code} monthly spending cap. Your logged expenses will stay.",
            onDismiss = { pendingDeleteBudget = false },
            onConfirm = {
                onDeleteMonthlyBudget(selectedCurrency)
                pendingDeleteBudget = false
            }
        )
    }

    if (showBudgetDialog) {
        val hasExistingBudget = monthBudgetCap != null && monthBudgetCap > 0L
        val initialLimit = remember(selectedCurrency, monthBudgetCap) {
            if (monthBudgetCap != null && monthBudgetCap > 0L) {
                if (selectedCurrency.decimals == 0) {
                    monthBudgetCap.toString()
                } else {
                    val whole = monthBudgetCap / 100
                    val frac = abs(monthBudgetCap % 100)
                    "$whole.${frac.toString().padStart(2, '0')}"
                }
            } else {
                ""
            }
        }
        var limit by remember(selectedCurrency, monthBudgetCap) { mutableStateOf(initialLimit) }
        LiquidGlassModal(
            title = if (hasExistingBudget) {
                "Edit monthly budget (${selectedCurrency.code})"
            } else {
                "Monthly budget (${selectedCurrency.code})"
            },
            onDismiss = { showBudgetDialog = false },
            confirmText = "Save",
            confirmEnabled = selectedCurrency.parseToMinorUnits(limit) != null,
            onConfirm = {
                onSetMonthlyBudget(limit, selectedCurrency)
                showBudgetDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlisseGlassTextField(
                    value = limit,
                    onValueChange = { limit = it },
                    placeholder = "Monthly cap (${selectedCurrency.code})",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                if (hasExistingBudget) {
                    GlassPillButton(
                        text = "Delete budget",
                        destructive = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showBudgetDialog = false
                            pendingDeleteBudget = true
                        }
                    )
                }
            }
        }
    }

    if (showIncomeDialog) {
        var title by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        LiquidGlassModal(
            title = "Log income (${selectedCurrency.code})",
            onDismiss = { showIncomeDialog = false },
            confirmText = "Save",
            confirmEnabled = title.trim().isNotEmpty() && selectedCurrency.parseToMinorUnits(amount) != null,
            onConfirm = {
                onAddIncome(title, amount, selectedCurrency)
                showIncomeDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlisseGlassTextField(value = title, onValueChange = { title = it }, placeholder = "Source")
                GlisseGlassTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    placeholder = "Amount (${selectedCurrency.code})",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        }
    }

    if (showSubscriptionDialog) {
        SubscriptionDialog(
            initialCurrency = selectedCurrency,
            onDismiss = { showSubscriptionDialog = false },
            onConfirm = { title, amount, currency, cycleDays, startDateIso, notify7d, notify3d ->
                onSaveSubscription(0L, title, amount, currency, "Bills", cycleDays, startDateIso, notify7d, notify3d)
                showSubscriptionDialog = false
            }
        )
    }

    editingSubscription?.let { sub ->
        val subCurrency = SupportedCurrency.fromCode(sub.currencyCode)
        val initialAmt = if (subCurrency.decimals == 0) {
            sub.amountMinorUnits.toString()
        } else {
            val whole = sub.amountMinorUnits / 100
            val frac = abs(sub.amountMinorUnits % 100)
            "$whole.${frac.toString().padStart(2, '0')}"
        }
        val initialStart = runCatching { LocalDate.parse(sub.startDateIso) }.getOrDefault(today)
        SubscriptionDialog(
            initialCurrency = subCurrency,
            dialogTitle = "Edit subscription",
            initialTitle = sub.title,
            initialAmount = initialAmt,
            initialCycleDays = sub.billingCycleDays,
            initialStartDate = initialStart,
            initialNotify7d = sub.notify7DaysBefore,
            initialNotify3d = sub.notify3DaysBefore,
            onDismiss = { editingSubscription = null },
            onConfirm = { title, amount, currency, cycleDays, startDateIso, notify7d, notify3d ->
                onSaveSubscription(sub.id, title, amount, currency, sub.category, cycleDays, startDateIso, notify7d, notify3d)
                editingSubscription = null
            }
        )
    }

    if (lastPdfVerificationResult != null) {
        val accentColor = when (lastPdfVerificationResult.status) {
            PdfVerificationStatus.VERIFIED_THIS_DEVICE -> NerdPalette.LimeAccent
            PdfVerificationStatus.VERIFIED_INTEGRITY_OTHER_DEVICE -> Color(0xFFFBBF24)
            PdfVerificationStatus.TAMPERED, PdfVerificationStatus.UNVERIFIED_NO_SEAL -> NerdPalette.Danger
        }
        LiquidGlassModal(
            title = lastPdfVerificationResult.headline,
            onDismiss = onDismissPdfVerification,
            confirmText = "Done",
            cancelText = null,
            confirmAccent = lastPdfVerificationResult.status == PdfVerificationStatus.VERIFIED_THIS_DEVICE,
            onConfirm = onDismissPdfVerification
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = lastPdfVerificationResult.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = accentColor
                )
                if (!lastPdfVerificationResult.statementId.isNullOrBlank()) {
                    Text(
                        text = "Statement ID: ${lastPdfVerificationResult.statementId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextPrimary
                    )
                }
                if (!lastPdfVerificationResult.profileName.isNullOrBlank()) {
                    Text(
                        text = "Profile: ${lastPdfVerificationResult.profileName} · ${lastPdfVerificationResult.monthIso} (${lastPdfVerificationResult.currencyCode})",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
                if (!lastPdfVerificationResult.shortFingerprint.isNullOrBlank()) {
                    Text(
                        text = "Data SHA-256: ${lastPdfVerificationResult.shortFingerprint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun AddExpenseDialog(
    initialCurrency: SupportedCurrency,
    dialogTitle: String = "Log expense",
    initialTitle: String = "",
    initialAmount: String = "",
    initialCategory: String = ExpenseCategories.ALL.first(),
    initialNote: String = "",
    initialDate: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit,
    onConfirm: (String, String, SupportedCurrency, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var amount by remember { mutableStateOf(initialAmount) }
    var currency by remember { mutableStateOf(initialCurrency) }
    var currencyDropdown by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(initialCategory) }
    var note by remember { mutableStateOf(initialNote) }
    var selectedDate by remember { mutableStateOf(initialDate) }

    LiquidGlassModal(
        title = dialogTitle,
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmEnabled = title.trim().isNotEmpty() && currency.parseToMinorUnits(amount) != null,
        onConfirm = { onConfirm(title, amount, currency, category, note, selectedDate.toString()) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlisseGlassTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Description"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlisseGlassTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    placeholder = "Amount",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Box {
                    GlassOutlinedPillButton(
                        text = currency.code,
                        onClick = { currencyDropdown = !currencyDropdown },
                        trailing = {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    LiquidGlassMenuPopup(
                        expanded = currencyDropdown,
                        onDismiss = { currencyDropdown = false },
                        items = SupportedCurrency.entries,
                        selectedItem = currency,
                        itemLabel = { it.code },
                        itemSublabel = { it.displayName },
                        onSelect = { currency = it }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExpenseCategories.ALL.forEach { cat ->
                    GlassStretchChip(
                        text = cat,
                        selected = cat == category,
                        onClick = { category = cat },
                        height = 32.dp
                    )
                }
            }
            GlisseGlassTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Note (optional)"
            )
            InlineLiquidGlassDatePicker(
                selectedDate = selectedDate,
                onSelectDate = { selectedDate = it }
            )
        }
    }
}

@Composable
private fun SubscriptionDialog(
    initialCurrency: SupportedCurrency,
    dialogTitle: String = "Add subscription",
    initialTitle: String = "",
    initialAmount: String = "",
    initialCycleDays: Int = BillingCycle.MONTHLY.days,
    initialStartDate: LocalDate = LocalDate.now(),
    initialNotify7d: Boolean = true,
    initialNotify3d: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        amount: String,
        currency: SupportedCurrency,
        cycleDays: Int,
        startDateIso: String,
        notify7d: Boolean,
        notify3d: Boolean
    ) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var amount by remember { mutableStateOf(initialAmount) }
    var currency by remember { mutableStateOf(initialCurrency) }
    var currencyDropdown by remember { mutableStateOf(false) }
    var selectedCycle by remember { mutableStateOf(BillingCycle.fromDays(initialCycleDays)) }
    var startDate by remember { mutableStateOf(initialStartDate) }
    var notify7d by remember { mutableStateOf(initialNotify7d) }
    var notify3d by remember { mutableStateOf(initialNotify3d) }

    val today = remember { LocalDate.now() }
    val nextRenewal = remember(startDate, selectedCycle, today) {
        SubscriptionReminderMath.computeNextRenewalDate(startDate, selectedCycle.days, today)
    }
    val daysUntilRenewal = remember(nextRenewal, today) {
        ChronoUnit.DAYS.between(today, nextRenewal).coerceAtLeast(0L)
    }
    val renewalFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }

    LiquidGlassModal(
        title = dialogTitle,
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmAccent = true,
        confirmEnabled = title.trim().isNotEmpty() && currency.parseToMinorUnits(amount) != null,
        onConfirm = {
            onConfirm(title, amount, currency, selectedCycle.days, startDate.toString(), notify7d, notify3d)
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlisseGlassTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Service (e.g. Netflix, Spotify, Wi-Fi)"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlisseGlassTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    placeholder = "Amount",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Box {
                    GlassOutlinedPillButton(
                        text = currency.code,
                        onClick = { currencyDropdown = !currencyDropdown },
                        trailing = {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    LiquidGlassMenuPopup(
                        expanded = currencyDropdown,
                        onDismiss = { currencyDropdown = false },
                        items = SupportedCurrency.entries,
                        selectedItem = currency,
                        itemLabel = { it.code },
                        itemSublabel = { it.displayName },
                        onSelect = { currency = it }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Billing cycle", style = MaterialTheme.typography.labelLarge, color = NerdPalette.TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BillingCycle.entries.forEach { cycle ->
                        GlassStretchChip(
                            text = cycle.label,
                            selected = cycle == selectedCycle,
                            onClick = { selectedCycle = cycle },
                            height = 34.dp
                        )
                    }
                }
            }

            InlineLiquidGlassDatePicker(
                selectedDate = startDate,
                onSelectDate = { startDate = it }
            )

            Text(
                text = "Next renewal: ${nextRenewal.format(renewalFmt)} (${daysUntilRenewal}d left)",
                style = MaterialTheme.typography.labelMedium,
                color = NerdPalette.LimeAccent
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Reminders", style = MaterialTheme.typography.labelLarge, color = NerdPalette.TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassStretchChip(
                        text = "7 days before",
                        selected = notify7d,
                        onClick = { notify7d = !notify7d },
                        modifier = Modifier.weight(1f),
                        height = 34.dp
                    )
                    GlassStretchChip(
                        text = "3 days before",
                        selected = notify3d,
                        onClick = { notify3d = !notify3d },
                        modifier = Modifier.weight(1f),
                        height = 34.dp
                    )
                }
            }
        }
    }
}

private const val RECENT_ENTRIES_LIMIT = 10
private const val RECENT_INCOMES_LIMIT = 5

@Composable
private fun ExpenseEntryRow(
    expense: ExpenseEntity,
    currency: SupportedCurrency,
    today: LocalDate,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    showDate: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = expense.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitleParts = buildList {
                add(expense.category)
                if (showDate) add(formatFriendlyExpenseDate(expense.localDateIso, today))
                if (expense.note.isNotBlank()) add(expense.note)
            }
            Text(
                text = subtitleParts.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = currency.formatMinorUnits(expense.amountMinorUnits),
            style = MaterialTheme.typography.labelLarge,
            color = NerdPalette.TextPrimary
        )
        Spacer(Modifier.width(4.dp))
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(30.dp)
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete expense",
                modifier = Modifier.size(16.dp),
                tint = NerdPalette.TextMuted
            )
        }
    }
}

@Composable
private fun AllExpensesModal(
    expenses: List<ExpenseEntity>,
    currency: SupportedCurrency,
    periodLabel: String,
    today: LocalDate,
    onDismiss: () -> Unit,
    onEditExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val matching = remember(expenses, query, selectedCategory) {
        val q = query.trim().lowercase()
        expenses.filter { exp ->
            val catOk = selectedCategory == null || exp.category.equals(selectedCategory, ignoreCase = true)
            val qOk = q.isEmpty() ||
                exp.title.lowercase().contains(q) ||
                exp.note.lowercase().contains(q) ||
                exp.category.lowercase().contains(q) ||
                exp.localDateIso.contains(q)
            catOk && qOk
        }
    }

    val groupedByDate = remember(matching) {
        matching.groupBy { it.localDateIso }.entries.sortedByDescending { it.key }
    }

    LiquidGlassModal(
        title = "$periodLabel (${matching.size})",
        onDismiss = onDismiss,
        confirmText = "Done",
        cancelText = null,
        onConfirm = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlisseGlassTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search title, note, or date",
                trailingContent = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(16.dp),
                                tint = NerdPalette.TextSecondary
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = NerdPalette.TextMuted
                        )
                    }
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlassStretchChip(
                    text = "All",
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    height = 32.dp
                )
                ExpenseCategories.ALL.forEach { cat ->
                    GlassStretchChip(
                        text = cat,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        height = 32.dp
                    )
                }
            }

            if (matching.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching entries",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp)
                ) {
                    groupedByDate.forEach { (dateIso, dayExpenses) ->
                        item(key = "hdr:$dateIso") {
                            val dayTotal = dayExpenses.sumOf { it.amountMinorUnits }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatFriendlyExpenseDate(dateIso, today),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NerdPalette.LimeAccent
                                )
                                Text(
                                    text = currency.formatMinorUnits(dayTotal),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                            }
                        }
                        items(dayExpenses, key = { it.id }) { exp ->
                            ExpenseEntryRow(
                                expense = exp,
                                currency = currency,
                                today = today,
                                onEdit = { onEditExpense(exp) },
                                onDelete = { onDeleteExpense(exp) },
                                showDate = false
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = Color(0x14FFFFFF)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatFriendlyExpenseDate(dateIso: String, today: LocalDate): String {
    val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
    return when (parsed) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> {
            val pattern = if (parsed.year == today.year) "MMM d" else "MMM d, yyyy"
            parsed.format(DateTimeFormatter.ofPattern(pattern, Locale.US))
        }
    }
}
