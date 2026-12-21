package org.commitmentblocker.widget

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.expenses.SupportedCurrency
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.FocusAndTodoDao
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NerdWidgetEntryPoint {
    fun preferences(): AppPreferencesDataStore
    fun repository(): CommitmentRepository
    fun expenseDao(): ExpenseDao
    fun focusAndTodoDao(): FocusAndTodoDao
}

/**
 * Pure, unit-tested math helpers for widget live Chronometer countdowns and Monthly Activity days.
 */
object WidgetLogicMath {

    /**
     * Computes the `SystemClock.elapsedRealtime()` base for a countdown [android.widget.Chronometer].
     * Returns `null` if no active future countdown is running.
     */
    fun computeCountdownBaseElapsedMs(
        focusActive: Boolean,
        focusEndWallMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Long? {
        if (!focusActive || focusEndWallMs <= nowWallMs) return null
        val remainingMs = focusEndWallMs - nowWallMs
        return nowElapsedMs + remainingMs
    }

    /**
     * Extracts 1-indexed day-of-month numbers belonging to [year]-[month] from ISO date strings (`YYYY-MM-DD`).
     */
    fun extractActiveDaysForMonth(
        dateIsos: Iterable<String>,
        year: Int,
        month: Int
    ): Set<Int> {
        val prefix = "%04d-%02d-".format(Locale.US, year, month)
        val maxDay = YearMonth.of(year, month).lengthOfMonth()
        val result = mutableSetOf<Int>()
        for (iso in dateIsos) {
            if (iso.length == 10 && iso.startsWith(prefix)) {
                val day = iso.substring(8, 10).toIntOrNull()
                if (day != null && day in 1..maxDay) {
                    result.add(day)
                }
            }
        }
        return result
    }
}

data class NerdWidgetSnapshot(
    val disciplineScore: Int = 0,
    val focusActive: Boolean = false,
    val focusEndWallMs: Long = 0L,
    val todayFocusMinutes: Int = 0,
    val hasActiveCommitment: Boolean = false,
    val shieldElapsedDays: Int = 0,
    val shieldTotalDays: Int = 0,
    val shieldRemainingDays: Int = 0,
    val selectedCurrency: SupportedCurrency = SupportedCurrency.DEFAULT,
    val todaySpendMinor: Long = 0L,
    val weeklySpendTotalMinor: Long = 0L,
    val weeklyDayLabels: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
    val weeklyDayTotals: List<Long> = listOf(0L, 0L, 0L, 0L, 0L, 0L, 0L),
    val peakDayLabel: String = "",
    val peakDayMinor: Long = 0L,
    val currentMonthTitle: String = "",
    val currentYear: Int = 2026,
    val currentMonth: Int = 1,
    val todayDayOfMonth: Int = 1,
    val activeMonthDays: Set<Int> = emptySet()
) {
    val shieldProgress: Float
        get() = if (hasActiveCommitment && shieldTotalDays > 0) {
            (shieldElapsedDays.toFloat() / shieldTotalDays.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

object NerdWidgetDataLoader {

    suspend fun load(context: Context): NerdWidgetSnapshot = withContext(Dispatchers.IO) {
        try {
            val ep = EntryPointAccessors.fromApplication(
                context.applicationContext,
                NerdWidgetEntryPoint::class.java
            )
            val prefs = ep.preferences()
            val repo = ep.repository()
            val expenseDao = ep.expenseDao()
            val focusDao = ep.focusAndTodoDao()

            val score = prefs.getLastDisciplineScore().coerceIn(0, 100)
            val focusActive = prefs.isFocusSessionRunningNow()
            val focusEndWallMs = prefs.getFocusSessionEndEpochMs()
            val currencyCode = prefs.defaultCurrencyCode.first()
            val currency = SupportedCurrency.fromCode(currencyCode)

            val today = LocalDate.now()
            val todayIso = today.toString()

            val focusSessions = focusDao.getFocusSessionsSnapshot()
            val habits = focusDao.getHabitsSnapshot()
            val todayFocusMins = (focusSessions
                .filter { it.localDateIso == todayIso }
                .sumOf { it.completedMillis } / 60_000L).toInt()

            val latestCommitment = repo.observeLatestCommitment().first()
                ?.takeIf { it.status == CommitmentStatus.ACTIVE }
            val nowMs = System.currentTimeMillis()
            val hasCommitment = latestCommitment != null && latestCommitment.expiresAtEpochMs > nowMs
            val totalDays = latestCommitment?.originalDurationDays?.coerceAtLeast(1) ?: 0
            val remainingMs = if (hasCommitment) (latestCommitment!!.expiresAtEpochMs - nowMs).coerceAtLeast(0L) else 0L
            val remainingDays = if (hasCommitment) ((remainingMs + 86_400_000L - 1L) / 86_400_000L).toInt().coerceAtMost(totalDays) else 0
            val elapsedDays = if (hasCommitment) (totalDays - remainingDays).coerceIn(1, totalDays) else 0

            val last7Dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val startIso = last7Dates.first().toString()
            val allExpenses = expenseDao.getAllExpensesSnapshot()
            val currencyExpenses = allExpenses.filter {
                it.currencyCode.equals(currency.code, ignoreCase = true) &&
                    it.localDateIso >= startIso &&
                    it.localDateIso <= todayIso
            }

            val byDate = currencyExpenses.groupBy { it.localDateIso }
                .mapValues { (_, list) -> list.sumOf { it.amountMinorUnits } }

            val dayLabels = last7Dates.map { d ->
                d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
            }
            val dayTotals = last7Dates.map { d -> byDate[d.toString()] ?: 0L }
            val weeklyTotal = dayTotals.sum()
            val todaySpend = byDate[todayIso] ?: 0L

            var peakIdx = -1
            var peakVal = 0L
            dayTotals.forEachIndexed { idx, v ->
                if (v > peakVal) {
                    peakVal = v
                    peakIdx = idx
                }
            }
            val peakLabel = if (peakIdx >= 0) dayLabels[peakIdx] else ""

            // Monthly activity dates: any day in current month with a Focus session, completed Habit, or Shield usage
            val usageDates = if (latestCommitment != null) {
                repo.getAllDailyUsage(latestCommitment.id)
                    .filter { !it.isLimitReached }
                    .map { it.localDateIso }
            } else {
                emptyList()
            }
            val activityDateIsos = buildList {
                focusSessions.filter { it.completedMillis >= 60_000L }.forEach { add(it.localDateIso) }
                habits.filter { it.lastCompletedDateIso.isNotBlank() }.forEach { add(it.lastCompletedDateIso) }
                addAll(usageDates)
            }
            val activeDays = WidgetLogicMath.extractActiveDaysForMonth(
                dateIsos = activityDateIsos,
                year = today.year,
                month = today.monthValue
            )
            val monthTitle = today.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))

            NerdWidgetSnapshot(
                disciplineScore = score,
                focusActive = focusActive,
                focusEndWallMs = focusEndWallMs,
                todayFocusMinutes = todayFocusMins,
                hasActiveCommitment = hasCommitment,
                shieldElapsedDays = elapsedDays,
                shieldTotalDays = totalDays,
                shieldRemainingDays = remainingDays,
                selectedCurrency = currency,
                todaySpendMinor = todaySpend,
                weeklySpendTotalMinor = weeklyTotal,
                weeklyDayLabels = dayLabels,
                weeklyDayTotals = dayTotals,
                peakDayLabel = peakLabel,
                peakDayMinor = peakVal,
                currentMonthTitle = monthTitle,
                currentYear = today.year,
                currentMonth = today.monthValue,
                todayDayOfMonth = today.dayOfMonth,
                activeMonthDays = activeDays
            )
        } catch (_: Exception) {
            val today = LocalDate.now()
            NerdWidgetSnapshot(
                currentMonthTitle = today.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)),
                currentYear = today.year,
                currentMonth = today.monthValue,
                todayDayOfMonth = today.dayOfMonth
            )
        }
    }
}
