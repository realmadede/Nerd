package org.commitmentblocker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Repeat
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import org.commitmentblocker.persistence.LoanEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.ui.components.ExpensePeriod
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.InlineLiquidGlassDatePicker
import org.commitmentblocker.ui.components.LiquidGlassDestructiveDialog
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassMenuPopup
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSegmentedControl
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.theme.BarlowCondensed
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val EXPENSES_SEGMENTS = listOf("Spending", "Bills", "Loans")

@Composable
fun ExpensesScreen(
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    budgets: List<ExpenseBudgetEntity>,
    incomes: List<IncomeEntity>,
    recurringExpenses: List<RecurringExpenseEntity>,
    loans: List<LoanEntity> = emptyList(),
    today: LocalDate = LocalDate.now(),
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
    onSaveLoan: (
        existingId: Long,
        borrowerName: String,
        rawAmount: String,
        currency: SupportedCurrency,
        note: String,
        lentDateIso: String,
        dueDateIso: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onRecordLoanRepayment: (LoanEntity, String, SupportedCurrency) -> Unit = { _, _, _ -> },
    onMarkLoanSettled: (LoanEntity) -> Unit = {},
    onWriteOffLoanAsExpense: (LoanEntity) -> Unit = {},
    onDeleteLoan: (Long) -> Unit = {},
    onExportPdf: (monthIso: String) -> Unit,
    onClearPdfExportResult: () -> Unit,
    onVerifyPdf: () -> Unit,
    onDismissPdfVerification: () -> Unit
) {
    var selectedSegment by rememberSaveable { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showAllEntriesDialog by remember { mutableStateOf(false) }
    var showAllIncomes by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var pendingDeleteBudget by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var editingSubscription by remember { mutableStateOf<RecurringExpenseEntity?>(null) }
    var showAddLoanDialog by remember { mutableStateOf(false) }
    var editingLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var managingLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var pendingDeleteLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var showSettledLoans by remember { mutableStateOf(false) }
    var showPdfModal by remember { mutableStateOf(false) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }
    var periodMenuExpanded by remember { mutableStateOf(false) }
    var pendingDeleteExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var pendingDeleteIncome by remember { mutableStateOf<IncomeEntity?>(null) }
    var pendingDeleteRecurring by remember { mutableStateOf<RecurringExpenseEntity?>(null) }
    var selectedPeriod by remember { mutableStateOf(ExpensePeriod.THIS_MONTH) }

    LaunchedEffect(openQuickAddOnLaunch) {
        if (openQuickAddOnLaunch) {
            selectedSegment = 0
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
    val rangeStartIso = remember(rangeStart) { rangeStart.toString() }
    val rangeEndIso = remember(rangeEnd) { rangeEnd.toString() }
    val exportMonthIso = remember(selectedPeriod, rangeEnd, today) {
        if (selectedPeriod == ExpensePeriod.LAST_MONTH) {
            YearMonth.from(rangeEnd).toString()
        } else {
            YearMonth.from(today).toString()
        }
    }

    val filtered = remember(expenses, selectedCurrency, rangeStartIso, rangeEndIso) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.length == 10 &&
                it.localDateIso >= rangeStartIso &&
                it.localDateIso <= rangeEndIso
        }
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
    val periodTotal = remember(filtered) { filtered.sumOf { it.amountMinorUnits } }
    val periodIncomeTotal = remember(filteredIncomes) { filteredIncomes.sumOf { it.amountMinorUnits } }
    val monthBudgetCap = remember(budgets, selectedCurrency) {
        budgets.firstOrNull {
            it.currencyCode.equals(selectedCurrency.code, true) && it.category == NerdPdfExporter.TOTAL_BUDGET_KEY
        }?.monthlyLimitMinorUnits
    }
    val currentMonthPrefix = remember(today) { YearMonth.from(today).toString() }
    val currentMonthTotal = remember(expenses, selectedCurrency, currentMonthPrefix) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.startsWith(currentMonthPrefix)
        }.sumOf { it.amountMinorUnits }
    }
    val budgetComparisonTotal = remember(selectedPeriod, periodTotal, currentMonthTotal) {
        if (selectedPeriod == ExpensePeriod.THIS_MONTH || selectedPeriod == ExpensePeriod.LAST_MONTH) {
            periodTotal
        } else {
            currentMonthTotal
        }
    }
    val netBalance = periodIncomeTotal - periodTotal
    val currencyRecurring = remember(recurringExpenses, selectedCurrency) {
        recurringExpenses.filter { it.currencyCode.equals(selectedCurrency.code, true) }
    }
    val currencyLoans = remember(loans, selectedCurrency) {
        loans.filter { it.currencyCode.equals(selectedCurrency.code, true) }
    }
    val activeLoans = remember(currencyLoans) { currencyLoans.filter { !it.isSettled } }
    val settledLoans = remember(currencyLoans) { currencyLoans.filter { it.isSettled } }
    val totalOwedToYou = remember(activeLoans) { activeLoans.sumOf { it.remainingMinorUnits } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Minimal Header: Expenses + quiet currency dropdown under title, calendar + white "+ Add" pill on right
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
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { currencyMenuExpanded = !currencyMenuExpanded }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${selectedCurrency.code} · ${selectedPeriod.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.TextSecondary
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Select currency",
                                modifier = Modifier.size(14.dp),
                                tint = NerdPalette.TextMuted
                            )
                        }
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
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedSegment == 0) {
                        Box {
                            LiquidGlassIconButton(
                                size = 40.dp,
                                onClick = { periodMenuExpanded = !periodMenuExpanded }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = "Select period",
                                    modifier = Modifier.size(18.dp),
                                    tint = NerdPalette.TextPrimary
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
                    }

                    GlassPillButton(
                        text = "Add",
                        onClick = {
                            when (selectedSegment) {
                                0 -> showAddDialog = true
                                1 -> showSubscriptionDialog = true
                                else -> showAddLoanDialog = true
                            }
                        },
                        accent = true,
                        leading = {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    )
                }
            }
        }

        // Sleek 3-Segment Liquid Glass Switcher: Spending | Bills | Loans
        item {
            LiquidGlassSegmentedControl(
                options = EXPENSES_SEGMENTS,
                selectedIndex = selectedSegment,
                onSelect = { selectedSegment = it }
            )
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
                            "Statement saved to ${lastPdfExportResult.displayPath.ifBlank { "Downloads/Nerd" }}"
                        } else {
                            lastPdfExportResult.error ?: "Could not save PDF"
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastPdfExportResult.succeeded) NerdPalette.LimeAccent else NerdPalette.Danger,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (selectedSegment) {
            // ======================== 1. SPENDING ========================
            0 -> {
                item {
                    val budgetCap = monthBudgetCap
                    val hasBudget = budgetCap != null && budgetCap > 0L
                    val budgetRatio = if (hasBudget) (budgetComparisonTotal.toFloat() / budgetCap.toFloat()).coerceIn(0f, 1f) else 0f
                    val budgetPct = if (hasBudget) ((budgetComparisonTotal.toDouble() / budgetCap.toDouble()) * 100.0).toInt() else 0
                    val overBudget = hasBudget && budgetComparisonTotal > budgetCap

                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.46f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = selectedCurrency.formatMinorUnits(periodTotal),
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 38.sp,
                                lineHeight = 40.sp,
                                color = NerdPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showBudgetDialog = true }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = buildString {
                                        append("Today ${selectedCurrency.formatMinorUnits(todayTotal)}")
                                        if (hasBudget) append(" · Budget $budgetPct%")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (overBudget) NerdPalette.Danger else NerdPalette.TextSecondary
                                )
                                Text(
                                    text = if (hasBudget) "Edit budget" else "Set budget",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.LimeAccent
                                )
                            }

                            if (hasBudget) {
                                LinearProgressIndicator(
                                    progress = { budgetRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape),
                                    color = if (overBudget) NerdPalette.Danger else NerdPalette.LimeAccent,
                                    trackColor = Color(0x1EFFFFFF),
                                    gapSize = 0.dp,
                                    drawStopIndicator = {}
                                )
                            }

                            if (periodIncomeTotal > 0L || totalOwedToYou > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (periodIncomeTotal > 0L) {
                                        Text(
                                            text = "Net ${if (netBalance < 0) "-" else "+"}${selectedCurrency.formatMinorUnits(abs(netBalance))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (netBalance >= 0) NerdPalette.Success else NerdPalette.Danger
                                        )
                                    }
                                    if (totalOwedToYou > 0L) {
                                        Text(
                                            text = "Owed to you ${selectedCurrency.formatMinorUnits(totalOwedToYou)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NerdPalette.TextSecondary,
                                            modifier = Modifier.clickable { selectedSegment = 2 }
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
                            text = "Recent",
                            style = MaterialTheme.typography.titleSmall,
                            color = NerdPalette.TextSecondary
                        )
                        if (filtered.isNotEmpty()) {
                            Text(
                                text = if (filtered.size > RECENT_ENTRIES_LIMIT) "See all (${filtered.size})" else "Search",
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
                            title = "No ${selectedCurrency.code} expenses yet",
                            subtitle = "Tap Add to log an expense or income"
                        )
                    }
                } else {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tintColor = Color(0xFF16181C),
                            tintStrength = 0.42f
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
                                            thickness = 0.6.dp,
                                            color = Color(0xFF22252A)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredIncomes.isNotEmpty()) {
                    item {
                        val visibleIncomes = if (showAllIncomes) filteredIncomes else filteredIncomes.take(RECENT_INCOMES_LIMIT)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Income", style = MaterialTheme.typography.titleSmall, color = NerdPalette.TextSecondary)
                                if (filteredIncomes.size > RECENT_INCOMES_LIMIT) {
                                    Text(
                                        text = if (showAllIncomes) "Show less" else "Show all (${filteredIncomes.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.LimeAccent,
                                        modifier = Modifier.clickable { showAllIncomes = !showAllIncomes }
                                    )
                                }
                            }
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 22.dp,
                                tintColor = Color(0xFF16181C),
                                tintStrength = 0.42f
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    visibleIncomes.forEachIndexed { idx, inc ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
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
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp),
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
                                .clickable { showPdfModal = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = NerdPalette.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "PDF Statement",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = NerdPalette.TextPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Export or verify PDF",
                                tint = NerdPalette.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // ======================== 2. BILLS (SUBSCRIPTIONS) ========================
            1 -> {
                val monthlyTotal = currencyRecurring.sumOf {
                    SubscriptionReminderMath.monthlyEquivalentMinorUnits(it.amountMinorUnits, it.billingCycleDays)
                }
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.46f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${selectedCurrency.formatMinorUnits(monthlyTotal)} / mo",
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 36.sp,
                                lineHeight = 38.sp,
                                color = NerdPalette.TextPrimary
                            )
                            Text(
                                text = "${currencyRecurring.size} active",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                    }
                }

                if (currencyRecurring.isEmpty()) {
                    item {
                        NerdEmptyStateCard(
                            icon = Icons.Default.Repeat,
                            title = "No subscriptions yet",
                            subtitle = "Tap Add to track recurring bills and renewal alerts"
                        )
                    }
                } else {
                    item {
                        val subDateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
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
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tintColor = Color(0xFF16181C),
                            tintStrength = 0.42f
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                sortedSubs.forEachIndexed { idx, (sub, nextRenewal, daysLeft) ->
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
                                            .padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sub.title, style = MaterialTheme.typography.titleSmall, color = NerdPalette.TextPrimary)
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
                                            style = MaterialTheme.typography.labelMedium,
                                            color = NerdPalette.TextPrimary
                                        )
                                        IconButton(
                                            onClick = { pendingDeleteRecurring = sub },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Delete subscription",
                                                modifier = Modifier.size(16.dp),
                                                tint = NerdPalette.TextMuted
                                            )
                                        }
                                    }
                                    if (idx < sortedSubs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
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

            // ======================== 3. LOANS (MONEY LENT TO FRIENDS) ========================
            else -> {
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.46f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Owed to you",
                                style = MaterialTheme.typography.labelMedium,
                                color = NerdPalette.TextSecondary
                            )
                            Text(
                                text = selectedCurrency.formatMinorUnits(totalOwedToYou),
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 38.sp,
                                lineHeight = 40.sp,
                                color = NerdPalette.TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${activeLoans.size} active · ${settledLoans.size} settled · separate from budget",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                                if (settledLoans.isNotEmpty()) {
                                    Text(
                                        text = if (showSettledLoans) "Hide settled" else "Settled (${settledLoans.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.LimeAccent,
                                        modifier = Modifier.clickable { showSettledLoans = !showSettledLoans }
                                    )
                                }
                            }
                        }
                    }
                }

                val displayedLoans = if (showSettledLoans) activeLoans + settledLoans else activeLoans
                if (displayedLoans.isEmpty()) {
                    item {
                        NerdEmptyStateCard(
                            icon = Icons.Default.Payments,
                            title = if (settledLoans.isNotEmpty()) "All loans settled" else "No loans recorded",
                            subtitle = "Tap Add to track money lent to a friend — kept separate from spending"
                        )
                    }
                } else {
                    item {
                        val loanDateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
                        val sortedLoans = remember(displayedLoans, today) {
                            displayedLoans.sortedWith(
                                compareBy<LoanEntity> { it.isSettled }
                                    .thenBy { it.dueDateIso.ifBlank { "9999-12-31" } }
                                    .thenByDescending { it.createdAtEpochMs }
                            )
                        }
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tintColor = Color(0xFF16181C),
                            tintStrength = 0.42f
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                            sortedLoans.forEachIndexed { idx, loan ->
                                val dueDate = loan.dueDateIso.takeIf { it.isNotBlank() }
                                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                                val daysUntilDue = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
                                val (statusText, statusColor) = when {
                                    loan.isSettled -> "Settled" to NerdPalette.Success
                                    daysUntilDue != null && daysUntilDue < 0L ->
                                        "Overdue ${abs(daysUntilDue)}d" to NerdPalette.Danger
                                    daysUntilDue == 0L -> "Due today" to NerdPalette.Danger
                                    daysUntilDue != null && daysUntilDue <= 3L ->
                                        "Due in ${daysUntilDue}d" to Color(0xFFFBBF24)
                                    dueDate != null -> "Due ${dueDate.format(loanDateFmt)}" to NerdPalette.TextSecondary
                                    else -> "Open" to NerdPalette.TextMuted
                                }
                                val repaidProgress = if (loan.principalMinorUnits > 0L) {
                                    (loan.repaidMinorUnits.toFloat() / loan.principalMinorUnits.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { managingLoan = loan }
                                        .padding(horizontal = 16.dp, vertical = 13.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = loan.borrowerName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (loan.isSettled) NerdPalette.TextMuted else NerdPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val subtitle = buildList {
                                                if (loan.note.isNotBlank()) add(loan.note)
                                                add("Lent ${formatFriendlyExpenseDate(loan.lentDateIso, today)}")
                                            }.joinToString(" · ")
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NerdPalette.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (loan.isSettled) {
                                                    selectedCurrency.formatMinorUnits(loan.principalMinorUnits)
                                                } else {
                                                    selectedCurrency.formatMinorUnits(loan.remainingMinorUnits)
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (loan.isSettled) NerdPalette.TextMuted else NerdPalette.TextPrimary
                                            )
                                            Text(
                                                text = statusText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor
                                            )
                                        }
                                    }

                                    if (loan.repaidMinorUnits > 0L && !loan.isSettled) {
                                        Spacer(Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { repaidProgress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                            color = NerdPalette.LimeAccent,
                                            trackColor = Color(0x1EFFFFFF),
                                            gapSize = 0.dp,
                                            drawStopIndicator = {}
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Repaid ${selectedCurrency.formatMinorUnits(loan.repaidMinorUnits)} of ${selectedCurrency.formatMinorUnits(loan.principalMinorUnits)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NerdPalette.TextSecondary
                                        )
                                    }
                                }

                                if (idx < sortedLoans.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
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

    if (showPdfModal) {
        LiquidGlassModal(
            title = "PDF Statement",
            onDismiss = { showPdfModal = false },
            confirmText = "Export $exportMonthIso PDF",
            cancelText = "Close",
            confirmAccent = true,
            onConfirm = {
                showPdfModal = false
                onExportPdf(exportMonthIso)
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Export an official Nerd-branded A4 statement sealed with SHA-256 + Keystore HMAC, or verify an existing PDF offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                GlassOutlinedPillButton(
                    text = "Verify existing PDF",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        showPdfModal = false
                        onVerifyPdf()
                    }
                )
            }
        }
    }

    if (showAddDialog) {
        var entryType by remember { mutableIntStateOf(0) }
        if (entryType == 0) {
            AddExpenseDialog(
                initialCurrency = selectedCurrency,
                showIncomeToggle = true,
                onSwitchToIncome = { entryType = 1 },
                onDismiss = { showAddDialog = false },
                onConfirm = { title, amount, currency, category, note, dateIso ->
                    onAddExpense(title, amount, currency, category, note, dateIso)
                    showAddDialog = false
                }
            )
        } else {
            var incomeTitle by remember { mutableStateOf("") }
            var incomeAmount by remember { mutableStateOf("") }
            LiquidGlassModal(
                title = "Log income (${selectedCurrency.code})",
                onDismiss = { showAddDialog = false },
                confirmText = "Save",
                confirmEnabled = incomeTitle.trim().isNotEmpty() && selectedCurrency.parseToMinorUnits(incomeAmount) != null,
                onConfirm = {
                    onAddIncome(incomeTitle, incomeAmount, selectedCurrency)
                    showAddDialog = false
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidGlassSegmentedControl(
                        options = listOf("Expense", "Income"),
                        selectedIndex = 1,
                        onSelect = { entryType = it }
                    )
                    GlisseGlassTextField(value = incomeTitle, onValueChange = { incomeTitle = it }, placeholder = "Source (e.g. Salary, Freelance)")
                    GlisseGlassTextField(
                        value = incomeAmount,
                        onValueChange = { incomeAmount = it },
                        placeholder = "Amount (${selectedCurrency.code})",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            }
        }
    }

    if (showAddLoanDialog) {
        LoanEditorDialog(
            initialCurrency = selectedCurrency,
            onDismiss = { showAddLoanDialog = false },
            onConfirm = { borrower, amount, currency, note, lentIso, dueIso ->
                onSaveLoan(0L, borrower, amount, currency, note, lentIso, dueIso)
                showAddLoanDialog = false
            }
        )
    }

    editingLoan?.let { loan ->
        val loanCurrency = SupportedCurrency.fromCode(loan.currencyCode)
        val initialAmt = if (loanCurrency.decimals == 0) {
            loan.principalMinorUnits.toString()
        } else {
            val whole = loan.principalMinorUnits / 100
            val frac = abs(loan.principalMinorUnits % 100)
            "$whole.${frac.toString().padStart(2, '0')}"
        }
        val initialLent = runCatching { LocalDate.parse(loan.lentDateIso) }.getOrDefault(today)
        val initialDue = loan.dueDateIso.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        LoanEditorDialog(
            initialCurrency = loanCurrency,
            dialogTitle = "Edit loan",
            initialBorrower = loan.borrowerName,
            initialAmount = initialAmt,
            initialNote = loan.note,
            initialLentDate = initialLent,
            initialDueDate = initialDue,
            currencyLocked = loan.repaidMinorUnits > 0L,
            onDismiss = { editingLoan = null },
            onConfirm = { borrower, amount, currency, note, lentIso, dueIso ->
                onSaveLoan(loan.id, borrower, amount, currency, note, lentIso, dueIso)
                editingLoan = null
            }
        )
    }

    managingLoan?.let { loan ->
        val loanCurrency = SupportedCurrency.fromCode(loan.currencyCode)
        var repaymentInput by remember(loan.id) { mutableStateOf("") }
        val validPayment = loanCurrency.parseToMinorUnits(repaymentInput)?.let { it > 0L } == true

        LiquidGlassModal(
            title = loan.borrowerName,
            onDismiss = { managingLoan = null },
            confirmText = if (loan.isSettled) "Done" else if (validPayment) "Record payment" else "Mark fully repaid",
            cancelText = if (loan.isSettled) null else "Close",
            confirmAccent = !loan.isSettled,
            onConfirm = {
                when {
                    loan.isSettled -> managingLoan = null
                    validPayment -> {
                        onRecordLoanRepayment(loan, repaymentInput, loanCurrency)
                        managingLoan = null
                    }
                    else -> {
                        onMarkLoanSettled(loan)
                        managingLoan = null
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (loan.isSettled) {
                        "Settled · ${loanCurrency.formatMinorUnits(loan.principalMinorUnits)}"
                    } else {
                        "Remaining ${loanCurrency.formatMinorUnits(loan.remainingMinorUnits)} of ${loanCurrency.formatMinorUnits(loan.principalMinorUnits)}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (loan.isSettled) NerdPalette.Success else NerdPalette.LimeAccent
                )
                if (loan.note.isNotBlank()) {
                    Text(loan.note, style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                }
                if (!loan.isSettled) {
                    GlisseGlassTextField(
                        value = repaymentInput,
                        onValueChange = { repaymentInput = it },
                        placeholder = "Partial repayment (${loanCurrency.code}, optional)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassOutlinedPillButton(
                        text = "Edit",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            managingLoan = null
                            editingLoan = loan
                        }
                    )
                    if (!loan.isSettled) {
                        GlassOutlinedPillButton(
                            text = "Write off",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onWriteOffLoanAsExpense(loan)
                                managingLoan = null
                            }
                        )
                    }
                }
                GlassPillButton(
                    text = "Delete loan",
                    destructive = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        managingLoan = null
                        pendingDeleteLoan = loan
                    }
                )
            }
        }
    }

    pendingDeleteLoan?.let { loan ->
        LiquidGlassDestructiveDialog(
            title = "Delete loan to ${loan.borrowerName}?",
            onDismiss = { pendingDeleteLoan = null },
            onConfirm = {
                onDeleteLoan(loan.id)
                pendingDeleteLoan = null
            }
        )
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
    showIncomeToggle: Boolean = false,
    onSwitchToIncome: () -> Unit = {},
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
            if (showIncomeToggle) {
                LiquidGlassSegmentedControl(
                    options = listOf("Expense", "Income"),
                    selectedIndex = 0,
                    onSelect = { if (it == 1) onSwitchToIncome() }
                )
            }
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

@Composable
private fun LoanEditorDialog(
    initialCurrency: SupportedCurrency,
    dialogTitle: String = "Record loan",
    initialBorrower: String = "",
    initialAmount: String = "",
    initialNote: String = "",
    initialLentDate: LocalDate = LocalDate.now(),
    initialDueDate: LocalDate? = null,
    currencyLocked: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (borrower: String, rawAmount: String, currency: SupportedCurrency, note: String, lentIso: String, dueIso: String) -> Unit
) {
    var borrower by remember { mutableStateOf(initialBorrower) }
    var amount by remember { mutableStateOf(initialAmount) }
    var currency by remember { mutableStateOf(initialCurrency) }
    var currencyMenu by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(initialNote) }
    var lentDate by remember { mutableStateOf(initialLentDate) }
    var hasDueDate by remember { mutableStateOf(initialDueDate != null) }
    var dueDate by remember { mutableStateOf(initialDueDate ?: LocalDate.now().plusDays(14)) }
    var showLentPicker by remember { mutableStateOf(false) }
    var showDuePicker by remember { mutableStateOf(false) }

    LiquidGlassModal(
        title = dialogTitle,
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmEnabled = borrower.trim().isNotEmpty() && (currency.parseToMinorUnits(amount) ?: 0L) > 0L,
        onConfirm = {
            onConfirm(
                borrower,
                amount,
                currency,
                note,
                lentDate.toString(),
                if (hasDueDate) dueDate.toString() else ""
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlisseGlassTextField(
                value = borrower,
                onValueChange = { borrower = it },
                placeholder = "Friend's name"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlisseGlassTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    placeholder = "Amount (${currency.code})",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Box {
                    GlassOutlinedPillButton(
                        text = currency.code,
                        enabled = !currencyLocked,
                        onClick = { if (!currencyLocked) currencyMenu = !currencyMenu }
                    )
                    if (!currencyLocked) {
                        LiquidGlassMenuPopup(
                            expanded = currencyMenu,
                            onDismiss = { currencyMenu = false },
                            items = SupportedCurrency.entries,
                            selectedItem = currency,
                            itemLabel = { it.code },
                            itemSublabel = { it.displayName },
                            onSelect = { currency = it }
                        )
                    }
                }
            }
            GlisseGlassTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Note (optional)"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassStretchChip(
                    text = "Lent ${lentDate}",
                    selected = showLentPicker,
                    onClick = {
                        showLentPicker = !showLentPicker
                        if (showLentPicker) showDuePicker = false
                    },
                    modifier = Modifier.weight(1f)
                )
                GlassStretchChip(
                    text = if (hasDueDate) "Due $dueDate" else "+ Due date",
                    selected = hasDueDate || showDuePicker,
                    onClick = {
                        if (!hasDueDate) {
                            hasDueDate = true
                            showDuePicker = true
                            showLentPicker = false
                        } else {
                            showDuePicker = !showDuePicker
                            if (showDuePicker) showLentPicker = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            if (showLentPicker) {
                InlineLiquidGlassDatePicker(
                    selectedDate = lentDate,
                    onSelectDate = { lentDate = it }
                )
            }
            if (hasDueDate && showDuePicker) {
                InlineLiquidGlassDatePicker(
                    selectedDate = dueDate,
                    maxDate = LocalDate.now().plusYears(5),
                    onSelectDate = { dueDate = it }
                )
                Text(
                    text = "Remove due date",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.Danger,
                    modifier = Modifier.clickable {
                        hasDueDate = false
                        showDuePicker = false
                    }
                )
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
