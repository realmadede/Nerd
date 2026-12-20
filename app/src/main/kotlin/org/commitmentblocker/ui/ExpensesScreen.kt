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
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.ui.unit.dp
import org.commitmentblocker.expenses.ExpenseCategories
import org.commitmentblocker.expenses.NerdPdfExporter
import org.commitmentblocker.expenses.PdfExportResult
import org.commitmentblocker.expenses.PdfVerificationResult
import org.commitmentblocker.expenses.PdfVerificationStatus
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassDestructiveDialog
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassMenuPopup
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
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
    onSelectCurrency: (SupportedCurrency) -> Unit,
    onAddExpense: (title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String) -> Unit,
    onUpdateExpense: (existing: ExpenseEntity, title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onAddIncome: (title: String, rawAmount: String, currency: SupportedCurrency) -> Unit,
    onDeleteIncome: (Long) -> Unit,
    onSetMonthlyBudget: (rawLimit: String, currency: SupportedCurrency) -> Unit,
    onAddRecurringExpense: (title: String, rawAmount: String, currency: SupportedCurrency, category: String, dayOfMonth: Int) -> Unit,
    onDeleteRecurringExpense: (Long) -> Unit,
    onExportPdf: (monthIso: String) -> Unit,
    onClearPdfExportResult: () -> Unit,
    onVerifyPdf: () -> Unit,
    onDismissPdfVerification: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showIncomeDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showRecurringDialog by remember { mutableStateOf(false) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }
    var pendingDeleteExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var pendingDeleteIncome by remember { mutableStateOf<IncomeEntity?>(null) }
    var pendingDeleteRecurring by remember { mutableStateOf<RecurringExpenseEntity?>(null) }
    val currentMonth = remember { YearMonth.now() }
    var selectedMonth by remember { mutableStateOf(currentMonth) }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US) }

    LaunchedEffect(lastPdfExportResult) {
        if (lastPdfExportResult != null) {
            kotlinx.coroutines.delay(4_000L)
            onClearPdfExportResult()
        }
    }

    val monthPrefix = selectedMonth.toString() // YYYY-MM
    val filtered = remember(expenses, selectedCurrency, monthPrefix) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.startsWith(monthPrefix)
        }
    }
    val filteredIncomes = remember(incomes, selectedCurrency, monthPrefix) {
        incomes.filter {
            it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) &&
                it.localDateIso.startsWith(monthPrefix)
        }
    }
    val todayIso = remember { LocalDate.now().toString() }

    val todayTotal = remember(filtered, todayIso) {
        filtered.filter { it.localDateIso == todayIso }.sumOf { it.amountMinorUnits }
    }
    val monthTotal = remember(filtered) {
        filtered.sumOf { it.amountMinorUnits }
    }
    val monthIncomeTotal = remember(filteredIncomes) {
        filteredIncomes.sumOf { it.amountMinorUnits }
    }
    val monthBudgetCap = remember(budgets, selectedCurrency) {
        budgets.firstOrNull {
            it.currencyCode.equals(selectedCurrency.code, true) && it.category == NerdPdfExporter.TOTAL_BUDGET_KEY
        }?.monthlyLimitMinorUnits
    }
    val netBalance = monthIncomeTotal - monthTotal
    val currencyRecurring = remember(recurringExpenses, selectedCurrency) {
        recurringExpenses.filter { it.currencyCode.equals(selectedCurrency.code, true) }
    }
    val categoryTotals = remember(filtered, monthPrefix) {
        filtered
            .filter { it.localDateIso.startsWith(monthPrefix) }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountMinorUnits } }
            .entries
            .sortedByDescending { it.value }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + clean currency dropdown (lands on TZS automatically, no hardcoded "Default")
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Expenses",
                    style = MaterialTheme.typography.headlineLarge,
                    color = NerdPalette.TextPrimary
                )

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

        // Month Switcher: < December 2026 >
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        size = 34.dp,
                        onClick = { selectedMonth = selectedMonth.minusMonths(1) }
                    ) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month", modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = selectedMonth.format(monthFormatter),
                        style = MaterialTheme.typography.titleSmall,
                        color = NerdPalette.TextPrimary
                    )
                    LiquidGlassIconButton(
                        size = 34.dp,
                        enabled = selectedMonth.isBefore(currentMonth),
                        onClick = { selectedMonth = selectedMonth.plusMonths(1) }
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next month",
                            modifier = Modifier.size(18.dp),
                            tint = if (selectedMonth.isBefore(currentMonth)) NerdPalette.TextPrimary else NerdPalette.TextMuted
                        )
                    }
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
                GlassOutlinedPillButton(text = "Recurring", onClick = { showRecurringDialog = true })
                GlassOutlinedPillButton(text = "Export PDF", onClick = { onExportPdf(monthPrefix) })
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
                            Text("This month", style = MaterialTheme.typography.bodySmall, color = NerdPalette.TextSecondary)
                            Spacer(Modifier.height(6.dp))
                            Text(selectedCurrency.formatMinorUnits(monthTotal), style = MaterialTheme.typography.titleLarge)
                            if (monthIncomeTotal > 0L) {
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
                            if (monthIncomeTotal > 0L) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Income: ${selectedCurrency.formatMinorUnits(monthIncomeTotal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextSecondary
                                )
                            }
                        }
                    }
                }

                if (monthBudgetCap != null && monthBudgetCap > 0L) {
                    val ratio = (monthTotal.toFloat() / monthBudgetCap.toFloat()).coerceIn(0f, 1f)
                    val overBudget = monthTotal > monthBudgetCap
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Monthly budget", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${selectedCurrency.formatMinorUnits(monthTotal)} / ${selectedCurrency.formatMinorUnits(monthBudgetCap)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (overBudget) NerdPalette.Danger else NerdPalette.LimeAccent
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp),
                                color = if (overBudget) NerdPalette.Danger else NerdPalette.LimeAccent,
                                trackColor = Color(0x1EFFFFFF)
                            )
                        }
                    }
                }
            }
        }

        if (currencyRecurring.isNotEmpty()) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Recurring bills", style = MaterialTheme.typography.titleSmall)
                        currencyRecurring.forEach { rec ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Day ${rec.dayOfMonth} · ${rec.category}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                Text(selectedCurrency.formatMinorUnits(rec.amountMinorUnits), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.width(8.dp))
                                LiquidGlassIconButton(
                                    size = 32.dp,
                                    onClick = { pendingDeleteRecurring = rec }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete recurring", modifier = Modifier.size(16.dp), tint = NerdPalette.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Logged Income entries for the selected month (with delete)
        if (filteredIncomes.isNotEmpty()) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Income", style = MaterialTheme.typography.titleSmall)
                        filteredIncomes.forEach { inc ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(inc.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        inc.localDateIso,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                Text(
                                    "+${selectedCurrency.formatMinorUnits(inc.amountMinorUnits)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NerdPalette.LimeAccent
                                )
                                Spacer(Modifier.width(8.dp))
                                LiquidGlassIconButton(
                                    size = 32.dp,
                                    onClick = { pendingDeleteIncome = inc }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete income", modifier = Modifier.size(16.dp), tint = NerdPalette.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Category breakdown
        if (categoryTotals.isNotEmpty() && monthTotal > 0L) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("By category", style = MaterialTheme.typography.titleMedium)
                        categoryTotals.forEachIndexed { idx, (cat, total) ->
                            val ratio = (total.toFloat() / monthTotal.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(cat, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = selectedCurrency.formatMinorUnits(total),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NerdPalette.TextSecondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp),
                                    color = if (idx == 0) NerdPalette.LimeAccent else Color(0x55FFFFFF),
                                    trackColor = Color(0x1AFFFFFF)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Recent entries",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (filtered.isEmpty()) {
            item {
                NerdEmptyStateCard(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "No ${selectedCurrency.code} expenses logged yet"
                )
            }
        } else {
            items(filtered, key = { it.id }) { expense ->
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingExpense = expense },
                    cornerRadius = 18.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(expense.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${expense.category} · ${expense.localDateIso}" +
                                    if (expense.note.isNotBlank()) " · ${expense.note}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = selectedCurrency.formatMinorUnits(expense.amountMinorUnits),
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        LiquidGlassIconButton(
                            size = 34.dp,
                            onClick = { pendingDeleteExpense = expense }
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
            }
        }
    }

    if (showAddDialog) {
        AddExpenseDialog(
            initialCurrency = selectedCurrency,
            onDismiss = { showAddDialog = false },
            onConfirm = { title, amount, currency, category, note ->
                onAddExpense(title, amount, currency, category, note)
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
        AddExpenseDialog(
            initialCurrency = expCurrency,
            dialogTitle = "Edit expense",
            initialTitle = exp.title,
            initialAmount = initialAmt,
            initialCategory = exp.category,
            initialNote = exp.note,
            onDismiss = { editingExpense = null },
            onConfirm = { title, amount, currency, category, note ->
                onUpdateExpense(exp, title, amount, currency, category, note)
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

    if (showBudgetDialog) {
        var limit by remember { mutableStateOf("") }
        LiquidGlassModal(
            title = "Monthly budget (${selectedCurrency.code})",
            onDismiss = { showBudgetDialog = false },
            confirmText = "Save",
            confirmEnabled = selectedCurrency.parseToMinorUnits(limit) != null,
            onConfirm = {
                onSetMonthlyBudget(limit, selectedCurrency)
                showBudgetDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = limit,
                onValueChange = { limit = it },
                placeholder = "Monthly cap (${selectedCurrency.code})",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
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

    if (showRecurringDialog) {
        var title by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var day by remember { mutableStateOf("1") }
        LiquidGlassModal(
            title = "Recurring bill (${selectedCurrency.code})",
            onDismiss = { showRecurringDialog = false },
            confirmText = "Save",
            confirmEnabled = title.trim().isNotEmpty() && selectedCurrency.parseToMinorUnits(amount) != null,
            onConfirm = {
                onAddRecurringExpense(title, amount, selectedCurrency, "Bills", day.toIntOrNull() ?: 1)
                showRecurringDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlisseGlassTextField(value = title, onValueChange = { title = it }, placeholder = "Bill name (e.g. Internet)")
                GlisseGlassTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    placeholder = "Amount (${selectedCurrency.code})",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                GlisseGlassTextField(
                    value = day,
                    onValueChange = { day = it.filter { ch -> ch.isDigit() } },
                    placeholder = "Day of month (1-28)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        }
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
    onDismiss: () -> Unit,
    onConfirm: (String, String, SupportedCurrency, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var amount by remember { mutableStateOf(initialAmount) }
    var currency by remember { mutableStateOf(initialCurrency) }
    var currencyDropdown by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(initialCategory) }
    var note by remember { mutableStateOf(initialNote) }

    LiquidGlassModal(
        title = dialogTitle,
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmEnabled = title.trim().isNotEmpty() && currency.parseToMinorUnits(amount) != null,
        onConfirm = { onConfirm(title, amount, currency, category, note) }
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
        }
    }
}
