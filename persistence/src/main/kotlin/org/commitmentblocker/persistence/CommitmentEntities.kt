package org.commitmentblocker.persistence

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "commitments")
data class CommitmentEntity(
    @PrimaryKey val id: String,
    val startEpochMs: Long,
    val expiresAtEpochMs: Long,
    val originalDurationDays: Int,
    val timezoneId: String,
    val status: String, // DRAFT, VALIDATION, ACTIVE, EXPIRED
    val createdAtEpochMs: Long,
    val activatedAtEpochMs: Long?,
    val lastReconciledEpochMs: Long?,
    val integrityHmac: String
)

@Entity(
    tableName = "commitment_apps",
    primaryKeys = ["commitmentId", "packageName"],
    foreignKeys = [
        ForeignKey(
            entity = CommitmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["commitmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("commitmentId")]
)
data class CommitmentAppEntity(
    val commitmentId: String,
    val packageName: String,
    val dailyLimitMinutes: Int,
    val addedAtEpochMs: Long,
    val expiresAtEpochMs: Long? = null
)

data class CommitmentWithApps(
    @Embedded val commitment: CommitmentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "commitmentId"
    )
    val apps: List<CommitmentAppEntity>
)

@Entity(
    tableName = "daily_usage",
    primaryKeys = ["commitmentId", "packageName", "localDateIso"],
    foreignKeys = [
        ForeignKey(
            entity = CommitmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["commitmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("commitmentId"), Index("localDateIso")]
)
data class DailyUsageEntity(
    val commitmentId: String,
    val packageName: String,
    val localDateIso: String,
    val usedMillis: Long,
    val limitMinutes: Int,
    val openCount: Int,
    val suspendedAttempts: Int,
    val isSuspended: Boolean,
    val lastUpdatedEpochMs: Long,
    val lastResetLocalDateIso: String
)

@Entity(
    tableName = "usage_sessions",
    foreignKeys = [
        ForeignKey(
            entity = CommitmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["commitmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("commitmentId"), Index("packageName"), Index("localDateIso")]
)
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val commitmentId: String,
    val packageName: String,
    val localDateIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMillis: Long,
    val startElapsedMs: Long,
    val endElapsedMs: Long,
    val hourOfDay: Int
)

@Entity(
    tableName = "enforcement_audit",
    indices = [Index("commitmentId"), Index("timestampEpochMs")]
)
data class EnforcementAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val commitmentId: String?,
    val timestampEpochMs: Long,
    val eventType: String,
    val packageName: String?,
    val details: String,
    val policyVerified: Boolean
)

@Entity(tableName = "time_anchor")
data class TimeAnchorEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val bootId: Long,
    val lastElapsedRealtimeMs: Long,
    val lastTrustedWallClockMs: Long,
    val lastObservedWallClockMs: Long,
    val cumulativeTamperEvents: Int,
    val updatedAtEpochMs: Long
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
