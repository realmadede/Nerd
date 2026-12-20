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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.LocalDate

@Composable
fun ExpensesScreen(
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    onSelectCurrency: (SupportedCurrency) -> Unit,
    onAddExpense: (title: String, rawAmount: String, currency: SupportedCurrency, category: String, note: String) -> Unit,
    onDeleteExpense: (Long) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }

    val filtered = remember(expenses, selectedCurrency) {
        expenses.filter { it.currencyCode.equals(selectedCurrency.code, ignoreCase = true) }
    }
    val todayIso = remember { LocalDate.now().toString() }
    val monthPrefix = remember(todayIso) { todayIso.substring(0, 7) }

    val todayTotal = remember(filtered, todayIso) {
        filtered.filter { it.localDateIso == todayIso }.sumOf { it.amountMinorUnits }
    }
    val monthTotal = remember(filtered, monthPrefix) {
        filtered.filter { it.localDateIso.startsWith(monthPrefix) }.sumOf { it.amountMinorUnits }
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
                        LiquidGlassSurface(
                            modifier = Modifier
                                .height(38.dp)
                                .clickable { currencyMenuExpanded = true },
                            cornerRadius = 19.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedCurrency.code,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NerdPalette.TextPrimary
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Select currency",
                                    modifier = Modifier.size(16.dp),
                                    tint = NerdPalette.TextSecondary
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = currencyMenuExpanded,
                            onDismissRequest = { currencyMenuExpanded = false }
                        ) {
                            SupportedCurrency.entries.forEach { currency ->
                                DropdownMenuItem(
                                    text = {
                                        Text("${currency.code} · ${currency.displayName}")
                                    },
                                    onClick = {
                                        onSelectCurrency(currency)
                                        currencyMenuExpanded = false
                                    }
                                )
                            }
                        }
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

        // Glass summary cards
        item {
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
                        Text(
                            text = "This month",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = selectedCurrency.formatMinorUnits(monthTotal),
                            style = MaterialTheme.typography.titleLarge,
                            color = NerdPalette.TextPrimary
                        )
                    }
                }
                LiquidGlassSurface(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 20.dp,
                    tintColor = NerdPalette.AmberGlassTint,
                    tintStrength = 0.35f
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = selectedCurrency.formatMinorUnits(todayTotal),
                            style = MaterialTheme.typography.titleLarge,
                            color = NerdPalette.LimeAccent
                        )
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
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Text(
                        text = "No ${selectedCurrency.code} expenses logged yet. All records stay on this device.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { expense ->
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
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
                        IconButton(onClick = { onDeleteExpense(expense.id) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete expense",
                                modifier = Modifier.size(18.dp),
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
}

@Composable
private fun AddExpenseDialog(
    initialCurrency: SupportedCurrency,
    onDismiss: () -> Unit,
    onConfirm: (String, String, SupportedCurrency, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(initialCurrency) }
    var currencyDropdown by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(ExpenseCategories.ALL.first()) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log expense") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        LiquidGlassSurface(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable { currencyDropdown = true },
                            cornerRadius = 14.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(currency.code, style = MaterialTheme.typography.labelLarge)
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = currencyDropdown,
                            onDismissRequest = { currencyDropdown = false }
                        ) {
                            SupportedCurrency.entries.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("${c.code} · ${c.displayName}") },
                                    onClick = {
                                        currency = c
                                        currencyDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExpenseCategories.ALL.forEach { cat ->
                        val selected = cat == category
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) NerdPalette.LimeAccent else Color(0x22FFFFFF))
                                .clickable { category = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) NerdPalette.ObsidianBg else NerdPalette.TextPrimary
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            GlassPillButton(
                text = "Save",
                onClick = { onConfirm(title, amount, currency, category, note) },
                enabled = title.trim().isNotEmpty() && currency.parseToMinorUnits(amount) != null
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
