package org.commitmentblocker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.commitmentblocker.analytics.UsageSessionSummary
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.expenses.NerdPdfExporter
import org.commitmentblocker.expenses.SubscriptionReminderMath
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Card 1: Tracked App Usage & Opens (Today + 7-Day Screen-Time Trend)
 */
@Composable
fun TrackedAppUsageInsightsCard(
    commitment: Commitment,
    todayUsage: List<DailyAppUsage>,
    historicalUsage: List<DailyAppUsage>,
    resolveLabel: (String) -> String
) {
    val today = remember { LocalDate.now() }
    val usageByPkg = remember(todayUsage) { todayUsage.associateBy { it.packageName } }
    val last7Bars = remember(historicalUsage, today) {
        (6 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            val iso = d.toString()
            val mins = historicalUsage
                .filter { it.localDateIso == iso }
                .sumOf { it.usedMillis } / 60_000f
            d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US) to mins
        }
    }
    val todayTotalMins = remember(todayUsage) { (todayUsage.sumOf { it.usedMillis } / 60_000L).toInt() }
    val totalBlockedAttempts = remember(todayUsage) { todayUsage.sumOf { it.suspendedAttempts } }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF16181C),
        tintStrength = 0.42f
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Tracked app usage", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (totalBlockedAttempts > 0) {
                            "${todayTotalMins}m today · $totalBlockedAttempts blocked attempts"
                        } else {
                            "${todayTotalMins}m across ${commitment.apps.size} tracked apps today"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }

            commitment.apps.forEach { rule ->
                val usage = usageByPkg[rule.packageName]
                val usedMin = ((usage?.usedMillis ?: 0L) / 60_000L).toInt()
                val opens = usage?.openCount ?: 0
                val ratio = (usedMin.toFloat() / rule.dailyLimitMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
                val limitHit = usage?.isLimitReached == true

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(resolveLabel(rule.packageName), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "$usedMin / ${rule.dailyLimitMinutes}m · $opens opens",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (limitHit) NerdPalette.Danger else NerdPalette.TextSecondary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = if (limitHit) NerdPalette.Danger else NerdPalette.LimeAccent,
                        trackColor = Color(0x1EFFFFFF),
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            Text("7-day tracked screen time", style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextSecondary)
            SingleAccentBarChart(
                bars = last7Bars,
                highlightIndex = last7Bars.lastIndex
            )
        }
    }
}

/**
 * Card 2: 8-Week (56-Day) Discipline & Habit Consistency Heatmap (Compact 14x4 GitHub Grid)
 */
@Composable
fun DisciplineHeatmapCard(
    focusSessions: List<FocusSessionEntity>,
    historicalUsage: List<DailyAppUsage>,
    habits: List<DailyHabitEntity>
) {
    val today = remember { LocalDate.now() }
    val days = remember(today, focusSessions, historicalUsage, habits) {
        (55 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            val iso = d.toString()
            val focusMins = (focusSessions.filter { it.localDateIso == iso }.sumOf { it.completedMillis } / 60_000L).toInt()
            val habitHit = habits.any { it.lastCompletedDateIso == iso }
            val shieldDay = historicalUsage.filter { it.localDateIso == iso }
            val shieldClean = shieldDay.isNotEmpty() && shieldDay.none { it.isLimitReached }

            val level = when {
                focusMins >= 45 || (focusMins >= 20 && (habitHit || shieldClean)) -> 3
                focusMins >= 15 || (habitHit && shieldClean) -> 2
                focusMins > 0 || habitHit || shieldClean -> 1
                else -> 0
            }
            d to level
        }
    }
    val activeDays = remember(days) { days.count { it.second > 0 } }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF16181C),
        tintStrength = 0.42f
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("8-week consistency", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Shield, Focus & Habits activity",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
                Text(
                    text = "$activeDays / 56 days",
                    style = MaterialTheme.typography.labelLarge,
                    color = NerdPalette.LimeAccent
                )
            }

            // Compact GitHub-style 14x4 micro-square grid (56 days / 8 weeks)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                for (row in 0 until 4) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (col in 0 until 14) {
                            val idx = row * 14 + col
                            val (date, level) = days[idx]
                            val isToday = date == today
                            val fillColor = when (level) {
                                3 -> NerdPalette.LimeAccent
                                2 -> Color(0xA61D9BF0)
                                1 -> Color(0x4A1D9BF0)
                                else -> Color(0x18FFFFFF)
                            }
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(fillColor)
                                    .then(
                                        if (isToday) Modifier.border(1.dp, Color.White, RoundedCornerShape(4.dp))
                                        else Modifier
                                    )
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("8 weeks ago", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Less", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextMuted)
                    listOf(Color(0x16FFFFFF), Color(0x4A1D9BF0), Color(0xA61D9BF0), NerdPalette.LimeAccent).forEach { c ->
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c))
                    }
                    Text("More", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextMuted)
                }
                Text("Today", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextMuted)
            }
        }
    }
}

/**
 * Card 3: 24-Hour Peak Hours Curve (Focus vs. Distraction)
 */
@Composable
fun CircadianActivityCard(
    focusSessions: List<FocusSessionEntity>,
    usageSessions: List<UsageSessionSummary>,
    historicalUsage: List<DailyAppUsage>,
    timezoneId: String,
    usageTrackingAvailable: Boolean
) {
    val haptic = LocalHapticFeedback.current
    val zone = remember(timezoneId) { ZoneId.of(timezoneId) }
    var today by remember(zone) { mutableStateOf(LocalDate.now(zone)) }
    LaunchedEffect(zone) {
        while (true) {
            delay(60_000L)
            today = LocalDate.now(zone)
        }
    }
    val activity = remember(focusSessions, usageSessions, historicalUsage, today, zone, usageTrackingAvailable) {
        calculateCircadianActivityData(
            focusSessions = focusSessions,
            usageSessions = usageSessions,
            dailyUsage = historicalUsage,
            today = today,
            zone = zone,
            usageTrackingAvailableToday = usageTrackingAvailable
        )
    }
    var selectedPeriod by remember { mutableIntStateOf(0) }
    val selectedSeries = if (selectedPeriod == 0) activity.today else activity.lastSevenDays
    val focusByHour = selectedSeries.focusMinutesByHour
    val appByHour = selectedSeries.trackedAppMinutesByHour
    val hasTrackedAppData = selectedSeries.hasTrackedAppData
    var inspectedHour by remember { mutableIntStateOf(-1) }
    val subtitle = when {
        selectedPeriod == 0 && !usageTrackingAvailable -> "Today · app tracking unavailable"
        selectedPeriod == 0 && !hasTrackedAppData -> "Today · no app data available"
        selectedPeriod == 0 -> "Today · minutes per hour · Tap to inspect"
        !hasTrackedAppData -> "Last 7 days · no app data recorded"
        else -> "7-day average · app data on ${activity.trackedAppDaysInLastSeven} days"
    }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = NerdPalette.IndigoGlassTint,
        tintStrength = 0.34f
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "24-hour rhythm",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassSegmentedControl(
                    options = listOf("Today", "7 days"),
                    selectedIndex = selectedPeriod,
                    onSelect = {
                        selectedPeriod = it
                        inspectedHour = -1
                    },
                    modifier = Modifier.width(148.dp)
                )
            }
            Column {
                Text(
                    text = if (inspectedHour in 0..23) {
                        val unit = if (selectedPeriod == 0) "m" else "m/day"
                        val appValue = when {
                            hasTrackedAppData -> "${"%.1f".format(Locale.US, appByHour[inspectedHour])}$unit"
                            selectedPeriod == 0 && !usageTrackingAvailable -> "tracking unavailable"
                            else -> "no data"
                        }
                        "%02d:00 · Focus ${"%.1f".format(Locale.US, focusByHour[inspectedHour])}$unit · Apps $appValue"
                            .format(inspectedHour)
                    } else {
                        subtitle
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inspectedHour >= 0) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val hr = ((offset.x / size.width.toFloat()) * 23f).roundToInt().coerceIn(0, 23)
                            inspectedHour = hr
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = { inspectedHour = -1 },
                            onDragCancel = { inspectedHour = -1 }
                        ) { change, _ ->
                            change.consume()
                            val hr = ((change.position.x / size.width.toFloat()) * 23f).roundToInt().coerceIn(0, 23)
                            if (hr != inspectedHour) {
                                inspectedHour = hr
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
            ) {
                val maxVal = activity.sharedScaleMaximum
                val padTop = 8.dp.toPx()
                val padBottom = 8.dp.toPx()
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(20f)
                val stepX = size.width / 23f

                // Baseline
                drawLine(
                    color = Color(0x1EFFFFFF),
                    start = Offset(0f, padTop + chartH),
                    end = Offset(size.width, padTop + chartH),
                    strokeWidth = 1f
                )

                fun drawSmoothSeries(values: List<Float>, lineColor: Color, fillColor: Color) {
                    val pts = (0..23).map { hr ->
                        Offset(hr * stepX, padTop + chartH * (1f - (values[hr] / maxVal).coerceIn(0f, 1f)))
                    }
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until pts.lastIndex) {
                            val p0 = pts[(i - 1).coerceAtLeast(0)]
                            val p1 = pts[i]
                            val p2 = pts[i + 1]
                            val p3 = pts[(i + 2).coerceAtMost(pts.lastIndex)]
                            val cp1x = p1.x + (p2.x - p0.x) / 6f
                            val cp1y = (p1.y + (p2.y - p0.y) / 6f).coerceIn(padTop, padTop + chartH)
                            val cp2x = p2.x - (p3.x - p1.x) / 6f
                            val cp2y = (p2.y - (p3.y - p1.y) / 6f).coerceIn(padTop, padTop + chartH)
                            cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
                        }
                    }
                    val fill = Path().apply {
                        addPath(path)
                        lineTo(pts.last().x, padTop + chartH)
                        lineTo(pts.first().x, padTop + chartH)
                        close()
                    }
                    drawPath(
                        path = fill,
                        brush = Brush.verticalGradient(listOf(fillColor, Color.Transparent), padTop, padTop + chartH)
                    )
                    drawPath(path = path, color = lineColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
                }

                drawSmoothSeries(focusByHour, NerdPalette.LimeAccent, Color(0x441D9BF0))
                if (hasTrackedAppData) {
                    drawSmoothSeries(appByHour, Color(0xFFFB7185), Color(0x36FB7185))
                }

                if (inspectedHour in 0..23) {
                    val ix = inspectedHour * stepX
                    drawLine(Color(0x80FFFFFF), Offset(ix, padTop), Offset(ix, padTop + chartH), strokeWidth = 1.5f)
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach { lbl ->
                    Text(
                        text = lbl,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextMuted
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(NerdPalette.LimeAccent))
                    Text("Focus", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(
                            if (hasTrackedAppData) Color(0xFFFB7185) else NerdPalette.TextMuted
                        )
                    )
                    Text(
                        if (hasTrackedAppData) "Tracked apps" else "Tracked apps · no data",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        }
    }
}

/**
 * Card 4: Habit Streaks & Today's Progress
 */
@Composable
fun HabitStreaksInsightsCard(habits: List<DailyHabitEntity>) {
    val today = remember { LocalDate.now() }
    val todayIso = remember(today) { today.toString() }
    val yesterdayIso = remember(today) { today.minusDays(1).toString() }
    fun liveStreak(habit: DailyHabitEntity): Int =
        if (habit.lastCompletedDateIso == todayIso || habit.lastCompletedDateIso == yesterdayIso) {
            habit.currentStreak
        } else {
            0
        }
    val doneToday = remember(habits, todayIso) { habits.count { it.lastCompletedDateIso == todayIso } }
    val bestStreak = remember(habits, todayIso, yesterdayIso) { habits.maxOfOrNull { liveStreak(it) } ?: 0 }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF16181C),
        tintStrength = 0.42f
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Habit streaks", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (habits.isEmpty()) "Add daily habits on the Focus tab" else "$doneToday of ${habits.size} done today",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                }
                if (bestStreak > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp), tint = NerdPalette.LimeAccent)
                        Text("Best ${bestStreak}d", style = MaterialTheme.typography.labelMedium, color = NerdPalette.LimeAccent)
                    }
                }
            }

            if (habits.isNotEmpty()) {
                habits.sortedByDescending { liveStreak(it) }.take(5).forEach { habit ->
                    val completedToday = habit.lastCompletedDateIso == todayIso
                    val streak = liveStreak(habit)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (completedToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (completedToday) NerdPalette.LimeAccent else NerdPalette.TextMuted
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = habit.title,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${streak}d streak",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (streak > 0) NerdPalette.LimeAccent else NerdPalette.TextMuted
                        )
                    }
                }
            }
        }
    }
}

/**
 * Card 5: Financial Pulse Snapshot (Monthly Budget Pace, Net Cashflow, Upcoming Renewals)
 */
@Composable
fun FinancialPulseInsightsCard(
    selectedCurrency: SupportedCurrency,
    expenses: List<ExpenseEntity>,
    incomes: List<IncomeEntity>,
    budgets: List<ExpenseBudgetEntity>,
    subscriptions: List<RecurringExpenseEntity>
) {
    val today = remember { LocalDate.now() }
    val monthPrefix = remember(today) { today.toString().substring(0, 7) }

    val monthSpend = remember(expenses, selectedCurrency, monthPrefix) {
        expenses.filter {
            it.currencyCode.equals(selectedCurrency.code, true) && it.localDateIso.startsWith(monthPrefix)
        }.sumOf { it.amountMinorUnits }
    }
    val monthIncome = remember(incomes, selectedCurrency, monthPrefix) {
        incomes.filter {
            it.currencyCode.equals(selectedCurrency.code, true) && it.localDateIso.startsWith(monthPrefix)
        }.sumOf { it.amountMinorUnits }
    }
    val monthBudget = remember(budgets, selectedCurrency) {
        budgets.firstOrNull {
            it.currencyCode.equals(selectedCurrency.code, true) && it.category == NerdPdfExporter.TOTAL_BUDGET_KEY
        }?.monthlyLimitMinorUnits
    }
    val upcomingSubs = remember(subscriptions, selectedCurrency, today) {
        subscriptions
            .filter { it.currencyCode.equals(selectedCurrency.code, true) }
            .mapNotNull { sub ->
                val next = runCatching { LocalDate.parse(sub.nextRenewalDateIso) }.getOrNull()
                    ?: SubscriptionReminderMath.computeNextRenewalDate(
                        startDate = runCatching { LocalDate.parse(sub.startDateIso) }.getOrDefault(today),
                        cycleDays = sub.billingCycleDays,
                        today = today
                    )
                val days = ChronoUnit.DAYS.between(today, next)
                if (days in 0L..7L) sub to days else null
            }
            .sortedBy { it.second }
    }
    val net = monthIncome - monthSpend

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = NerdPalette.AmberGlassTint,
        tintStrength = 0.32f
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp), tint = NerdPalette.LimeAccent)
                    Text("Financial pulse", style = MaterialTheme.typography.titleMedium)
                }
                Text(selectedCurrency.code, style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextSecondary)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Month spend", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
                    Text(selectedCurrency.formatMinorUnits(monthSpend), style = MaterialTheme.typography.titleMedium)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (monthIncome > 0L) "Net cashflow" else "Budget cap",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextSecondary
                    )
                    Text(
                        text = when {
                            monthIncome > 0L -> "${if (net < 0) "-" else "+"}${selectedCurrency.formatMinorUnits(abs(net))}"
                            monthBudget != null -> selectedCurrency.formatMinorUnits(monthBudget)
                            else -> "Not set"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (monthIncome > 0L && net < 0) NerdPalette.Danger else NerdPalette.LimeAccent
                    )
                }
            }

            if (monthBudget != null && monthBudget > 0L) {
                val ratio = (monthSpend.toFloat() / monthBudget.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = if (monthSpend > monthBudget) NerdPalette.Danger else NerdPalette.LimeAccent,
                    trackColor = Color(0x1EFFFFFF),
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }

            val renewalLine = if (upcomingSubs.isNotEmpty()) {
                val (soonest, days) = upcomingSubs.first()
                val whenText = if (days == 0L) "today" else "in ${days}d"
                "Upcoming: ${soonest.title} renews $whenText (${selectedCurrency.formatMinorUnits(soonest.amountMinorUnits)})"
            } else {
                "No subscription renewals in the next 7 days"
            }
            Text(
                text = renewalLine,
                style = MaterialTheme.typography.labelSmall,
                color = if (upcomingSubs.isNotEmpty()) Color(0xFFFBBF24) else NerdPalette.TextSecondary
            )
        }
    }
}
