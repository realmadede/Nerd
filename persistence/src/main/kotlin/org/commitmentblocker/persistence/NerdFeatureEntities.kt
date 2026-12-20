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
    val amountMinorUnits: Long, // Stored in minor units (e.g., 1000 TZS = 100000 or 10.50 USD = 1050)
    val currencyCode: String,   // TZS (default), USD, EUR, GBP, KES, UGX
    val category: String,
    val note: String = "",
    val timestampEpochMs: Long,
    val localDateIso: String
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
    val localDateIso: String
)
