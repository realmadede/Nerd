package org.commitmentblocker.commitment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeIntegrityAndDailyResetTest {

    private val timeEngine = TimeIntegrityEngine()
    private val resetEvaluator = DailyResetEvaluator()
    private val engine = CommitmentEngine()

    @Test
    fun `forward wall-clock tampering within a boot session cannot prematurely expire commitment`() {
        val zone = ZoneId.of("UTC")
        val startWall = ZonedDateTime.of(2026, 1, 1, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val initialAnchor = timeEngine.initializeAnchor(
            bootId = 1L,
            nowElapsedRealtimeMs = 100_000L,
            nowWallClockMs = startWall
        )

        // User jumps phone clock forward by 40 days while only 10 minutes actually elapsed
        val tamperedWall = startWall + 40L * 86_400_000L
        val eval = timeEngine.evaluate(
            previousAnchor = initialAnchor,
            currentBootId = 1L,
            nowElapsedRealtimeMs = 100_000L + 600_000L,
            nowWallClockMs = tamperedWall
        )

        assertEquals(ClockTamperType.FORWARD_JUMP_DETECTED, eval.tamperType)
        assertEquals(startWall + 600_000L, eval.trustedNowEpochMs)
        assertEquals(1, eval.updatedAnchor.cumulativeTamperEvents)
    }

    @Test
    fun `backward wall-clock tampering never moves trusted time backward`() {
        val zone = ZoneId.of("UTC")
        val startWall = ZonedDateTime.of(2026, 1, 10, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
        val anchor = timeEngine.initializeAnchor(1L, 500_000L, startWall)

        // User sets clock back 5 hours
        val eval = timeEngine.evaluate(
            previousAnchor = anchor,
            currentBootId = 1L,
            nowElapsedRealtimeMs = 560_000L,
            nowWallClockMs = startWall - 5L * 3_600_000L
        )

        assertEquals(ClockTamperType.BACKWARD_JUMP_DETECTED, eval.tamperType)
        assertEquals(startWall + 60_000L, eval.trustedNowEpochMs)
    }

    @Test
    fun `reboot does not reset daily usage or allow extreme forward clock leap`() {
        val zone = ZoneId.of("UTC")
        val beforeRebootWall = ZonedDateTime.of(2026, 1, 5, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
        val anchor = timeEngine.initializeAnchor(bootId = 1L, nowElapsedRealtimeMs = 900_000L, nowWallClockMs = beforeRebootWall)

        // Normal reboot 2 minutes later
        val normalReboot = timeEngine.evaluate(
            previousAnchor = anchor,
            currentBootId = 2L,
            nowElapsedRealtimeMs = 30_000L,
            nowWallClockMs = beforeRebootWall + 120_000L
        )
        assertTrue(normalReboot.rebootDetected)
        assertEquals(ClockTamperType.NONE, normalReboot.tamperType)
        assertFalse(
            resetEvaluator.shouldResetForDay(
                lastResetLocalDateIso = "2026-01-05",
                trustedNowEpochMs = normalReboot.trustedNowEpochMs,
                commitmentTimezoneId = "UTC"
            )
        )

        // Reboot with malicious +30 day clock jump
        val tamperedReboot = timeEngine.evaluate(
            previousAnchor = anchor,
            currentBootId = 2L,
            nowElapsedRealtimeMs = 30_000L,
            nowWallClockMs = beforeRebootWall + 30L * 86_400_000L
        )
        assertEquals(ClockTamperType.FORWARD_JUMP_DETECTED, tamperedReboot.tamperType)
        assertEquals(beforeRebootWall + 30_000L, tamperedReboot.trustedNowEpochMs)
    }

    @Test
    fun `daily reset happens once per calendar day in frozen timezone and unused minutes never accumulate`() {
        val tz = "America/New_York"
        val zone = ZoneId.of(tz)
        val day1Late = ZonedDateTime.of(2026, 3, 1, 23, 55, 0, 0, zone).toInstant().toEpochMilli()
        val day2Early = ZonedDateTime.of(2026, 3, 2, 0, 5, 0, 0, zone).toInstant().toEpochMilli()

        // Same day: cannot reset twice
        assertFalse(resetEvaluator.shouldResetForDay("2026-03-01", day1Late, tz))
        // Next calendar day: reset allowed once
        assertTrue(resetEvaluator.shouldResetForDay("2026-03-01", day2Early, tz))
        // After resetting for 2026-03-02, cannot reset again on 2026-03-02
        assertFalse(resetEvaluator.shouldResetForDay("2026-03-02", day2Early + 60_000L, tz))

        val passing = ValidationReport(
            CapabilityCheckId.entries.map { CapabilityCheckResult(it, true, "OK") }
        )
        val commitment = engine.activateCommitment(
            existingCommitment = null,
            draft = DraftCommitment(apps = mapOf("com.example.app" to 45), durationDays = 14),
            validationReport = passing,
            nowWallClockMs = day1Late,
            zoneId = zone
        )

        val freshDay2 = resetEvaluator.createFreshDailyUsage(
            commitment = commitment,
            rule = commitment.apps.first(),
            localDate = resetEvaluator.currentLocalDate(day2Early, tz),
            trustedNowEpochMs = day2Early
        )
        assertEquals(0L, freshDay2.usedMillis)
        assertEquals(45, freshDay2.limitMinutes) // Never accumulates unused minutes from day 1
    }

    @Test
    fun `normal reboot with long uptime does not inflate trusted time into the future`() {
        val zone = ZoneId.of("UTC")
        val startWall = ZonedDateTime.of(2026, 12, 20, 19, 49, 0, 0, zone).toInstant().toEpochMilli()
        val anchor = timeEngine.initializeAnchor(bootId = 0L, nowElapsedRealtimeMs = 100_000L, nowWallClockMs = startWall)

        // Boot ID changes while device has 3 days 20 hours of uptime, but real wall clock only moved 5 minutes
        val threeDaysTwentyHoursMs = (3L * 24L + 20L) * 3_600_000L
        val eval = timeEngine.evaluate(
            previousAnchor = anchor,
            currentBootId = 12L,
            nowElapsedRealtimeMs = threeDaysTwentyHoursMs,
            nowWallClockMs = startWall + 5L * 60_000L
        )

        assertEquals(ClockTamperType.NONE, eval.tamperType)
        assertEquals(startWall + 5L * 60_000L, eval.trustedNowEpochMs)
    }

    @Test
    fun `previously inflated trusted anchor self-heals when real wall clock ticks normally`() {
        val zone = ZoneId.of("UTC")
        val realWall = ZonedDateTime.of(2026, 12, 20, 19, 55, 0, 0, zone).toInstant().toEpochMilli()
        val inflatedTrusted = realWall + (3L * 24L + 20L) * 3_600_000L
        val inflatedAnchor = TimeAnchor(
            bootId = 12L,
            lastElapsedRealtimeMs = 1_000_000L,
            lastTrustedWallClockMs = inflatedTrusted,
            lastObservedWallClockMs = realWall,
            cumulativeTamperEvents = 0
        )

        val eval = timeEngine.evaluate(
            previousAnchor = inflatedAnchor,
            currentBootId = 12L,
            nowElapsedRealtimeMs = 1_005_000L,
            nowWallClockMs = realWall + 5_000L
        )

        assertEquals(ClockTamperType.NONE, eval.tamperType)
        assertEquals(realWall + 5_000L, eval.trustedNowEpochMs)
    }

    @Test
    fun `backward wall-clock tampering cannot self-heal or rewind trusted time on subsequent ticks`() {
        val zone = ZoneId.of("UTC")
        val startWall = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, zone).toInstant().toEpochMilli()
        val anchor0 = timeEngine.initializeAnchor(bootId = 5L, nowElapsedRealtimeMs = 100_000L, nowWallClockMs = startWall)

        // Tick 1: user sets phone clock back 3 hours (outside Bedtime window)
        val tamperedWall1 = startWall - 3L * 3_600_000L
        val eval1 = timeEngine.evaluate(
            previousAnchor = anchor0,
            currentBootId = 5L,
            nowElapsedRealtimeMs = 105_000L,
            nowWallClockMs = tamperedWall1
        )
        assertEquals(ClockTamperType.BACKWARD_JUMP_DETECTED, eval1.tamperType)
        assertEquals(startWall + 5_000L, eval1.trustedNowEpochMs)

        // Tick 2 (5 seconds later): tampered wall clock ticks +5s forward — must NOT self-heal to tampered past!
        val eval2 = timeEngine.evaluate(
            previousAnchor = eval1.updatedAnchor,
            currentBootId = 5L,
            nowElapsedRealtimeMs = 110_000L,
            nowWallClockMs = tamperedWall1 + 5_000L
        )
        assertEquals(ClockTamperType.BACKWARD_JUMP_DETECTED, eval2.tamperType)
        assertEquals(startWall + 10_000L, eval2.trustedNowEpochMs)
    }
}
