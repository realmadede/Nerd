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
    val completionNote: String = "",
    val focusQuality: String = "",
    val distractionAttempts: Int = 0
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
    val currentStreak: Int = 0,
    val habitType: String = TYPE_CHECK, // CHECK, COUNT, TIMED
    val targetValue: Int = 1,           // reps for COUNT, minutes for TIMED, 1 for CHECK
    val unitLabel: String = "",         // e.g. "pages", "glasses", "min"
    val scheduledDaysMask: Int = DAYS_EVERY_DAY, // bit 0 = Mon .. bit 6 = Sun
    val reminderHour: Int = -1,         // -1 = no reminder
    val reminderMinute: Int = -1,
    val bestStreak: Int = 0
) {
    companion object {
        const val TYPE_CHECK = "CHECK"
        const val TYPE_COUNT = "COUNT"
        const val TYPE_TIMED = "TIMED"
        const val DAYS_EVERY_DAY = 0b1111111 // 127
        const val DAYS_WEEKDAYS = 0b0011111  // 31 (Mon..Fri)
    }
}

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "localDateIso"],
    indices = [Index("habitId"), Index("localDateIso")]
)
data class HabitLogEntity(
    val habitId: Long,
    val localDateIso: String,
    val completedValue: Int = 1,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "timetable_entries",
    indices = [Index("startHour"), Index("startMinute")]
)
data class TimetableEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val location: String = "",
    val daysMask: Int = DailyHabitEntity.DAYS_WEEKDAYS, // bit 0 = Mon .. bit 6 = Sun
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val notify60MinBefore: Boolean = true,
    val notify30MinBefore: Boolean = true,
    val ringAsAlarm: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis()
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

@Entity(
    tableName = "loans",
    indices = [Index("currencyCode"), Index("status")]
)
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val borrowerName: String,
    val principalMinorUnits: Long,
    val repaidMinorUnits: Long = 0L,
    val currencyCode: String,
    val note: String = "",
    val lentDateIso: String,
    val dueDateIso: String = "",
    val status: String = STATUS_ACTIVE,
    val settledDateIso: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    val remainingMinorUnits: Long
        get() = (principalMinorUnits - repaidMinorUnits).coerceAtLeast(0L)

    val isSettled: Boolean
        get() = status == STATUS_SETTLED || remainingMinorUnits == 0L

    companion object {
        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_SETTLED = "SETTLED"
    }
}
