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
        TodoTaskEntity::class,
        FocusSessionEntity::class
    ],
    version = 2,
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

        /**
         * Explicit migrations array. Production builds must NEVER use
         * fallbackToDestructiveMigration(), as wiping the database would violate
         * commitment immutability and fail-closed integrity.
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
    }
}
