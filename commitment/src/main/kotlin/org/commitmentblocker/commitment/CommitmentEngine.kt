package org.commitmentblocker.commitment

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

sealed class CommitmentException(message: String) : IllegalStateException(message)

class CommitmentImmutableException(
    val attemptedOperation: String,
    message: String = "Operation '$attemptedOperation' is prohibited while a commitment is ACTIVE."
) : CommitmentException(message)

class CommitmentValidationException(
    val reasons: List<String>
) : CommitmentException(reasons.joinToString(separator = "; "))

class CommitmentIntegrityException(
    message: String
) : CommitmentException(message)

/**
 * Authoritative commitment lifecycle and immutability engine.
 *
 * Every mutation to commitment state must pass through this engine.
 * UI controls are never relied upon for security invariants.
 */
class CommitmentEngine {

    fun validateDraft(draft: DraftCommitment): List<String> {
        val errors = mutableListOf<String>()

        if (draft.apps.isEmpty()) {
            errors += "At least one eligible application must be selected."
        }

        if (draft.durationDays < CommitmentConstraints.MIN_COMMITMENT_DAYS) {
            errors += "Commitment duration must be at least ${CommitmentConstraints.MIN_COMMITMENT_DAYS} consecutive days."
        }

        if (draft.durationDays > CommitmentConstraints.MAX_TECHNICAL_COMMITMENT_DAYS) {
            errors += "Commitment duration exceeds technical maximum of ${CommitmentConstraints.MAX_TECHNICAL_COMMITMENT_DAYS} days."
        }

        draft.apps.forEach { (packageName, limitMinutes) ->
            if (packageName.isBlank()) {
                errors += "Application package identifier must not be blank."
            }
            if (limitMinutes < CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES ||
                limitMinutes > CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES
            ) {
                errors += "Daily limit for $packageName ($limitMinutes min) must be between " +
                    "${CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES} and " +
                    "${CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES} minutes."
            }
        }

        return errors
    }

    /**
     * Transitions DRAFT -> VALIDATION -> ACTIVE only when all draft constraints
     * and all essential Android enforcement checks pass.
     */
    fun activateCommitment(
        existingCommitment: Commitment?,
        draft: DraftCommitment,
        validationReport: ValidationReport,
        nowWallClockMs: Long,
        zoneId: ZoneId,
        commitmentId: String = UUID.randomUUID().toString()
    ): Commitment {
        if (existingCommitment != null && existingCommitment.status == CommitmentStatus.ACTIVE) {
            throw CommitmentImmutableException(
                attemptedOperation = "activateCommitment",
                message = "Cannot activate a new commitment while commitment ${existingCommitment.id} is still ACTIVE."
            )
        }

        val draftErrors = validateDraft(draft)
        val capabilityErrors = validationReport.failedChecks.map { check ->
            check.failureReason ?: "${check.id}: ${check.summary}"
        }

        val requiredCheckIds = CapabilityCheckId.entries.toSet()
        val presentCheckIds = validationReport.checks.map { it.id }.toSet()
        val missingChecks = (requiredCheckIds - presentCheckIds).map {
            "Missing required pre-activation verification check: ${it.name}"
        }

        val allErrors = draftErrors + missingChecks + capabilityErrors
        if (allErrors.isNotEmpty()) {
            throw CommitmentValidationException(allErrors)
        }

        val startZoned = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowWallClockMs), zoneId)
        val expiresZoned = startZoned.plusDays(draft.durationDays.toLong())

        return Commitment(
            id = commitmentId,
            startEpochMs = nowWallClockMs,
            expiresAtEpochMs = expiresZoned.toInstant().toEpochMilli(),
            originalDurationDays = draft.durationDays,
            timezoneId = zoneId.id,
            status = CommitmentStatus.ACTIVE,
            apps = draft.toAppRules(),
            createdAtEpochMs = nowWallClockMs,
            activatedAtEpochMs = nowWallClockMs,
            lastReconciledEpochMs = nowWallClockMs
        )
    }

    /**
     * Evaluates whether an ACTIVE commitment has reached its persisted expiration timestamp.
     * The 14-day minimum is a creation rule, never an early unlock trigger.
     */
    fun evaluateExpiration(commitment: Commitment, trustedNowEpochMs: Long): Commitment {
        if (commitment.status != CommitmentStatus.ACTIVE) {
            return commitment
        }
        return if (trustedNowEpochMs >= commitment.expiresAtEpochMs) {
            commitment.copy(
                status = CommitmentStatus.EXPIRED,
                lastReconciledEpochMs = trustedNowEpochMs
            )
        } else {
            commitment.copy(lastReconciledEpochMs = trustedNowEpochMs)
        }
    }

    /**
     * Validates that a daily allowance update is strictly forbidden on an active commitment.
     */
    fun requireMutableForDraftEdit(currentCommitment: Commitment?, operation: String) {
        if (currentCommitment != null && currentCommitment.status == CommitmentStatus.ACTIVE) {
            throw CommitmentImmutableException(operation)
        }
    }

    // Explicit engine-level guards for all 14 prohibited operations during ACTIVE status:

    fun updateDailyLimit(commitment: Commitment, packageName: String, newLimitMinutes: Int): Commitment {
        if (commitment.status == CommitmentStatus.ACTIVE) {
            throw CommitmentImmutableException("updateDailyLimit($packageName -> $newLimitMinutes)")
        }
        if (newLimitMinutes !in CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES..CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES) {
            throw CommitmentValidationException(
                listOf("Daily limit must be between ${CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES} and ${CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES} minutes.")
            )
        }
        return commitment.copy(
            apps = commitment.apps.map {
                if (it.packageName == packageName) it.copy(dailyLimitMinutes = newLimitMinutes) else it
            }
        )
    }

    /**
     * Stricter-only (append-only) rule: adding a brand-new app to an ACTIVE commitment is allowed
     * because it only strengthens protection. If the new app has its own longer expiration date,
     * the overall commitment end date extends to the maximum (never summed across parallel apps).
     * Existing apps cannot be modified or replaced, and EXPIRED commitments cannot be mutated.
     */
    fun addApplication(commitment: Commitment, rule: CommitmentAppRule): Commitment {
        if (commitment.status == CommitmentStatus.EXPIRED) {
            throw CommitmentImmutableException("addApplication(${rule.packageName})")
        }
        if (rule.dailyLimitMinutes !in CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES..CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES) {
            throw CommitmentValidationException(
                listOf("Daily limit must be between ${CommitmentConstraints.MIN_DAILY_LIMIT_MINUTES} and ${CommitmentConstraints.MAX_DAILY_LIMIT_MINUTES} minutes.")
            )
        }
        if (commitment.apps.any { it.packageName == rule.packageName }) {
            if (commitment.status == CommitmentStatus.ACTIVE) {
                throw CommitmentImmutableException("addApplication(duplicate:${rule.packageName})")
            }
            return commitment
        }
        val newExpiresAt = maxOf(commitment.expiresAtEpochMs, rule.expiresAtEpochMs ?: commitment.expiresAtEpochMs)
        val updatedDurationDays = if (newExpiresAt > commitment.expiresAtEpochMs) {
            ((newExpiresAt - commitment.startEpochMs + CommitmentConstraints.MILLIS_PER_DAY - 1) / CommitmentConstraints.MILLIS_PER_DAY)
                .toInt()
                .coerceAtLeast(commitment.originalDurationDays)
        } else {
            commitment.originalDurationDays
        }
        return commitment.copy(
            apps = (commitment.apps + rule).sortedBy { it.packageName },
            expiresAtEpochMs = newExpiresAt,
            originalDurationDays = updatedDurationDays
        )
    }

    fun removeApplication(commitment: Commitment, packageName: String): Commitment {
        if (commitment.status == CommitmentStatus.ACTIVE) {
            throw CommitmentImmutableException("removeApplication($packageName)")
        }
        return commitment.copy(apps = commitment.apps.filterNot { it.packageName == packageName })
    }

    fun updateDuration(commitment: Commitment, newDurationDays: Int): Commitment {
        if (commitment.status == CommitmentStatus.ACTIVE) {
            throw CommitmentImmutableException("updateDuration($newDurationDays)")
        }
        if (newDurationDays < CommitmentConstraints.MIN_COMMITMENT_DAYS) {
            throw CommitmentValidationException(
                listOf("Commitment duration must be at least ${CommitmentConstraints.MIN_COMMITMENT_DAYS} days.")
            )
        }
        val startZoned = ZonedDateTime.ofInstant(Instant.ofEpochMilli(commitment.startEpochMs), commitment.zoneId())
        val expiresZoned = startZoned.plusDays(newDurationDays.toLong())
        return commitment.copy(
            originalDurationDays = newDurationDays,
            expiresAtEpochMs = expiresZoned.toInstant().toEpochMilli()
        )
    }

    fun pauseCommitment(commitment: Commitment): Nothing {
        throw CommitmentImmutableException("pauseCommitment")
    }

    fun cancelCommitment(commitment: Commitment): Nothing {
        throw CommitmentImmutableException("cancelCommitment")
    }

    fun resetUsageManually(commitment: Commitment, packageName: String? = null): Nothing {
        throw CommitmentImmutableException("resetUsageManually(${packageName ?: "ALL"})")
    }

    fun temporarilyUnlock(commitment: Commitment, packageName: String): Nothing {
        throw CommitmentImmutableException("temporarilyUnlock($packageName)")
    }

    fun addExtraMinutes(commitment: Commitment, packageName: String, extraMinutes: Int): Nothing {
        throw CommitmentImmutableException("addExtraMinutes($packageName, +$extraMinutes)")
    }

    fun ignoreRestrictionsForToday(commitment: Commitment): Nothing {
        throw CommitmentImmutableException("ignoreRestrictionsForToday")
    }

    fun disableIndividualRestriction(commitment: Commitment, packageName: String): Nothing {
        throw CommitmentImmutableException("disableIndividualRestriction($packageName)")
    }

    /**
     * Ensures a recorded daily usage entry never grants more than the originally committed limit
     * and never introduces an unselected package into an active commitment.
     */
    fun validateUsageRecordAgainstCommitment(
        commitment: Commitment,
        usage: DailyAppUsage
    ) {
        val rule = commitment.apps.firstOrNull { it.packageName == usage.packageName }
            ?: throw CommitmentIntegrityException(
                "Unselected application '${usage.packageName}' cannot enter active commitment ${commitment.id}."
            )

        if (usage.limitMinutes > rule.dailyLimitMinutes) {
            throw CommitmentIntegrityException(
                "Daily allowance (${usage.limitMinutes}m) for '${usage.packageName}' exceeds originally committed limit (${rule.dailyLimitMinutes}m)."
            )
        }
    }
}
