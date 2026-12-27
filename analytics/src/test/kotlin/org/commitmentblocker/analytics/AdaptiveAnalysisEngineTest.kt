package org.commitmentblocker.analytics

import org.commitmentblocker.commitment.CapabilityCheckId
import org.commitmentblocker.commitment.CapabilityCheckResult
import org.commitmentblocker.commitment.CommitmentEngine
import org.commitmentblocker.commitment.DailyAppUsage
import org.commitmentblocker.commitment.DraftCommitment
import org.commitmentblocker.commitment.ValidationReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AdaptiveAnalysisEngineTest {

    private val commitmentEngine = CommitmentEngine()
    private val analyticsEngine = AdaptiveAnalysisEngine()

    @Test
    fun `adaptive recommendations remain locked before day 14 and unlock on day 14 without mutating commitment`() {
        val zone = ZoneId.of("UTC")
        val start = ZonedDateTime.of(2026, 2, 1, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val passing = ValidationReport(
            CapabilityCheckId.entries.map { CapabilityCheckResult(it, true, "OK") }
        )
        val commitment = commitmentEngine.activateCommitment(
            existingCommitment = null,
            draft = DraftCommitment(apps = mapOf("com.example.video" to 60), durationDays = 30),
            validationReport = passing,
            nowWallClockMs = start,
            zoneId = zone
        )

        val records = (0 until 14).map { day ->
            DailyAppUsage(
                commitmentId = commitment.id,
                packageName = "com.example.video",
                localDateIso = "2026-02-${(day + 1).toString().padStart(2, '0')}",
                usedMillis = 60L * 60_000L,
                limitMinutes = 60,
                openCount = 5,
                suspendedAttempts = 2,
                isSuspended = true
            )
        }
        val sessions = listOf(
            UsageSessionSummary("com.example.video", "2026-02-01", hourOfDay = 22, durationMillis = 30 * 60_000L),
            UsageSessionSummary("com.example.video", "2026-02-02", hourOfDay = 22, durationMillis = 40 * 60_000L)
        )

        val day10 = start + 10L * 86_400_000L
        val beforeUnlock = analyticsEngine.analyze(commitment, records, sessions, day10)
        assertFalse(beforeUnlock.isUnlocked)
        assertTrue(beforeUnlock.recommendations.isEmpty())

        val day14 = start + 14L * 86_400_000L
        val afterUnlock = analyticsEngine.analyze(commitment, records, sessions, day14)
        assertTrue(afterUnlock.isUnlocked)
        assertEquals(1, afterUnlock.recommendations.size)
        assertEquals(listOf(22), afterUnlock.overallPeakHours)
        assertEquals(50, afterUnlock.recommendations.first().suggestedNextCommitmentLimitMinutes)
        // Active commitment limit remains untouched
        assertEquals(60, commitment.apps.first().dailyLimitMinutes)
    }

    @Test
    fun `recommendation at 30-minute floor does not suggest tightening to 30 min`() {
        val zone = ZoneId.of("UTC")
        val start = ZonedDateTime.of(2026, 2, 1, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val passing = ValidationReport(
            CapabilityCheckId.entries.map { CapabilityCheckResult(it, true, "OK") }
        )
        val commitment = commitmentEngine.activateCommitment(
            existingCommitment = null,
            draft = DraftCommitment(apps = mapOf("com.example.social" to 30), durationDays = 14),
            validationReport = passing,
            nowWallClockMs = start,
            zoneId = zone
        )
        val records = (0 until 14).map { day ->
            DailyAppUsage(
                commitmentId = commitment.id,
                packageName = "com.example.social",
                localDateIso = "2026-02-${(day + 1).toString().padStart(2, '0')}",
                usedMillis = 30L * 60_000L,
                limitMinutes = 30,
                openCount = 4,
                suspendedAttempts = 2,
                isSuspended = true
            )
        }

        val report = analyticsEngine.analyze(commitment, records, emptyList(), start + 14L * 86_400_000L)
        assertTrue(report.isUnlocked)
        val rec = report.recommendations.single()
        assertEquals(30, rec.suggestedNextCommitmentLimitMinutes)
        assertFalse(rec.rationale.contains("tightening to 30 min", ignoreCase = true))
        assertTrue(rec.rationale.contains("floor", ignoreCase = true))
    }
}
