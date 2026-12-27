package org.commitmentblocker.commitment

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class TimeAnchor(
    val bootId: Long,
    val lastElapsedRealtimeMs: Long,
    val lastTrustedWallClockMs: Long,
    val lastObservedWallClockMs: Long,
    val cumulativeTamperEvents: Int = 0
)

enum class ClockTamperType {
    NONE,
    FORWARD_JUMP_DETECTED,
    BACKWARD_JUMP_DETECTED
}

data class ClockEvaluation(
    val trustedNowEpochMs: Long,
    val updatedAnchor: TimeAnchor,
    val tamperType: ClockTamperType,
    val rebootDetected: Boolean
)

/**
 * Monotonic time integrity engine that prevents device clock or timezone manipulation
 * from granting premature commitment expiration or unearned daily usage resets.
 *
 * Within a single boot session, elapsed time is measured strictly from
 * SystemClock.elapsedRealtime() deltas rather than user-modifiable wall clock.
 */
class TimeIntegrityEngine(
    private val driftToleranceMs: Long = 120_000L // 2 minutes tolerance for legitimate NTP adjustments
) {

    fun initializeAnchor(
        bootId: Long,
        nowElapsedRealtimeMs: Long,
        nowWallClockMs: Long
    ): TimeAnchor = TimeAnchor(
        bootId = bootId,
        lastElapsedRealtimeMs = nowElapsedRealtimeMs,
        lastTrustedWallClockMs = nowWallClockMs,
        lastObservedWallClockMs = nowWallClockMs,
        cumulativeTamperEvents = 0
    )

    fun evaluate(
        previousAnchor: TimeAnchor?,
        currentBootId: Long,
        nowElapsedRealtimeMs: Long,
        nowWallClockMs: Long
    ): ClockEvaluation {
        if (previousAnchor == null) {
            val anchor = initializeAnchor(currentBootId, nowElapsedRealtimeMs, nowWallClockMs)
            return ClockEvaluation(
                trustedNowEpochMs = nowWallClockMs,
                updatedAnchor = anchor,
                tamperType = ClockTamperType.NONE,
                rebootDetected = false
            )
        }

        val rebootDetected =
            currentBootId != previousAnchor.bootId ||
                nowElapsedRealtimeMs < previousAnchor.lastElapsedRealtimeMs

        if (!rebootDetected) {
            val elapsedDelta = (nowElapsedRealtimeMs - previousAnchor.lastElapsedRealtimeMs).coerceAtLeast(0L)
            val monotonicTrustedNow = previousAnchor.lastTrustedWallClockMs + elapsedDelta

            // Self-heal ONLY legacy untampered anchors (cumulativeTamperEvents == 0) where a previous
            // reboot inflated lastTrustedWallClockMs ahead of real wall clock. Never self-heal after
            // tamper events have been recorded, or backward clock tampering would rewind trusted time.
            val inflatedAnchorSelfHeal =
                previousAnchor.cumulativeTamperEvents == 0 &&
                    previousAnchor.lastTrustedWallClockMs > previousAnchor.lastObservedWallClockMs + driftToleranceMs &&
                    nowWallClockMs >= previousAnchor.lastObservedWallClockMs &&
                    nowWallClockMs <= previousAnchor.lastObservedWallClockMs + elapsedDelta + driftToleranceMs

            if (inflatedAnchorSelfHeal) {
                val healedAnchor = TimeAnchor(
                    bootId = currentBootId,
                    lastElapsedRealtimeMs = nowElapsedRealtimeMs,
                    lastTrustedWallClockMs = nowWallClockMs,
                    lastObservedWallClockMs = nowWallClockMs,
                    cumulativeTamperEvents = previousAnchor.cumulativeTamperEvents
                )
                return ClockEvaluation(
                    trustedNowEpochMs = nowWallClockMs,
                    updatedAnchor = healedAnchor,
                    tamperType = ClockTamperType.NONE,
                    rebootDetected = false
                )
            }

            val wallDiffFromTrusted = nowWallClockMs - monotonicTrustedNow

            val tamperType = when {
                wallDiffFromTrusted > driftToleranceMs -> ClockTamperType.FORWARD_JUMP_DETECTED
                wallDiffFromTrusted < -driftToleranceMs -> ClockTamperType.BACKWARD_JUMP_DETECTED
                else -> ClockTamperType.NONE
            }

            // Within the same boot session, NEVER trust a user-induced forward or backward wall-clock jump.
            // Only accept tiny legitimate NTP drift within tolerance.
            val trustedNow = if (tamperType == ClockTamperType.NONE) {
                maxOf(monotonicTrustedNow, nowWallClockMs)
            } else {
                monotonicTrustedNow
            }

            val updatedAnchor = TimeAnchor(
                bootId = currentBootId,
                lastElapsedRealtimeMs = nowElapsedRealtimeMs,
                lastTrustedWallClockMs = trustedNow,
                lastObservedWallClockMs = if (tamperType == ClockTamperType.BACKWARD_JUMP_DETECTED) {
                    previousAnchor.lastObservedWallClockMs
                } else {
                    nowWallClockMs
                },
                cumulativeTamperEvents = previousAnchor.cumulativeTamperEvents +
                    if (tamperType != ClockTamperType.NONE) 1 else 0
            )

            return ClockEvaluation(
                trustedNowEpochMs = trustedNow,
                updatedAnchor = updatedAnchor,
                tamperType = tamperType,
                rebootDetected = false
            )
        } else {
            // Across a reboot, elapsedRealtime resets to 0.
            // Conservative fail-closed policy:
            // - Never allow trusted time to move backward.
            // - If wall clock moved backward relative to lastTrustedWallClockMs, clamp to
            //   lastTrustedWallClockMs + nowElapsedRealtimeMs (minimum time since boot).
            // - If wall clock jumped forward plausibly (e.g., phone was off), we still guard against
            //   extreme forward tampering (e.g., jumping > 7 days in a single offline reboot is flagged,
            //   though without external trusted NTP/hardware RTC, offline cross-reboot forward clock jumps
            //   are a known Android limitation documented in SECURITY_AND_LIMITATIONS.md).
            val minPossibleNow = previousAnchor.lastTrustedWallClockMs + nowElapsedRealtimeMs
            val wallDelta = nowWallClockMs - previousAnchor.lastTrustedWallClockMs

            val tamperType = when {
                wallDelta < -driftToleranceMs -> ClockTamperType.BACKWARD_JUMP_DETECTED
                wallDelta > MAX_REASONABLE_OFFLINE_REBOOT_GAP_MS -> ClockTamperType.FORWARD_JUMP_DETECTED
                else -> ClockTamperType.NONE
            }

            val trustedNow = when (tamperType) {
                ClockTamperType.BACKWARD_JUMP_DETECTED -> minPossibleNow
                ClockTamperType.FORWARD_JUMP_DETECTED -> minPossibleNow
                ClockTamperType.NONE -> maxOf(previousAnchor.lastTrustedWallClockMs, nowWallClockMs)
            }

            val updatedAnchor = TimeAnchor(
                bootId = currentBootId,
                lastElapsedRealtimeMs = nowElapsedRealtimeMs,
                lastTrustedWallClockMs = trustedNow,
                lastObservedWallClockMs = if (tamperType == ClockTamperType.BACKWARD_JUMP_DETECTED) {
                    previousAnchor.lastObservedWallClockMs
                } else {
                    nowWallClockMs
                },
                cumulativeTamperEvents = previousAnchor.cumulativeTamperEvents +
                    if (tamperType != ClockTamperType.NONE) 1 else 0
            )

            return ClockEvaluation(
                trustedNowEpochMs = trustedNow,
                updatedAnchor = updatedAnchor,
                tamperType = tamperType,
                rebootDetected = true
            )
        }
    }

    companion object {
        // 7 days: if a device clock leaps forward by more than 7 days during a single reboot,
        // treat as suspicious forward clock tampering and fall back to monotonic boot elapsed time.
        const val MAX_REASONABLE_OFFLINE_REBOOT_GAP_MS: Long = 7L * 24L * 60L * 60L * 1000L
    }
}

/**
 * Evaluates daily allowance resets using the commitment's frozen activation timezone.
 *
 * Guarantees:
 * - Uses the timezone persisted at commitment activation (device timezone changes do not affect it).
 * - Never resets more than once for the same local calendar day.
 * - Unused minutes expire at midnight and never carry over.
 */
class DailyResetEvaluator {

    fun currentLocalDate(trustedNowEpochMs: Long, commitmentTimezoneId: String): LocalDate =
        Instant.ofEpochMilli(trustedNowEpochMs)
            .atZone(ZoneId.of(commitmentTimezoneId))
            .toLocalDate()

    fun nextMidnightEpochMs(trustedNowEpochMs: Long, commitmentTimezoneId: String): Long {
        val zone = ZoneId.of(commitmentTimezoneId)
        val today = Instant.ofEpochMilli(trustedNowEpochMs).atZone(zone).toLocalDate()
        val nextMidnight: ZonedDateTime = today.plusDays(1).atStartOfDay(zone)
        return nextMidnight.toInstant().toEpochMilli()
    }

    /**
     * Returns true ONLY if the current trusted local date in the commitment's frozen timezone
     * is strictly after [lastResetLocalDateIso].
     */
    fun shouldResetForDay(
        lastResetLocalDateIso: String?,
        trustedNowEpochMs: Long,
        commitmentTimezoneId: String
    ): Boolean {
        val today = currentLocalDate(trustedNowEpochMs, commitmentTimezoneId)
        if (lastResetLocalDateIso.isNullOrBlank()) {
            return true
        }
        val lastReset = LocalDate.parse(lastResetLocalDateIso)
        return today.isAfter(lastReset)
    }

    /**
     * Builds a fresh daily usage record for [today] with 0 used minutes (no rollover of unused time).
     */
    fun createFreshDailyUsage(
        commitment: Commitment,
        rule: CommitmentAppRule,
        localDate: LocalDate,
        trustedNowEpochMs: Long
    ): DailyAppUsage = DailyAppUsage(
        commitmentId = commitment.id,
        packageName = rule.packageName,
        localDateIso = localDate.toString(),
        usedMillis = 0L,
        limitMinutes = rule.dailyLimitMinutes,
        openCount = 0,
        suspendedAttempts = 0,
        isSuspended = false,
        lastUpdatedEpochMs = trustedNowEpochMs,
        lastResetLocalDateIso = localDate.toString()
    )
}
