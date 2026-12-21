package org.commitmentblocker.persistence

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CommitmentDao {

    @Transaction
    @Query("SELECT * FROM commitments WHERE status = 'ACTIVE' ORDER BY activatedAtEpochMs DESC LIMIT 1")
    suspend fun getActiveCommitment(): CommitmentWithApps?

    @Transaction
    @Query("SELECT * FROM commitments WHERE status = 'ACTIVE' ORDER BY activatedAtEpochMs DESC LIMIT 1")
    fun observeActiveCommitment(): Flow<CommitmentWithApps?>

    @Transaction
    @Query("SELECT * FROM commitments ORDER BY createdAtEpochMs DESC LIMIT 1")
    suspend fun getLatestCommitment(): CommitmentWithApps?

    @Transaction
    @Query("SELECT * FROM commitments ORDER BY createdAtEpochMs DESC LIMIT 1")
    fun observeLatestCommitment(): Flow<CommitmentWithApps?>

    @Transaction
    @Query("SELECT * FROM commitments ORDER BY createdAtEpochMs DESC")
    fun observeAllCommitments(): Flow<List<CommitmentWithApps>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCommitment(commitment: CommitmentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCommitmentApp(app: CommitmentAppEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCommitmentApps(apps: List<CommitmentAppEntity>)

    @Transaction
    suspend fun insertCommitmentWithApps(
        commitment: CommitmentEntity,
        apps: List<CommitmentAppEntity>
    ) {
        insertCommitment(commitment)
        insertCommitmentApps(apps)
    }

    @Query(
        """
        UPDATE commitments
        SET expiresAtEpochMs = :newExpiresAtEpochMs,
            originalDurationDays = :newOriginalDurationDays,
            integrityHmac = :newIntegrityHmac,
            lastReconciledEpochMs = :reconciledEpochMs
        WHERE id = :commitmentId
        """
    )
    suspend fun updateScheduleAndIntegrityHmac(
        commitmentId: String,
        newExpiresAtEpochMs: Long,
        newOriginalDurationDays: Int,
        newIntegrityHmac: String,
        reconciledEpochMs: Long
    )

    @Query(
        """
        UPDATE commitment_apps
        SET expiresAtEpochMs = :originalExpiresAtEpochMs
        WHERE commitmentId = :commitmentId AND expiresAtEpochMs IS NULL
        """
    )
    suspend fun pinUnsetAppExpirations(
        commitmentId: String,
        originalExpiresAtEpochMs: Long
    )

    @Transaction
    suspend fun appendAppsAndResign(
        commitmentId: String,
        originalExpiresAtEpochMs: Long,
        newApps: List<CommitmentAppEntity>,
        newExpiresAtEpochMs: Long,
        newOriginalDurationDays: Int,
        newIntegrityHmac: String,
        reconciledEpochMs: Long
    ) {
        if (newExpiresAtEpochMs > originalExpiresAtEpochMs) {
            pinUnsetAppExpirations(commitmentId, originalExpiresAtEpochMs)
        }
        insertCommitmentApps(newApps)
        updateScheduleAndIntegrityHmac(
            commitmentId = commitmentId,
            newExpiresAtEpochMs = newExpiresAtEpochMs,
            newOriginalDurationDays = newOriginalDurationDays,
            newIntegrityHmac = newIntegrityHmac,
            reconciledEpochMs = reconciledEpochMs
        )
    }

    @Query(
        """
        UPDATE commitments
        SET status = :newStatus,
            lastReconciledEpochMs = :reconciledEpochMs,
            integrityHmac = :newIntegrityHmac
        WHERE id = :commitmentId
        """
    )
    suspend fun updateCommitmentStatusAndReconcile(
        commitmentId: String,
        newStatus: String,
        reconciledEpochMs: Long,
        newIntegrityHmac: String
    )

    @Query("UPDATE commitments SET lastReconciledEpochMs = :reconciledEpochMs WHERE id = :commitmentId")
    suspend fun updateLastReconciled(commitmentId: String, reconciledEpochMs: Long)

    // Daily Usage

    @Query("SELECT * FROM daily_usage WHERE commitmentId = :commitmentId AND localDateIso = :localDateIso ORDER BY packageName ASC")
    suspend fun getDailyUsageForDate(commitmentId: String, localDateIso: String): List<DailyUsageEntity>

    @Query("SELECT * FROM daily_usage WHERE commitmentId = :commitmentId AND localDateIso = :localDateIso ORDER BY packageName ASC")
    fun observeDailyUsageForDate(commitmentId: String, localDateIso: String): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage WHERE commitmentId = :commitmentId ORDER BY localDateIso ASC, packageName ASC")
    suspend fun getAllDailyUsage(commitmentId: String): List<DailyUsageEntity>

    @Query("SELECT * FROM daily_usage WHERE commitmentId = :commitmentId ORDER BY localDateIso ASC, packageName ASC")
    fun observeAllDailyUsage(commitmentId: String): Flow<List<DailyUsageEntity>>

    @Query("SELECT MAX(lastResetLocalDateIso) FROM daily_usage WHERE commitmentId = :commitmentId")
    suspend fun getLastResetLocalDate(commitmentId: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyUsage(entity: DailyUsageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyUsageList(entities: List<DailyUsageEntity>)

    // Usage Sessions

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsageSession(session: UsageSessionEntity)

    @Query("SELECT * FROM usage_sessions WHERE commitmentId = :commitmentId ORDER BY startEpochMs ASC")
    suspend fun getUsageSessions(commitmentId: String): List<UsageSessionEntity>

    @Query("SELECT * FROM usage_sessions WHERE commitmentId = :commitmentId ORDER BY startEpochMs ASC")
    fun observeUsageSessions(commitmentId: String): Flow<List<UsageSessionEntity>>

    // Enforcement Audit

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditEvent(event: EnforcementAuditEntity)

    @Query("SELECT * FROM enforcement_audit ORDER BY timestampEpochMs DESC LIMIT :limit")
    fun observeRecentAuditEvents(limit: Int = 50): Flow<List<EnforcementAuditEntity>>

    // Time Anchor

    @Query("SELECT * FROM time_anchor WHERE id = 1 LIMIT 1")
    suspend fun getTimeAnchor(): TimeAnchorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTimeAnchor(anchor: TimeAnchorEntity)
}
