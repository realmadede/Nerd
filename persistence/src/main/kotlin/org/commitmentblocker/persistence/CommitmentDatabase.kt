package org.commitmentblocker.persistence

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CommitmentEntity::class,
        CommitmentAppEntity::class,
        DailyUsageEntity::class,
        UsageSessionEntity::class,
        EnforcementAuditEntity::class,
        TimeAnchorEntity::class,
        ExpenseEntity::class,
        ExpenseBudgetEntity::class,
        IncomeEntity::class,
        RecurringExpenseEntity::class,
        TodoTaskEntity::class,
        FocusSessionEntity::class,
        DailyHabitEntity::class,
        BlockedDomainEntity::class,
        ShieldScheduleEntity::class,
        LoanEntity::class,
        HabitLogEntity::class,
        TimetableEntryEntity::class
    ],
    version = 8,
    exportSchema = true
)
abstract class CommitmentDatabase : RoomDatabase() {
    abstract fun commitmentDao(): CommitmentDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun focusAndTodoDao(): FocusAndTodoDao

    companion object {
        const val DATABASE_NAME = "commitment_blocker.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `localDateIso` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_timestampEpochMs` ON `expenses` (`timestampEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_currencyCode` ON `expenses` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_category` ON `expenses` (`category`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `todo_tasks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `estimatedMinutes` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `completedAtEpochMs` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_todo_tasks_isCompleted` ON `todo_tasks` (`isCompleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_todo_tasks_createdAtEpochMs` ON `todo_tasks` (`createdAtEpochMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focus_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `taskId` INTEGER,
                        `taskTitle` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `plannedMinutes` INTEGER NOT NULL,
                        `completedMillis` INTEGER NOT NULL,
                        `dndEnabled` INTEGER NOT NULL,
                        `completedFully` INTEGER NOT NULL,
                        `startedAtEpochMs` INTEGER NOT NULL,
                        `endedAtEpochMs` INTEGER NOT NULL,
                        `localDateIso` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_localDateIso` ON `focus_sessions` (`localDateIso`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_taskId` ON `focus_sessions` (`taskId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `completionNote` TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expense_budgets` (
                        `currencyCode` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `monthlyLimitMinorUnits` INTEGER NOT NULL,
                        PRIMARY KEY(`currencyCode`, `category`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `income_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `localDateIso` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_income_entries_currencyCode` ON `income_entries` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_income_entries_localDateIso` ON `income_entries` (`localDateIso`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_expenses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `dayOfMonth` INTEGER NOT NULL,
                        `lastLoggedMonthIso` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_expenses_currencyCode` ON `recurring_expenses` (`currencyCode`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_habits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `lastCompletedDateIso` TEXT NOT NULL,
                        `currentStreak` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_daily_habits_createdAtEpochMs` ON `daily_habits` (`createdAtEpochMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocked_domains` (
                        `commitmentId` TEXT NOT NULL,
                        `domain` TEXT NOT NULL,
                        `addedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`commitmentId`, `domain`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_blocked_domains_commitmentId` ON `blocked_domains` (`commitmentId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shield_schedules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `commitmentId` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `startHour` INTEGER NOT NULL,
                        `startMinute` INTEGER NOT NULL,
                        `endHour` INTEGER NOT NULL,
                        `endMinute` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shield_schedules_commitmentId` ON `shield_schedules` (`commitmentId`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `billingCycleDays` INTEGER NOT NULL DEFAULT 30")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `startDateIso` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `nextRenewalDateIso` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `notify7DaysBefore` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `notify3DaysBefore` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `lastNotified7dRenewalIso` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring_expenses` ADD COLUMN `lastNotified3dRenewalIso` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `commitment_apps` ADD COLUMN `expiresAtEpochMs` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `borrowerName` TEXT NOT NULL,
                        `principalMinorUnits` INTEGER NOT NULL,
                        `repaidMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `lentDateIso` TEXT NOT NULL,
                        `dueDateIso` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `settledDateIso` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loans_currencyCode` ON `loans` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loans_status` ON `loans` (`status`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `focusQuality` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `distractionAttempts` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `habitType` TEXT NOT NULL DEFAULT 'CHECK'")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `targetValue` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `unitLabel` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `scheduledDaysMask` INTEGER NOT NULL DEFAULT 127")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `reminderHour` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `reminderMinute` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `daily_habits` ADD COLUMN `bestStreak` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `daily_habits` SET `bestStreak` = `currentStreak`")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `habit_logs` (
                        `habitId` INTEGER NOT NULL,
                        `localDateIso` TEXT NOT NULL,
                        `completedValue` INTEGER NOT NULL,
                        `completedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`habitId`, `localDateIso`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_logs_habitId` ON `habit_logs` (`habitId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_logs_localDateIso` ON `habit_logs` (`localDateIso`)")

                // Preserve existing habits' most recent completion in habit_logs
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `habit_logs` (`habitId`, `localDateIso`, `completedValue`, `completedAtEpochMs`)
                    SELECT `id`, `lastCompletedDateIso`, 1, `createdAtEpochMs`
                    FROM `daily_habits`
                    WHERE `lastCompletedDateIso` != ''
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `timetable_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `location` TEXT NOT NULL,
                        `daysMask` INTEGER NOT NULL,
                        `startHour` INTEGER NOT NULL,
                        `startMinute` INTEGER NOT NULL,
                        `endHour` INTEGER NOT NULL,
                        `endMinute` INTEGER NOT NULL,
                        `notify60MinBefore` INTEGER NOT NULL,
                        `notify30MinBefore` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_startHour` ON `timetable_entries` (`startHour`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_startMinute` ON `timetable_entries` (`startMinute`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `timetable_entries` ADD COLUMN `ringAsAlarm` INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8
        )
    }
}
