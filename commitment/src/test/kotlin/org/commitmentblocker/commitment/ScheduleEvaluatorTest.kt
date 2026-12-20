package org.commitmentblocker.commitment

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleEvaluatorTest {

    private val zone = ZoneId.of("Africa/Dar_es_Salaam")

    @Test
    fun `evaluates daytime and overnight lockdown schedules accurately`() {
        val sleep = ShieldTimeWindow("Sleep Shield", 22, 0, 7, 0)
        val morning = ShieldTimeWindow("Morning Deep Work", 8, 0, 12, 0)

        val at2330 = ZonedDateTime.of(2026, 5, 1, 23, 30, 0, 0, zone).toInstant().toEpochMilli()
        val at0300 = ZonedDateTime.of(2026, 5, 2, 3, 0, 0, 0, zone).toInstant().toEpochMilli()
        val at0700 = ZonedDateTime.of(2026, 5, 2, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
        val at0930 = ZonedDateTime.of(2026, 5, 2, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
        val at1400 = ZonedDateTime.of(2026, 5, 2, 14, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertTrue(ScheduleEvaluator.isInsideWindow(sleep, at2330, zone.id))
        assertTrue(ScheduleEvaluator.isInsideWindow(sleep, at0300, zone.id))
        assertFalse(ScheduleEvaluator.isInsideWindow(sleep, at0700, zone.id))

        assertTrue(ScheduleEvaluator.isInsideWindow(morning, at0930, zone.id))
        assertFalse(ScheduleEvaluator.isInsideWindow(morning, at1400, zone.id))
    }
}
