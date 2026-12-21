package org.commitmentblocker.persistence

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY timestampEpochMs DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY timestampEpochMs DESC")
    suspend fun getAllExpensesSnapshot(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE currencyCode = :currencyCode ORDER BY timestampEpochMs DESC")
    fun observeExpensesByCurrency(currencyCode: String): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpense(id: Long)

    // Budgets
    @Query("SELECT * FROM expense_budgets")
    fun observeBudgets(): Flow<List<ExpenseBudgetEntity>>

    @Query("SELECT * FROM expense_budgets")
    suspend fun getBudgetsSnapshot(): List<ExpenseBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: ExpenseBudgetEntity)

    @Query("DELETE FROM expense_budgets WHERE currencyCode = :currencyCode AND category = :category")
    suspend fun deleteBudget(currencyCode: String, category: String)

    // Income
    @Query("SELECT * FROM income_entries ORDER BY timestampEpochMs DESC")
    fun observeAllIncome(): Flow<List<IncomeEntity>>

    @Query("SELECT * FROM income_entries ORDER BY timestampEpochMs DESC")
    suspend fun getIncomeSnapshot(): List<IncomeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncome(income: IncomeEntity): Long

    @Query("DELETE FROM income_entries WHERE id = :id")
    suspend fun deleteIncome(id: Long)

    // Recurring bills
    @Query("SELECT * FROM recurring_expenses ORDER BY dayOfMonth ASC")
    fun observeRecurringExpenses(): Flow<List<RecurringExpenseEntity>>

    @Query("SELECT * FROM recurring_expenses")
    suspend fun getRecurringExpensesSnapshot(): List<RecurringExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurringExpense(item: RecurringExpenseEntity): Long

    @Query("DELETE FROM recurring_expenses WHERE id = :id")
    suspend fun deleteRecurringExpense(id: Long)
}

@Dao
interface FocusAndTodoDao {
    @Query("SELECT * FROM todo_tasks ORDER BY isCompleted ASC, createdAtEpochMs DESC")
    fun observeAllTasks(): Flow<List<TodoTaskEntity>>

    @Query("SELECT * FROM todo_tasks ORDER BY createdAtEpochMs DESC")
    suspend fun getAllTasksSnapshot(): List<TodoTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TodoTaskEntity): Long

    @Query("UPDATE todo_tasks SET isCompleted = :completed, completedAtEpochMs = :completedAtEpochMs WHERE id = :id")
    suspend fun setTaskCompleted(id: Long, completed: Boolean, completedAtEpochMs: Long?)

    @Query("DELETE FROM todo_tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtEpochMs DESC")
    fun observeFocusSessions(): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtEpochMs DESC")
    suspend fun getFocusSessionsSnapshot(): List<FocusSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFocusSession(session: FocusSessionEntity): Long

    // Daily Habits
    @Query("SELECT * FROM daily_habits ORDER BY createdAtEpochMs ASC")
    fun observeHabits(): Flow<List<DailyHabitEntity>>

    @Query("SELECT * FROM daily_habits")
    suspend fun getHabitsSnapshot(): List<DailyHabitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabit(habit: DailyHabitEntity): Long

    @Query("DELETE FROM daily_habits WHERE id = :id")
    suspend fun deleteHabit(id: Long)

    // Shield Blocked Domains & Schedules
    @Query("SELECT * FROM blocked_domains WHERE commitmentId = :commitmentId")
    suspend fun getBlockedDomains(commitmentId: String): List<BlockedDomainEntity>

    @Query("SELECT * FROM blocked_domains WHERE commitmentId = :commitmentId")
    fun observeBlockedDomains(commitmentId: String): Flow<List<BlockedDomainEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedDomains(domains: List<BlockedDomainEntity>)

    @Query("SELECT * FROM shield_schedules WHERE commitmentId = :commitmentId")
    suspend fun getShieldSchedules(commitmentId: String): List<ShieldScheduleEntity>

    @Query("SELECT * FROM shield_schedules WHERE commitmentId = :commitmentId")
    fun observeShieldSchedules(commitmentId: String): Flow<List<ShieldScheduleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShieldSchedules(schedules: List<ShieldScheduleEntity>)
}
