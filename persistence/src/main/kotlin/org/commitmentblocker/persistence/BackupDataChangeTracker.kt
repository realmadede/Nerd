package org.commitmentblocker.persistence

import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encapsulates Room's [InvalidationTracker] and transactions inside `:persistence` so `:app`
 * can react to table writes and run atomic restores without depending directly on Room APIs.
 */
@Singleton
class BackupDataChangeTracker @Inject constructor(
    private val database: CommitmentDatabase
) {
    fun observeTables(tables: Array<String>, onChanged: (Set<String>) -> Unit) {
        val observer = object : InvalidationTracker.Observer(tables) {
            override fun onInvalidated(tables: Set<String>) {
                onChanged(tables)
            }
        }
        database.invalidationTracker.addObserver(observer)
    }

    suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}
