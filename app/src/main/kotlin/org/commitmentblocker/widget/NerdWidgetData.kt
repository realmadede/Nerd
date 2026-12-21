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

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NerdWidgetEntryPoint {
    fun preferences(): AppPreferencesDataStore
    fun repository(): CommitmentRepository
    fun expenseDao(): ExpenseDao
    fun focusAndTodoDao(): FocusAndTodoDao
}

/**
 * Pure, unit-tested math helpers for the flagship 4x2 Nerd Command widget.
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
    val todaySpendMinor: Long = 0L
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

            val todayIso = LocalDate.now().toString()

            val focusSessions = focusDao.getFocusSessionsSnapshot()
            val todayFocusMins = (focusSessions
                .filter { it.localDateIso == todayIso }
                .sumOf { it.completedMillis } / 60_000L).toInt()

            val latestCommitment = repo.observeLatestCommitment().first()
                ?.takeIf { it.status == CommitmentStatus.ACTIVE }
            val nowMs = System.currentTimeMillis()
            val hasCommitment = latestCommitment != null && latestCommitment.expiresAtEpochMs > nowMs
            val totalDays = latestCommitment?.originalDurationDays?.coerceAtLeast(1) ?: 0
            val remainingMs = if (hasCommitment) (latestCommitment!!.expiresAtEpochMs - nowMs).coerceAtLeast(0L) else 0L
            val remainingDays = if (hasCommitment) {
                ((remainingMs + 86_400_000L - 1L) / 86_400_000L).toInt().coerceAtMost(totalDays)
            } else {
                0
            }
            val elapsedDays = if (hasCommitment) (totalDays - remainingDays).coerceIn(1, totalDays) else 0

            val todaySpend = expenseDao.getAllExpensesSnapshot()
                .filter {
                    it.currencyCode.equals(currency.code, ignoreCase = true) &&
                        it.localDateIso == todayIso
                }
                .sumOf { it.amountMinorUnits }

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
                todaySpendMinor = todaySpend
            )
        } catch (_: Exception) {
            NerdWidgetSnapshot()
        }
    }
}
