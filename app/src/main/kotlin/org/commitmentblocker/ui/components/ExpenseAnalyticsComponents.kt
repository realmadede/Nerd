package org.commitmentblocker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ExpensePeriod(val label: String) {
    THIS_WEEK("This Week"),
    LAST_WEEK("Last Week"),
    THIS_MONTH("This Month"),
    LAST_MONTH("Last Month"),
    LAST_90_DAYS("Last 90 Days");

    fun dateRange(today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> = when (this) {
        THIS_WEEK -> {
            val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            start to start.plusDays(6)
        }
        LAST_WEEK -> {
            val thisStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val prevStart = thisStart.minusWeeks(1)
            prevStart to prevStart.plusDays(6)
        }
        THIS_MONTH -> {
            val ym = YearMonth.from(today)
            ym.atDay(1) to ym.atEndOfMonth()
        }
        LAST_MONTH -> {
            val ym = YearMonth.from(today).minusMonths(1)
            ym.atDay(1) to ym.atEndOfMonth()
        }
        LAST_90_DAYS -> {
            today.minusDays(89) to today
        }
    }

    fun previousDateRange(today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> {
        val (start, end) = dateRange(today)
        val spanDays = ChronoUnit.DAYS.between(start, end) + 1
        return start.minusDays(spanDays) to start.minusDays(1)
    }

    fun shortSubtitle(today: LocalDate = LocalDate.now()): String {
        val (start, end) = dateRange(today)
        val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
        return "${start.format(fmt)} – ${end.format(fmt)}"
    }
}

data class SpendTrajectoryAnalysis(
    val dates: List<LocalDate>,
    val dailySpend: List<Double>,
    val cumulativeSpend: List<Double>,
    val elapsedCount: Int,
    val slopePerDay: Double,          // OLS burn-rate velocity b
    val intercept: Double,            // OLS intercept a
    val rSquared: Double,             // Goodness-of-fit R² in [0, 1]
    val dailySigma: Double,           // Sample standard deviation σ of daily spend
    val projectedEndTotal: Double     // OLS end-of-period projection ŷ(T)
)

/**
 * Pure quantitative finance & statistics helpers for Expenses charts:
 * - Ordinary Least Squares (OLS) linear regression + R²
 * - Sample standard deviation σ + random-walk √Δt volatility band
 * - Normalized Shannon entropy concentration index for category share
 */
object ExpenseQuantitativeMath {

    fun computeTrajectory(
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        today: LocalDate,
        dailyTotalsMinor: Map<LocalDate, Long>
    ): SpendTrajectoryAnalysis {
        val totalDays = (ChronoUnit.DAYS.between(rangeStart, rangeEnd).toInt() + 1).coerceAtLeast(1)
        val dates = (0 until totalDays).map { rangeStart.plusDays(it.toLong()) }
        val dailySpend = dates.map { (dailyTotalsMinor[it] ?: 0L).toDouble() }

        val elapsedCount = when {
            today.isBefore(rangeStart) -> 1
            today.isAfter(rangeEnd) -> totalDays
            else -> (ChronoUnit.DAYS.between(rangeStart, today).toInt() + 1).coerceIn(1, totalDays)
        }

        val cumulative = ArrayList<Double>(totalDays)
        var running = 0.0
        for (i in 0 until totalDays) {
            if (i < elapsedCount) {
                running += dailySpend[i]
            }
            cumulative += running
        }

        // OLS Linear Regression on (t = 0..elapsedCount-1, y = cumulative[t])
        val n = elapsedCount
        val xs = (0 until n).map { it.toDouble() }
        val ys = cumulative.take(n)
        val meanX = xs.average()
        val meanY = ys.average()

        var sxx = 0.0
        var sxy = 0.0
        var syy = 0.0
        for (i in 0 until n) {
            val dx = xs[i] - meanX
            val dy = ys[i] - meanY
            sxx += dx * dx
            sxy += dx * dy
            syy += dy * dy
        }

        val slope = if (sxx > 1e-9) (sxy / sxx).coerceAtLeast(0.0) else 0.0
        val intercept = (meanY - slope * meanX).coerceAtLeast(0.0)

        val rSquared = if (syy > 1e-9 && sxx > 1e-9) {
            var ssRes = 0.0
            for (i in 0 until n) {
                val pred = intercept + slope * xs[i]
                val err = ys[i] - pred
                ssRes += err * err
            }
            (1.0 - ssRes / syy).coerceIn(0.0, 1.0)
        } else {
            0.0
        }

        // Sample standard deviation σ of daily spend over elapsed days
        val elapsedDaily = dailySpend.take(n)
        val meanDaily = if (elapsedDaily.isNotEmpty()) elapsedDaily.average() else 0.0
        val dailySigma = if (n >= 2) {
            val variance = elapsedDaily.sumOf { (it - meanDaily) * (it - meanDaily) } / (n - 1).toDouble()
            sqrt(variance.coerceAtLeast(0.0))
        } else {
            0.0
        }

        val currentTotal = cumulative[elapsedCount - 1]
        val remainingDays = (totalDays - elapsedCount).coerceAtLeast(0)
        val projectedEnd = max(currentTotal, currentTotal + slope * remainingDays)

        return SpendTrajectoryAnalysis(
            dates = dates,
            dailySpend = dailySpend,
            cumulativeSpend = cumulative,
            elapsedCount = elapsedCount,
            slopePerDay = slope,
            intercept = intercept,
            rSquared = rSquared,
            dailySigma = dailySigma,
            projectedEndTotal = projectedEnd
        )
    }

    /**
     * Normalized Shannon concentration index in [0.0, 1.0]:
     * 0.0 = perfectly even spend across categories, 1.0 = 100% concentrated in one category.
     */
    fun categoryConcentrationIndex(totals: List<Long>): Double {
        val positive = totals.filter { it > 0L }
        if (positive.size <= 1) return if (positive.size == 1) 1.0 else 0.0
        val sum = positive.sum().toDouble()
        val entropy = positive.sumOf { v ->
            val p = v / sum
            -p * ln(p)
        }
        val maxEntropy = ln(positive.size.toDouble())
        return if (maxEntropy > 1e-9) (1.0 - entropy / maxEntropy).coerceIn(0.0, 1.0) else 0.0
    }
}

/**
 * Inline Liquid Glass Date Selector with Today / Yesterday quick chips + expandable
 * monthly calendar grid so users can log or edit expenses for any past date.
 */
@Composable
fun InlineLiquidGlassDatePicker(
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    maxDate: LocalDate = LocalDate.now()
) {
    val haptic = LocalHapticFeedback.current
    val today = remember { LocalDate.now() }
    val yesterday = remember(today) { today.minusDays(1) }
    val allowsFuture = maxDate.isAfter(today)
    var calendarExpanded by remember { mutableStateOf(false) }
    var visibleMonth by remember(selectedDate) { mutableStateOf(YearMonth.from(selectedDate)) }
    val dateBtnFormatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }
    val monthHeaderFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (allowsFuture) "Due date" else "Date",
            style = MaterialTheme.typography.labelLarge,
            color = NerdPalette.TextSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (allowsFuture) {
                val nextWeek = remember(today) { today.plusDays(7) }
                val nextMonth = remember(today) { today.plusDays(30) }
                GlassStretchChip(
                    text = "+7d",
                    selected = selectedDate == nextWeek,
                    onClick = {
                        onSelectDate(nextWeek)
                        visibleMonth = YearMonth.from(nextWeek)
                    },
                    height = 34.dp
                )
                GlassStretchChip(
                    text = "+30d",
                    selected = selectedDate == nextMonth,
                    onClick = {
                        onSelectDate(nextMonth)
                        visibleMonth = YearMonth.from(nextMonth)
                    },
                    height = 34.dp
                )
            } else {
                GlassStretchChip(
                    text = "Today",
                    selected = selectedDate == today,
                    onClick = {
                        onSelectDate(today)
                        visibleMonth = YearMonth.from(today)
                    },
                    height = 34.dp
                )
                GlassStretchChip(
                    text = "Yesterday",
                    selected = selectedDate == yesterday,
                    onClick = {
                        onSelectDate(yesterday)
                        visibleMonth = YearMonth.from(yesterday)
                    },
                    height = 34.dp
                )
            }
            Spacer(Modifier.weight(1f))
            GlassOutlinedPillButton(
                text = selectedDate.format(dateBtnFormatter),
                onClick = { calendarExpanded = !calendarExpanded },
                trailing = {
                    Icon(
                        imageVector = if (calendarExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Toggle calendar",
                        modifier = Modifier.size(16.dp),
                        tint = NerdPalette.TextSecondary
                    )
                }
            )
        }

        AnimatedVisibility(
            visible = calendarExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                tintColor = Color(0xFF16181C),
                tintStrength = 0.55f
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Month navigation header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = visibleMonth.format(monthHeaderFormatter),
                            style = MaterialTheme.typography.titleSmall,
                            color = NerdPalette.TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LiquidGlassIconButton(
                                size = 30.dp,
                                onClick = { visibleMonth = visibleMonth.minusMonths(1) }
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month", modifier = Modifier.size(16.dp))
                            }
                            val canGoNext = visibleMonth.isBefore(YearMonth.from(maxDate))
                            LiquidGlassIconButton(
                                size = 30.dp,
                                enabled = canGoNext,
                                onClick = { visibleMonth = visibleMonth.plusMonths(1) }
                            ) {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "Next month",
                                    modifier = Modifier.size(16.dp),
                                    tint = if (canGoNext) NerdPalette.TextPrimary else NerdPalette.TextMuted
                                )
                            }
                        }
                    }

                    // Weekday labels (Monday-first)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { dayName ->
                            Text(
                                text = dayName,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                color = NerdPalette.TextMuted
                            )
                        }
                    }

                    // Calendar cells
                    val firstDayOfMonth = visibleMonth.atDay(1)
                    val leadingBlanks = (firstDayOfMonth.dayOfWeek.value - 1) // 0 for Monday .. 6 for Sunday
                    val daysInMonth = visibleMonth.lengthOfMonth()
                    val totalCells = ((leadingBlanks + daysInMonth + 6) / 7) * 7
                    val rows = totalCells / 7

                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val cellIndex = r * 7 + c
                                val dayNum = cellIndex - leadingBlanks + 1
                                if (dayNum in 1..daysInMonth) {
                                    val cellDate = visibleMonth.atDay(dayNum)
                                    val isSelected = cellDate == selectedDate
                                    val isAfterMax = cellDate.isAfter(maxDate)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .padding(2.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    isSelected -> Color(0x38FFFFFF)
                                                    cellDate == today -> Color(0x1CFFFFFF)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .clickable(enabled = !isAfterMax) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectDate(cellDate)
                                                calendarExpanded = false
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                isSelected -> NerdPalette.OnAccent
                                                isAfterMax -> Color(0x44FFFFFF)
                                                else -> NerdPalette.TextPrimary
                                            }
                                        )
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f).height(34.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Spend Velocity & OLS Projection Glass Chart:
 * - Catmull-Rom cubic Bezier cumulative spend spline
 * - Ordinary Least Squares (OLS) linear burn-rate forecast line
 * - ±1σ√Δt stochastic volatility envelope band
 * - Optional horizontal budget ceiling reference line
 * - Tap or drag to inspect any day's exact cumulative & daily spend
 */
@Composable
fun SpendTrajectoryGlassChart(
    analysis: SpendTrajectoryAnalysis,
    currency: SupportedCurrency,
    budgetCapMinor: Long?,
    periodLabel: String
) {
    val haptic = LocalHapticFeedback.current
    var inspectedIndex by remember(analysis.dates) { mutableIntStateOf(-1) }
    val fmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = NerdPalette.IndigoGlassTint,
        tintStrength = 0.36f
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Spend trajectory & forecast", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (inspectedIndex in analysis.dates.indices) {
                            val d = analysis.dates[inspectedIndex]
                            val daily = analysis.dailySpend[inspectedIndex].toLong()
                            val cum = analysis.cumulativeSpend[inspectedIndex].toLong()
                            "${d.format(fmt)} · Day ${currency.formatMinorUnits(daily)} · Total ${currency.formatMinorUnits(cum)}"
                        } else {
                            "$periodLabel · Tap or scrub curve to inspect"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (inspectedIndex >= 0) NerdPalette.TextPrimary else NerdPalette.TextSecondary
                    )
                }
            }

            // Interactive Mathematical Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .pointerInput(analysis.dates.size) {
                        detectTapGestures { offset ->
                            val count = analysis.dates.size
                            if (count > 1) {
                                val idx = ((offset.x / size.width.toFloat()) * (count - 1)).roundToInt().coerceIn(0, count - 1)
                                inspectedIndex = idx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                    .pointerInput(analysis.dates.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = { inspectedIndex = -1 },
                            onDragCancel = { inspectedIndex = -1 }
                        ) { change, _ ->
                            change.consume()
                            val count = analysis.dates.size
                            if (count > 1) {
                                val idx = ((change.position.x / size.width.toFloat()) * (count - 1)).roundToInt().coerceIn(0, count - 1)
                                if (idx != inspectedIndex) {
                                    inspectedIndex = idx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
            ) {
                val count = analysis.dates.size
                if (count < 2) return@Canvas

                val padTop = 12.dp.toPx()
                val padBottom = 16.dp.toPx()
                val chartHeight = (size.height - padTop - padBottom).coerceAtLeast(24f)
                val stepX = size.width / (count - 1).toFloat()

                val lastElapsedIdx = (analysis.elapsedCount - 1).coerceIn(0, count - 1)
                val currentTotal = analysis.cumulativeSpend[lastElapsedIdx]
                val remainingSteps = (count - 1 - lastElapsedIdx).coerceAtLeast(0)
                val upperBandEnd = analysis.projectedEndTotal + analysis.dailySigma * sqrt(remainingSteps.toDouble())
                val maxVal = maxOf(
                    analysis.cumulativeSpend.maxOrNull() ?: 0.0,
                    upperBandEnd,
                    budgetCapMinor?.toDouble() ?: 0.0,
                    1.0
                ) * 1.12

                fun yFor(v: Double): Float = padTop + chartHeight * (1f - (v / maxVal).toFloat().coerceIn(0f, 1f))

                // Subtle horizontal grid hairlines (4 levels)
                for (g in 0..3) {
                    val gy = padTop + chartHeight * (g / 3f)
                    drawLine(
                        color = Color(0x18FFFFFF),
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1f
                    )
                }

                // Optional Budget Ceiling dashed line
                if (budgetCapMinor != null && budgetCapMinor > 0L) {
                    val by = yFor(budgetCapMinor.toDouble())
                    drawLine(
                        color = Color(0xAAFB7185),
                        start = Offset(0f, by),
                        end = Offset(size.width, by),
                        strokeWidth = 2.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                }

                // ±1σ√Δt volatility confidence band from lastElapsedIdx to end of period
                if (remainingSteps > 0 && analysis.slopePerDay > 0.0) {
                    val bandPath = Path()
                    bandPath.moveTo(lastElapsedIdx * stepX, yFor(currentTotal))
                    for (i in lastElapsedIdx until count) {
                        val dt = (i - lastElapsedIdx).toDouble()
                        val proj = currentTotal + analysis.slopePerDay * dt
                        val upper = proj + analysis.dailySigma * sqrt(dt)
                        bandPath.lineTo(i * stepX, yFor(upper))
                    }
                    for (i in (count - 1) downTo lastElapsedIdx) {
                        val dt = (i - lastElapsedIdx).toDouble()
                        val proj = currentTotal + analysis.slopePerDay * dt
                        val lower = (proj - analysis.dailySigma * sqrt(dt)).coerceAtLeast(currentTotal)
                        bandPath.lineTo(i * stepX, yFor(lower))
                    }
                    bandPath.close()
                    drawPath(
                        path = bandPath,
                        color = Color(0x241D9BF0)
                    )

                    // OLS dashed projection line
                    drawLine(
                        color = Color(0xCC1D9BF0),
                        start = Offset(lastElapsedIdx * stepX, yFor(currentTotal)),
                        end = Offset((count - 1) * stepX, yFor(analysis.projectedEndTotal)),
                        strokeWidth = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                        cap = StrokeCap.Round
                    )
                }

                // Catmull-Rom / Cubic Hermite spline for actual cumulative spend
                val pts = (0..lastElapsedIdx).map { i -> Offset(i * stepX, yFor(analysis.cumulativeSpend[i])) }
                if (pts.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until pts.lastIndex) {
                            val p0 = pts[(i - 1).coerceAtLeast(0)]
                            val p1 = pts[i]
                            val p2 = pts[i + 1]
                            val p3 = pts[(i + 2).coerceAtMost(pts.lastIndex)]
                            val cp1x = p1.x + (p2.x - p0.x) / 6f
                            val cp1y = (p1.y + (p2.y - p0.y) / 6f).coerceIn(padTop, padTop + chartHeight)
                            val cp2x = p2.x - (p3.x - p1.x) / 6f
                            val cp2y = (p2.y - (p3.y - p1.y) / 6f).coerceIn(padTop, padTop + chartHeight)
                            cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, padTop + chartHeight)
                        lineTo(pts.first().x, padTop + chartHeight)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0x4D1D9BF0), Color(0x061D9BF0)),
                            startY = padTop,
                            endY = padTop + chartHeight
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = NerdPalette.LimeAccent,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                    )
                }

                // Glowing live point at today / last elapsed day
                val lastPt = pts.last()
                drawCircle(color = Color(0x4A1D9BF0), radius = 9f, center = lastPt)
                drawCircle(color = NerdPalette.LimeAccent, radius = 4.5f, center = lastPt)

                // Interactive crosshair if scrubbing
                if (inspectedIndex in 0 until count) {
                    val ix = inspectedIndex * stepX
                    val iy = yFor(analysis.cumulativeSpend[inspectedIndex])
                    drawLine(
                        color = Color(0x88FFFFFF),
                        start = Offset(ix, padTop),
                        end = Offset(ix, padTop + chartHeight),
                        strokeWidth = 1.5f
                    )
                    drawCircle(color = Color.White, radius = 5.5f, center = Offset(ix, iy))
                }
            }

            // Quantitative math telemetry footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricMiniStat("Velocity", "${currency.formatMinorUnits(analysis.slopePerDay.toLong())}/d")
                MetricMiniStat("Projected", currency.formatMinorUnits(analysis.projectedEndTotal.toLong()))
                MetricMiniStat("σ Volatility", currency.formatMinorUnits(analysis.dailySigma.toLong()))
                MetricMiniStat("Fit R²", String.format(Locale.US, "%.2f", analysis.rSquared))
            }
        }
    }
}

@Composable
private fun MetricMiniStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextMuted)
        Text(value, style = MaterialTheme.typography.labelMedium, color = NerdPalette.TextPrimary)
    }
}

/**
 * Interactive Dual-Series Income vs. Spend Glass Bar Chart with previous-period % delta.
 */
@Composable
fun CashflowComparisonGlassChart(
    expenses: List<ExpenseEntity>,
    incomes: List<IncomeEntity>,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    previousPeriodSpend: Long,
    currency: SupportedCurrency
) {
    val haptic = LocalHapticFeedback.current
    val totalDays = (ChronoUnit.DAYS.between(rangeStart, rangeEnd).toInt() + 1).coerceAtLeast(1)
    val bucketCount = if (totalDays <= 7) totalDays else 6
    val daysPerBucket = (totalDays + bucketCount - 1) / bucketCount

    val buckets = remember(expenses, incomes, rangeStart, rangeEnd) {
        val dayFmt = DateTimeFormatter.ofPattern("EEE", Locale.US)
        val mdFmt = DateTimeFormatter.ofPattern("M/d", Locale.US)
        (0 until bucketCount).map { idx ->
            val bStart = rangeStart.plusDays((idx * daysPerBucket).toLong())
            val bEnd = minOf(rangeEnd, bStart.plusDays((daysPerBucket - 1).toLong()))
            val expSum = expenses.filter {
                val d = runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
                d != null && !d.isBefore(bStart) && !d.isAfter(bEnd)
            }.sumOf { it.amountMinorUnits }
            val incSum = incomes.filter {
                val d = runCatching { LocalDate.parse(it.localDateIso) }.getOrNull()
                d != null && !d.isBefore(bStart) && !d.isAfter(bEnd)
            }.sumOf { it.amountMinorUnits }
            val label = if (totalDays <= 7) bStart.format(dayFmt) else bStart.format(mdFmt)
            Triple(label, incSum, expSum)
        }
    }

    var selectedBucket by remember(buckets) { mutableIntStateOf(-1) }
    val currentSpend = remember(expenses) { expenses.sumOf { it.amountMinorUnits } }
    val deltaPct = if (previousPeriodSpend > 0L) {
        (((currentSpend - previousPeriodSpend).toDouble() / previousPeriodSpend.toDouble()) * 100.0).roundToInt()
    } else null

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tintColor = Color(0xFF222428),
        tintStrength = 0.42f
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Income vs. spend", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (selectedBucket in buckets.indices) {
                            val (lbl, inc, exp) = buckets[selectedBucket]
                            "$lbl · In ${currency.formatMinorUnits(inc)} · Out ${currency.formatMinorUnits(exp)}"
                        } else {
                            "Tap a bar pair to inspect"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selectedBucket >= 0) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                    )
                }
                if (deltaPct != null) {
                    val sign = if (deltaPct > 0) "+" else ""
                    Text(
                        text = "$sign${deltaPct}% vs prev",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (deltaPct <= 0) NerdPalette.LimeAccent else NerdPalette.Danger
                    )
                }
            }

            val maxVal = maxOf(
                buckets.maxOfOrNull { maxOf(it.second, it.third) } ?: 0L,
                1L
            ).toFloat()

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .pointerInput(buckets.size) {
                        detectTapGestures { offset ->
                            val idx = ((offset.x / size.width.toFloat()) * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
                            selectedBucket = if (selectedBucket == idx) -1 else idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
            ) {
                val slotW = size.width / buckets.size.toFloat()
                val barW = (slotW * 0.28f).coerceIn(8.dp.toPx(), 18.dp.toPx())
                val gap = 4.dp.toPx()
                val usableH = size.height - 8.dp.toPx()

                // Baseline
                drawLine(
                    color = Color(0x22FFFFFF),
                    start = Offset(0f, usableH),
                    end = Offset(size.width, usableH),
                    strokeWidth = 1f
                )

                buckets.forEachIndexed { idx, (_, inc, exp) ->
                    val centerX = slotW * idx + slotW / 2f
                    val isSel = idx == selectedBucket
                    val incH = ((inc / maxVal) * (usableH - 6f)).coerceAtLeast(if (inc > 0L) 6f else 2f)
                    val expH = ((exp / maxVal) * (usableH - 6f)).coerceAtLeast(if (exp > 0L) 6f else 2f)

                    // Income bar (cool emerald/cyan glass)
                    drawRoundRect(
                        color = if (isSel) Color(0xFF6EE7B7) else Color(0x8834D399),
                        topLeft = Offset(centerX - barW - gap / 2f, usableH - incH),
                        size = Size(barW, incH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                    // Spend bar (Nerd lime accent)
                    drawRoundRect(
                        color = if (isSel) Color.White else NerdPalette.LimeAccent,
                        topLeft = Offset(centerX + gap / 2f, usableH - expH),
                        size = Size(barW, expH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                buckets.forEachIndexed { idx, (lbl, _, _) ->
                    Text(
                        text = lbl,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (idx == selectedBucket) NerdPalette.LimeAccent else NerdPalette.TextMuted
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34D399)))
                    Text("Income", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(NerdPalette.LimeAccent))
                    Text("Spend", style = MaterialTheme.typography.labelSmall, color = NerdPalette.TextSecondary)
                }
            }
        }
    }
}
