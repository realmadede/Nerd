package org.commitmentblocker.persistence

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expenses",
    indices = [Index("timestampEpochMs"), Index("currencyCode"), Index("category")]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val amountMinorUnits: Long,
    val currencyCode: String, // TZS (default), USD, EUR, GBP, KES, UGX
    val category: String,
    val note: String = "",
    val timestampEpochMs: Long,
    val localDateIso: String
)

@Entity(
    tableName = "expense_budgets",
    primaryKeys = ["currencyCode", "category"]
)
data class ExpenseBudgetEntity(
    val currencyCode: String,
    val category: String, // "__TOTAL__" for overall monthly cap, or category name
    val monthlyLimitMinorUnits: Long
)

@Entity(
    tableName = "income_entries",
    indices = [Index("currencyCode"), Index("localDateIso")]
)
data class IncomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val amountMinorUnits: Long,
    val currencyCode: String,
    val timestampEpochMs: Long,
    val localDateIso: String
)

@Entity(
    tableName = "recurring_expenses",
    indices = [Index("currencyCode")]
)
data class RecurringExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val amountMinorUnits: Long,
    val currencyCode: String,
    val category: String,
    val dayOfMonth: Int,
    val lastLoggedMonthIso: String = "",
    val billingCycleDays: Int = 30,
    val startDateIso: String = "",
    val nextRenewalDateIso: String = "",
    val notify7DaysBefore: Boolean = true,
    val notify3DaysBefore: Boolean = true,
    val lastNotified7dRenewalIso: String = "",
    val lastNotified3dRenewalIso: String = ""
)

@Entity(
    tableName = "todo_tasks",
    indices = [Index("isCompleted"), Index("createdAtEpochMs")]
)
data class TodoTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val category: String,
    val estimatedMinutes: Int = 25,
    val isCompleted: Boolean = false,
    val createdAtEpochMs: Long,
    val completedAtEpochMs: Long? = null
)

@Entity(
    tableName = "focus_sessions",
    indices = [Index("localDateIso"), Index("taskId")]
)
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: Long?,
    val taskTitle: String,
    val category: String,
    val plannedMinutes: Int,
    val completedMillis: Long,
    val dndEnabled: Boolean,
    val completedFully: Boolean,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val localDateIso: String,
    val completionNote: String = ""
)

@Entity(
    tableName = "daily_habits",
    indices = [Index("createdAtEpochMs")]
)
data class DailyHabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val createdAtEpochMs: Long,
    val lastCompletedDateIso: String = "",
    val currentStreak: Int = 0
)

@Entity(
    tableName = "blocked_domains",
    primaryKeys = ["commitmentId", "domain"],
    indices = [Index("commitmentId")]
)
data class BlockedDomainEntity(
    val commitmentId: String,
    val domain: String,
    val addedAtEpochMs: Long
)

@Entity(
    tableName = "shield_schedules",
    indices = [Index("commitmentId")]
)
data class ShieldScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val commitmentId: String,
    val label: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
)
