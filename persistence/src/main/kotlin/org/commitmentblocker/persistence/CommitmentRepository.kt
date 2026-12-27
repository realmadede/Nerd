package org.commitmentblocker.persistence

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.commitmentblocker.commitment.Commitment
import org.commitmentblocker.commitment.CommitmentAppRule
import org.commitmentblocker.commitment.CommitmentEngine
import org.commitmentblocker.commitment.CommitmentIntegrityException
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DailyResetEvaluator
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.TimeAnchor
import org.commitmentblocker.commitment.ValidationReport
import org.commitmentblocker.security.IntegritySigner
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

sealed class CommitmentLoadResult {
    data object None : CommitmentLoadResult()
    data class Valid(val commitment: Commitment) : CommitmentLoadResult()
    data class CorruptedOrMissing(
        val reason: String,
        val fallbackProtectedPackages: Set<String>
    ) : CommitmentLoadResult()
}

@Singleton
class CommitmentRepository @Inject constructor(
    private val dao: CommitmentDao,
    private val preferences: AppPreferencesDataStore,
    private val engine: CommitmentEngine,
    private val dailyResetEvaluator: DailyResetEvaluator,
    private val integritySigner: IntegritySigner
) {

    fun observeActiveCommitment(): Flow<Commitment?> =
        dao.observeActiveCommitment().map { it?.toDomain() }

    fun observeLatestCommitment(): Flow<Commitment?> =
        dao.observeLatestCommitment().map { it?.toDomain() }

    fun observeDailyUsageForDate(commitmentId: String, localDateIso: String): Flow<List<DailyAppUsage>> =
        dao.observeDailyUsageForDate(commitmentId, localDateIso).map { list ->
            list.map { it.toDomain() }
        }

    fun observeAllDailyUsage(commitmentId: String): Flow<List<DailyAppUsage>> =
        dao.observeAllDailyUsage(commitmentId).map { list ->
            list.map { it.toDomain() }
        }

    fun observeUsageSessions(commitmentId: String): Flow<List<UsageSessionEntity>> =
        dao.observeUsageSessions(commitmentId)

    fun observeRecentAuditEvents(limit: Int = 50): Flow<List<EnforcementAuditEntity>> =
        dao.observeRecentAuditEvents(limit)

    suspend fun verifyStorageOperational(): Boolean = try {
        dao.getTimeAnchor()
        val testSig = integritySigner.sign("storage-health-check")
        integritySigner.verify("storage-health-check", testSig)
    } catch (_: Exception) {
        false
    }

    /**
     * Loads and cryptographically verifies the active commitment.
     * If DataStore indicates an active commitment should exist, but Room data is missing
     * or fails HMAC verification, returns [CommitmentLoadResult.CorruptedOrMissing]
     * so callers fail closed rather than silently unlocking apps.
     */
    suspend fun loadVerifiedActiveCommitment(): CommitmentLoadResult {
        val (expectedActive, failClosedPackages) = preferences.getFailClosedMarker()
        val entity = dao.getActiveCommitment()
        if (entity == null) {
            return if (expectedActive) {
                CommitmentLoadResult.CorruptedOrMissing(
                    reason = "Active commitment record is missing from Room despite active protection marker.",
                    fallbackProtectedPackages = failClosedPackages
                )
            } else {
                CommitmentLoadResult.None
            }
        }

        val domain = entity.toDomain()
        val verified = integritySigner.verify(
            domain.canonicalPayloadForIntegrity(),
            domain.integrityHmac
        )
        return if (verified) {
            CommitmentLoadResult.Valid(domain)
        } else {
            CommitmentLoadResult.CorruptedOrMissing(
                reason = "Commitment ${domain.id} failed Android Keystore HMAC integrity verification.",
                fallbackProtectedPackages = domain.apps.map { it.packageName }.toSet() + failClosedPackages
            )
        }
    }

    /**
     * Activates a draft commitment transactionally, signs its integrity HMAC,
     * seeds day-1 usage counters, and sets the secondary fail-closed marker.
     */
    suspend fun activateCommitment(
        draft: DraftCommitment,
        validationReport: ValidationReport,
        nowWallClockMs: Long,
        zoneId: ZoneId
    ): Commitment {
        val existingActive = dao.getActiveCommitment()?.toDomain()
        val activated = engine.activateCommitment(
            existingCommitment = existingActive,
            draft = draft,
            validationReport = validationReport,
            nowWallClockMs = nowWallClockMs,
            zoneId = zoneId
        )

        val signature = integritySigner.sign(activated.canonicalPayloadForIntegrity())
        val signed = activated.copy(integrityHmac = signature)

        val commitmentEntity = signed.toEntity()
        val appEntities = signed.apps.map { rule ->
            CommitmentAppEntity(
                commitmentId = signed.id,
                packageName = rule.packageName,
                dailyLimitMinutes = rule.dailyLimitMinutes,
                addedAtEpochMs = nowWallClockMs
            )
        }

        dao.insertCommitmentWithApps(commitmentEntity, appEntities)

        val today = dailyResetEvaluator.currentLocalDate(nowWallClockMs, signed.timezoneId)
        val initialUsage = signed.apps.map { rule ->
            dailyResetEvaluator.createFreshDailyUsage(signed, rule, today, nowWallClockMs).toEntity()
        }
        dao.upsertDailyUsageList(initialUsage)
        preferences.setActiveCommitmentFailClosedMarker(
            active = true,
            packages = signed.apps.map { it.packageName }.toSet()
        )
        recordAuditEvent(
            commitmentId = signed.id,
            timestampEpochMs = nowWallClockMs,
            eventType = "COMMITMENT_ACTIVATED",
            packageName = null,
            details = "Activated ${signed.originalDurationDays}-day commitment for ${signed.apps.size} apps in ${signed.timezoneId}.",
            policyVerified = true
        )

        return signed
    }

    /**
     * Stricter-only (append-only) mutation: adds one or more brand-new apps with their own
     * independent duration to the currently ACTIVE commitment, preserves original end dates on
     * existing apps, extends the overall end date to the maximum (never summed), atomically
     * re-signs the Android Keystore HMAC seal, and seeds today's usage rows.
     */
    suspend fun addAppsToActiveCommitment(
        appLimits: Map<String, Int>,
        durationDays: Int,
        nowWallClockMs: Long
    ): Commitment {
        val current = dao.getActiveCommitment()?.toDomain()
            ?: throw CommitmentIntegrityException("No active commitment found.")
        val safeDays = durationDays.coerceAtLeast(org.commitmentblocker.commitment.CommitmentConstraints.MIN_COMMITMENT_DAYS)
        val newAppExpiresAtMs = ZonedDateTime
            .ofInstant(Instant.ofEpochMilli(nowWallClockMs), current.zoneId())
            .plusDays(safeDays.toLong())
            .toInstant()
            .toEpochMilli()

        val willExtendOverall = newAppExpiresAtMs > current.expiresAtEpochMs
        // Pin existing apps' original expiration if the overall commitment window is extending
        var updated = if (willExtendOverall) {
            current.copy(
                apps = current.apps.map { rule ->
                    if (rule.expiresAtEpochMs == null) rule.copy(expiresAtEpochMs = current.expiresAtEpochMs) else rule
                }
            )
        } else {
            current
        }

        val addedRules = mutableListOf<CommitmentAppRule>()
        appLimits.entries.sortedBy { it.key }.forEach { (pkg, limitMin) ->
            val rule = CommitmentAppRule(
                packageName = pkg,
                dailyLimitMinutes = limitMin,
                expiresAtEpochMs = newAppExpiresAtMs
            )
            updated = engine.addApplication(updated, rule)
            addedRules += rule
        }

        val newSignature = integritySigner.sign(updated.canonicalPayloadForIntegrity())
        val signed = updated.copy(integrityHmac = newSignature, lastReconciledEpochMs = nowWallClockMs)

        dao.appendAppsAndResign(
            commitmentId = signed.id,
            originalExpiresAtEpochMs = current.expiresAtEpochMs,
            newApps = addedRules.map { rule ->
                CommitmentAppEntity(
                    commitmentId = signed.id,
                    packageName = rule.packageName,
                    dailyLimitMinutes = rule.dailyLimitMinutes,
                    addedAtEpochMs = nowWallClockMs,
                    expiresAtEpochMs = rule.expiresAtEpochMs
                )
            },
            newExpiresAtEpochMs = signed.expiresAtEpochMs,
            newOriginalDurationDays = signed.originalDurationDays,
            newIntegrityHmac = newSignature,
            reconciledEpochMs = nowWallClockMs
        )

        val today = dailyResetEvaluator.currentLocalDate(nowWallClockMs, signed.timezoneId)
        dao.upsertDailyUsageList(
            addedRules.map { rule ->
                dailyResetEvaluator.createFreshDailyUsage(signed, rule, today, nowWallClockMs).toEntity()
            }
        )
        preferences.setActiveCommitmentFailClosedMarker(
            active = true,
            packages = signed.apps.map { it.packageName }.toSet()
        )
        recordAuditEvent(
            commitmentId = signed.id,
            timestampEpochMs = nowWallClockMs,
            eventType = "APPS_ADDED_TO_ACTIVE_COMMITMENT",
            packageName = addedRules.joinToString(",") { it.packageName },
            details = "Locked ${addedRules.size} additional app(s) for $safeDays days onto active commitment.",
            policyVerified = true
        )
        return signed
    }

    suspend fun markExpiredIfReached(
        commitment: Commitment,
        trustedNowEpochMs: Long
    ): Commitment {
        val evaluated = engine.evaluateExpiration(commitment, trustedNowEpochMs)
        if (evaluated.status == CommitmentStatus.EXPIRED && commitment.status == CommitmentStatus.ACTIVE) {
            val newHmac = integritySigner.sign(evaluated.canonicalPayloadForIntegrity())
            dao.updateCommitmentStatusAndReconcile(
                commitmentId = evaluated.id,
                newStatus = CommitmentStatus.EXPIRED.name,
                reconciledEpochMs = trustedNowEpochMs,
                newIntegrityHmac = newHmac
            )
            preferences.setActiveCommitmentFailClosedMarker(active = false, packages = emptySet())
            recordAuditEvent(
                commitmentId = evaluated.id,
                timestampEpochMs = trustedNowEpochMs,
                eventType = "COMMITMENT_EXPIRED",
                packageName = null,
                details = "Commitment reached persisted expiration timestamp.",
                policyVerified = true
            )
            return evaluated.copy(integrityHmac = newHmac)
        } else {
            dao.updateLastReconciled(commitment.id, trustedNowEpochMs)
            return evaluated
        }
    }

    suspend fun ensureDailyUsageInitializedForDate(
        commitment: Commitment,
        trustedNowEpochMs: Long
    ): Pair<Boolean, List<DailyAppUsage>> {
        val rawToday = dailyResetEvaluator.currentLocalDate(trustedNowEpochMs, commitment.timezoneId)
        val lastResetIso = dao.getLastResetLocalDate(commitment.id)
        // Defense-in-depth: never initialize fresh 0m rows for a date earlier than the latest recorded reset.
        val lastResetDate = lastResetIso?.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val today = if (lastResetDate != null && rawToday.isBefore(lastResetDate)) lastResetDate else rawToday
        val todayIso = today.toString()
        val existingToday = dao.getDailyUsageForDate(commitment.id, todayIso)

        val resetNeeded = existingToday.isEmpty() && dailyResetEvaluator.shouldResetForDay(
            lastResetLocalDateIso = lastResetIso,
            trustedNowEpochMs = trustedNowEpochMs,
            commitmentTimezoneId = commitment.timezoneId
        )

        if (resetNeeded) {
            val fresh = commitment.apps.map { rule ->
                dailyResetEvaluator.createFreshDailyUsage(commitment, rule, today, trustedNowEpochMs)
            }
            dao.upsertDailyUsageList(fresh.map { it.toEntity() })
            recordAuditEvent(
                commitmentId = commitment.id,
                timestampEpochMs = trustedNowEpochMs,
                eventType = "DAILY_RESET",
                packageName = null,
                details = "Reset daily allowances for local calendar day $todayIso (${commitment.timezoneId}).",
                policyVerified = true
            )
            return true to fresh
        }

        // Guard: if any app in the active commitment is missing a row for today, initialize only that row
        val existingByPkg = existingToday.associateBy { it.packageName }
        val ensured = commitment.apps.map { rule ->
            val found = existingByPkg[rule.packageName]?.toDomain()
            if (found != null) {
                engine.validateUsageRecordAgainstCommitment(commitment, found)
                found
            } else {
                val created = dailyResetEvaluator.createFreshDailyUsage(commitment, rule, today, trustedNowEpochMs)
                dao.upsertDailyUsage(created.toEntity())
                created
            }
        }
        return false to ensured
    }

    suspend fun recordUsageDelta(
        commitment: Commitment,
        packageName: String,
        localDateIso: String,
        deltaMillis: Long,
        incrementOpens: Int = 0,
        incrementSuspendedAttempts: Int = 0,
        isSuspended: Boolean? = null,
        trustedNowEpochMs: Long
    ): DailyAppUsage {
        val rule = commitment.apps.firstOrNull { it.packageName == packageName }
            ?: throw CommitmentIntegrityException(
                "Attempted to record usage for unselected package $packageName in commitment ${commitment.id}."
            )

        val currentList = dao.getDailyUsageForDate(commitment.id, localDateIso)
        val existing = currentList.firstOrNull { it.packageName == packageName }?.toDomain()
            ?: DailyAppUsage(
                commitmentId = commitment.id,
                packageName = packageName,
                localDateIso = localDateIso,
                usedMillis = 0L,
                limitMinutes = rule.dailyLimitMinutes,
                openCount = 0,
                suspendedAttempts = 0,
                isSuspended = false,
                lastUpdatedEpochMs = trustedNowEpochMs,
                lastResetLocalDateIso = localDateIso
            )

        val updated = existing.copy(
            usedMillis = (existing.usedMillis + deltaMillis.coerceAtLeast(0L)),
            limitMinutes = rule.dailyLimitMinutes, // Always enforce original committed limit
            openCount = existing.openCount + incrementOpens.coerceAtLeast(0),
            suspendedAttempts = existing.suspendedAttempts + incrementSuspendedAttempts.coerceAtLeast(0),
            isSuspended = isSuspended ?: existing.isSuspended,
            lastUpdatedEpochMs = trustedNowEpochMs
        )
        engine.validateUsageRecordAgainstCommitment(commitment, updated)
        dao.upsertDailyUsage(updated.toEntity())
        return updated
    }

    suspend fun updatePackageSuspendedFlag(
        commitment: Commitment,
        packageName: String,
        localDateIso: String,
        isSuspended: Boolean,
        trustedNowEpochMs: Long
    ) {
        recordUsageDelta(
            commitment = commitment,
            packageName = packageName,
            localDateIso = localDateIso,
            deltaMillis = 0L,
            isSuspended = isSuspended,
            trustedNowEpochMs = trustedNowEpochMs
        )
    }

    suspend fun insertUsageSession(session: UsageSessionEntity) {
        dao.insertUsageSession(session)
    }

    suspend fun getAllDailyUsage(commitmentId: String): List<DailyAppUsage> =
        dao.getAllDailyUsage(commitmentId).map { it.toDomain() }

    suspend fun getUsageSessions(commitmentId: String): List<UsageSessionEntity> =
        dao.getUsageSessions(commitmentId)

    suspend fun getTimeAnchor(): TimeAnchor? =
        dao.getTimeAnchor()?.let {
            TimeAnchor(
                bootId = it.bootId,
                lastElapsedRealtimeMs = it.lastElapsedRealtimeMs,
                lastTrustedWallClockMs = it.lastTrustedWallClockMs,
                lastObservedWallClockMs = it.lastObservedWallClockMs,
                cumulativeTamperEvents = it.cumulativeTamperEvents
            )
        }

    suspend fun saveTimeAnchor(anchor: TimeAnchor, updatedAtEpochMs: Long) {
        dao.upsertTimeAnchor(
            TimeAnchorEntity(
                id = TimeAnchorEntity.SINGLETON_ID,
                bootId = anchor.bootId,
                lastElapsedRealtimeMs = anchor.lastElapsedRealtimeMs,
                lastTrustedWallClockMs = anchor.lastTrustedWallClockMs,
                lastObservedWallClockMs = anchor.lastObservedWallClockMs,
                cumulativeTamperEvents = anchor.cumulativeTamperEvents,
                updatedAtEpochMs = updatedAtEpochMs
            )
        )
    }

    suspend fun recordAuditEvent(
        commitmentId: String?,
        timestampEpochMs: Long,
        eventType: String,
        packageName: String?,
        details: String,
        policyVerified: Boolean
    ) {
        dao.insertAuditEvent(
            EnforcementAuditEntity(
                commitmentId = commitmentId,
                timestampEpochMs = timestampEpochMs,
                eventType = eventType,
                packageName = packageName,
                details = details,
                policyVerified = policyVerified
            )
        )
    }

    private fun CommitmentWithApps.toDomain(): Commitment = Commitment(
        id = commitment.id,
        startEpochMs = commitment.startEpochMs,
        expiresAtEpochMs = commitment.expiresAtEpochMs,
        originalDurationDays = commitment.originalDurationDays,
        timezoneId = commitment.timezoneId,
        status = CommitmentStatus.valueOf(commitment.status),
        apps = apps
            .sortedBy { it.packageName }
            .map { CommitmentAppRule(it.packageName, it.dailyLimitMinutes, it.expiresAtEpochMs) },
        createdAtEpochMs = commitment.createdAtEpochMs,
        activatedAtEpochMs = commitment.activatedAtEpochMs,
        lastReconciledEpochMs = commitment.lastReconciledEpochMs,
        integrityHmac = commitment.integrityHmac
    )

    private fun Commitment.toEntity(): CommitmentEntity = CommitmentEntity(
        id = id,
        startEpochMs = startEpochMs,
        expiresAtEpochMs = expiresAtEpochMs,
        originalDurationDays = originalDurationDays,
        timezoneId = timezoneId,
        status = status.name,
        createdAtEpochMs = createdAtEpochMs,
        activatedAtEpochMs = activatedAtEpochMs,
        lastReconciledEpochMs = lastReconciledEpochMs,
        integrityHmac = integrityHmac
    )

    private fun DailyUsageEntity.toDomain(): DailyAppUsage = DailyAppUsage(
        commitmentId = commitmentId,
        packageName = packageName,
        localDateIso = localDateIso,
        usedMillis = usedMillis,
        limitMinutes = limitMinutes,
        openCount = openCount,
        suspendedAttempts = suspendedAttempts,
        isSuspended = isSuspended,
        lastUpdatedEpochMs = lastUpdatedEpochMs,
        lastResetLocalDateIso = lastResetLocalDateIso
    )

    private fun DailyAppUsage.toEntity(): DailyUsageEntity = DailyUsageEntity(
        commitmentId = commitmentId,
        packageName = packageName,
        localDateIso = localDateIso,
        usedMillis = usedMillis,
        limitMinutes = limitMinutes,
        openCount = openCount,
        suspendedAttempts = suspendedAttempts,
        isSuspended = isSuspended,
        lastUpdatedEpochMs = lastUpdatedEpochMs,
        lastResetLocalDateIso = lastResetLocalDateIso
    )
}
