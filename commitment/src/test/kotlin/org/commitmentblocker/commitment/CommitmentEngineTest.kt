package org.commitmentblocker.commitment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class CommitmentEngineTest {

    private val engine = CommitmentEngine()
    private val zone = ZoneId.of("UTC")
    private val startMs = ZonedDateTime.of(2026, 1, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun passingReport(): ValidationReport = ValidationReport(
        CapabilityCheckId.entries.map { id ->
            CapabilityCheckResult(id = id, passed = true, summary = "$id OK")
        }
    )

    private fun sampleDraft(durationDays: Int = 30): DraftCommitment = DraftCommitment(
        apps = mapOf(
            "com.example.alpha" to 30,
            "com.example.beta" to 45,
            "com.example.gamma" to 61,
            "com.example.delta" to 120
        ),
        durationDays = durationDays
    )

    @Test
    fun `accepts arbitrary packages with independent 30 to 120 minute limits at 1-minute precision`() {
        val commitment = engine.activateCommitment(
            existingCommitment = null,
            draft = sampleDraft(30),
            validationReport = passingReport(),
            nowWallClockMs = startMs,
            zoneId = zone
        )

        assertEquals(CommitmentStatus.ACTIVE, commitment.status)
        assertEquals(4, commitment.apps.size)
        assertEquals(30, commitment.apps.first { it.packageName == "com.example.alpha" }.dailyLimitMinutes)
        assertEquals(45, commitment.apps.first { it.packageName == "com.example.beta" }.dailyLimitMinutes)
        assertEquals(61, commitment.apps.first { it.packageName == "com.example.gamma" }.dailyLimitMinutes)
        assertEquals(120, commitment.apps.first { it.packageName == "com.example.delta" }.dailyLimitMinutes)
    }

    @Test
    fun `rejects limits below 30 minutes or above 120 minutes`() {
        val tooLow = DraftCommitment(apps = mapOf("com.example.app" to 29), durationDays = 14)
        val tooHigh = DraftCommitment(apps = mapOf("com.example.app" to 121), durationDays = 14)

        assertThrows(CommitmentValidationException::class.java) {
            engine.activateCommitment(null, tooLow, passingReport(), startMs, zone)
        }
        assertThrows(CommitmentValidationException::class.java) {
            engine.activateCommitment(null, tooHigh, passingReport(), startMs, zone)
        }
    }

    @Test
    fun `rejects commitment duration shorter than 14 days`() {
        val tooShort = sampleDraft(durationDays = 13)
        assertThrows(CommitmentValidationException::class.java) {
            engine.activateCommitment(null, tooShort, passingReport(), startMs, zone)
        }

        val minValid = engine.activateCommitment(null, sampleDraft(14), passingReport(), startMs, zone)
        assertEquals(14, minValid.originalDurationDays)
    }

    @Test
    fun `refuses activation when Device Owner enforcement is unavailable`() {
        val failedReport = ValidationReport(
            CapabilityCheckId.entries.map { id ->
                if (id == CapabilityCheckId.DEVICE_OWNER_ACTIVE) {
                    CapabilityCheckResult(id, false, "Device Owner missing", "Device Owner not active")
                } else {
                    CapabilityCheckResult(id, true, "$id OK")
                }
            }
        )

        val ex = assertThrows(CommitmentValidationException::class.java) {
            engine.activateCommitment(null, sampleDraft(30), failedReport, startMs, zone)
        }
        assertTrue(ex.reasons.any { it.contains("Device Owner", ignoreCase = true) })
    }

    @Test
    fun `prohibits all 14 mutation and override operations while commitment is ACTIVE`() {
        val active = engine.activateCommitment(null, sampleDraft(30), passingReport(), startMs, zone)

        assertThrows(CommitmentImmutableException::class.java) {
            engine.updateDailyLimit(active, "com.example.alpha", 60)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.updateDailyLimit(active, "com.example.beta", 30)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.addApplication(active, CommitmentAppRule("com.example.alpha", 40))
        }
        val laterEndMs = active.expiresAtEpochMs + 7 * CommitmentConstraints.MILLIS_PER_DAY
        val strengthened = engine.addApplication(active, CommitmentAppRule("com.example.new", 40, laterEndMs))
        assertEquals(laterEndMs, strengthened.expiresAtEpochMs)
        assertTrue(strengthened.apps.any { it.packageName == "com.example.new" && it.dailyLimitMinutes == 40 && it.expiresAtEpochMs == laterEndMs })
        assertTrue(strengthened.apps.any { it.packageName == "com.example.alpha" && it.expiresAtEpochMs == null })
        assertThrows(CommitmentImmutableException::class.java) {
            engine.removeApplication(active, "com.example.alpha")
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.disableIndividualRestriction(active, "com.example.alpha")
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.pauseCommitment(active)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.cancelCommitment(active)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.resetUsageManually(active, "com.example.alpha")
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.updateDuration(active, 14)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.temporarilyUnlock(active, "com.example.alpha")
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.addExtraMinutes(active, "com.example.alpha", 15)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.ignoreRestrictionsForToday(active)
        }
        assertThrows(CommitmentImmutableException::class.java) {
            engine.activateCommitment(active, sampleDraft(14), passingReport(), startMs, zone)
        }
    }

    @Test
    fun `day 14 enables adaptive analysis without weakening restrictions and day 29 still enforces`() {
        val active = engine.activateCommitment(null, sampleDraft(30), passingReport(), startMs, zone)

        val day13Ms = Instant.ofEpochMilli(startMs).atZone(zone).plusDays(13).toInstant().toEpochMilli()
        val day14Ms = Instant.ofEpochMilli(startMs).atZone(zone).plusDays(14).toInstant().toEpochMilli()
        val day29Ms = Instant.ofEpochMilli(startMs).atZone(zone).plusDays(29).toInstant().toEpochMilli()
        val day30Ms = Instant.ofEpochMilli(startMs).atZone(zone).plusDays(30).toInstant().toEpochMilli()

        assertFalse(active.isAdaptiveAnalysisEnabledAt(day13Ms))
        assertTrue(active.isAdaptiveAnalysisEnabledAt(day14Ms))

        val evaluatedDay14 = engine.evaluateExpiration(active, day14Ms)
        assertEquals(CommitmentStatus.ACTIVE, evaluatedDay14.status)

        val evaluatedDay29 = engine.evaluateExpiration(active, day29Ms)
        assertEquals(CommitmentStatus.ACTIVE, evaluatedDay29.status)

        val evaluatedDay30 = engine.evaluateExpiration(active, day30Ms)
        assertEquals(CommitmentStatus.EXPIRED, evaluatedDay30.status)

        // Only after EXPIRED can a new commitment be activated
        val nextCommitment = engine.activateCommitment(
            existingCommitment = evaluatedDay30,
            draft = sampleDraft(21),
            validationReport = passingReport(),
            nowWallClockMs = day30Ms + 60_000L,
            zoneId = zone
        )
        assertEquals(CommitmentStatus.ACTIVE, nextCommitment.status)
        assertEquals(21, nextCommitment.originalDurationDays)
    }

    @Test
    fun `rejects unselected package and inflated allowance against active commitment`() {
        val active = engine.activateCommitment(null, sampleDraft(30), passingReport(), startMs, zone)

        val unselectedUsage = DailyAppUsage(
            commitmentId = active.id,
            packageName = "com.example.unselected",
            localDateIso = "2026-01-01",
            usedMillis = 10_000L,
            limitMinutes = 30
        )
        assertThrows(CommitmentIntegrityException::class.java) {
            engine.validateUsageRecordAgainstCommitment(active, unselectedUsage)
        }

        val inflatedUsage = DailyAppUsage(
            commitmentId = active.id,
            packageName = "com.example.alpha",
            localDateIso = "2026-01-01",
            usedMillis = 10_000L,
            limitMinutes = 45 // Committed limit is 30
        )
        assertThrows(CommitmentIntegrityException::class.java) {
            engine.validateUsageRecordAgainstCommitment(active, inflatedUsage)
        }
    }
}
