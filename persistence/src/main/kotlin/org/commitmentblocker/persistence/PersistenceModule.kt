package org.commitmentblocker.persistence

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.commitmentblocker.commitment.CommitmentEngine
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.TimeIntegrityEngine
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PersistenceModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): CommitmentDatabase =
        Room.databaseBuilder(
            context,
            CommitmentDatabase::class.java,
            CommitmentDatabase.DATABASE_NAME
        )
            .addMigrations(*CommitmentDatabase.ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideCommitmentDao(database: CommitmentDatabase): CommitmentDao =
        database.commitmentDao()

    @Provides
    fun provideExpenseDao(database: CommitmentDatabase): ExpenseDao =
        database.expenseDao()

    @Provides
    fun provideFocusAndTodoDao(database: CommitmentDatabase): FocusAndTodoDao =
        database.focusAndTodoDao()

    @Provides
    @Singleton
    fun provideCommitmentEngine(): CommitmentEngine = CommitmentEngine()

    @Provides
    @Singleton
    fun provideTimeIntegrityEngine(): TimeIntegrityEngine = TimeIntegrityEngine()

    @Provides
    @Singleton
    fun provideDailyResetEvaluator(): DailyResetEvaluator = DailyResetEvaluator()
}
