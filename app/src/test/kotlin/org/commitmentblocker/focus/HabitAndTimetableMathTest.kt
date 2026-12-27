package org.commitmentblocker.focus

import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HabitAndTimetableMathTest {

    @Test
    fun `custom weekly schedule preserves streak across unscheduled rest days`() {
        // Gym scheduled Mon / Wed / Fri
        val mwfMask = HabitGrowthMath.bitFor(DayOfWeek.MONDAY) or
            HabitGrowthMath.bitFor(DayOfWeek.WEDNESDAY) or
            HabitGrowthMath.bitFor(DayOfWeek.FRIDAY)
        val zone = ZoneId.of("UTC")
        // 2026-12-21 is Monday, 23 is Wed, 25 is Fri, 27 is Sunday (rest day)
        val createdMs = LocalDate.of(2026, 12, 21).atStartOfDay(zone).toInstant().toEpochMilli()
        val habit = DailyHabitEntity(
            id = 1L,
            title = "Gym",
            createdAtEpochMs = createdMs,
            scheduledDaysMask = mwfMask
        )
        val logs = listOf(
            HabitLogEntity(1L, "2026-12-21", 1),
            HabitLogEntity(1L, "2026-12-23", 1),
            HabitLogEntity(1L, "2026-12-25", 1)
        )

        val stats = HabitGrowthMath.computeStats(habit, logs, today = LocalDate.of(2026, 12, 27), zone = zone)
        assertEquals(3, stats.currentStreak)
        assertEquals(3, stats.bestStreak)
        assertEquals(100, stats.consistency30dPct)
        assertFalse(stats.isScheduledToday)
        assertFalse(stats.neverMissTwiceNudge)
    }

    @Test
    fun `never miss twice triggers when previous scheduled day was missed`() {
        val zone = ZoneId.of("UTC")
        val createdMs = LocalDate.of(2026, 12, 20).atStartOfDay(zone).toInstant().toEpochMilli()
        val habit = DailyHabitEntity(
            id = 2L,
            title = "Read",
            createdAtEpochMs = createdMs,
            habitType = DailyHabitEntity.TYPE_COUNT,
            targetValue = 20,
            unitLabel = "pages",
            scheduledDaysMask = DailyHabitEntity.DAYS_EVERY_DAY
        )
        // Done Dec 25, missed Dec 26, today is Dec 27 (partially done: 10/20)
        val logs = listOf(
            HabitLogEntity(2L, "2026-12-25", 20),
            HabitLogEntity(2L, "2026-12-27", 10)
        )

        val stats = HabitGrowthMath.computeStats(habit, logs, today = LocalDate.of(2026, 12, 27), zone = zone)
        assertEquals(10, stats.todayValue)
        assertFalse(stats.isDoneToday)
        assertTrue(stats.neverMissTwiceNudge)
    }

    @Test
    fun `timetable finds exact 60m and 30m reminder triggers before class`() {
        val zone = ZoneId.of("UTC")
        // Monday 2026-12-28 09:00–10:30 Calculus
        val entry = TimetableEntryEntity(
            id = 10L,
            title = "Calculus II",
            location = "Hall B204",
            daysMask = HabitGrowthMath.bitFor(DayOfWeek.MONDAY),
            startHour = 9,
            startMinute = 0,
            endHour = 10,
            endMinute = 30,
            notify60MinBefore = true,
            notify30MinBefore = true
        )

        // At 07:45 Monday -> next reminder is 60m before (08:00)
        val at0745 = ZonedDateTime.of(2026, 12, 28, 7, 45, 0, 0, zone)
        val firstAlarm = TimetableMath.findNextAlarmTrigger(listOf(entry), at0745)
        assertNotNull(firstAlarm)
        assertEquals(60, firstAlarm!!.leadMinutes)
        assertEquals(ZonedDateTime.of(2026, 12, 28, 8, 0, 0, 0, zone), firstAlarm.triggerAt)

        // At 08:01 Monday -> next reminder is 30m before (08:30)
        val at0801 = ZonedDateTime.of(2026, 12, 28, 8, 1, 0, 0, zone)
        val secondAlarm = TimetableMath.findNextAlarmTrigger(listOf(entry), at0801)
        assertNotNull(secondAlarm)
        assertEquals(30, secondAlarm!!.leadMinutes)
        assertEquals(ZonedDateTime.of(2026, 12, 28, 8, 30, 0, 0, zone), secondAlarm.triggerAt)

        // At 09:15 Monday -> currently in class!
        val at0915 = ZonedDateTime.of(2026, 12, 28, 9, 15, 0, 0, zone)
        val status = TimetableMath.findCurrentAndNext(listOf(entry), at0915)
        assertEquals("Calculus II", status.currentEntry?.title)
    }

    @Test
    fun `habit reminder skips today once habit is completed`() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 27, 7, 0, 0, 0, zone)
        val habit = DailyHabitEntity(
            id = 5L,
            title = "Meditate",
            createdAtEpochMs = now.minusDays(5).toInstant().toEpochMilli(),
            scheduledDaysMask = DailyHabitEntity.DAYS_EVERY_DAY,
            reminderHour = 8,
            reminderMinute = 0
        )

        // Not done yet -> fires today at 08:00
        val beforeDone = TimetableMath.findNextHabitReminder(listOf(habit), emptyList(), now)
        assertEquals(LocalDate.of(2026, 12, 27), beforeDone!!.triggerAt.toLocalDate())

        // Done today -> skips to tomorrow at 08:00
        val afterDone = TimetableMath.findNextHabitReminder(
            listOf(habit),
            listOf(HabitLogEntity(5L, "2026-12-27", 1)),
            now
        )
        assertEquals(LocalDate.of(2026, 12, 28), afterDone!!.triggerAt.toLocalDate())
    }

    @Test
    fun `simultaneous timetable reminders are returned together in next batch`() {
        val zone = ZoneId.of("UTC")
        // Class A starts at 09:00 (30m alert = 08:30); Class B starts at 09:30 (60m alert = 08:30)
        val classA = TimetableEntryEntity(
            id = 1L,
            title = "Physics",
            daysMask = HabitGrowthMath.bitFor(DayOfWeek.MONDAY),
            startHour = 9,
            startMinute = 0,
            endHour = 9,
            endMinute = 50,
            notify60MinBefore = false,
            notify30MinBefore = true
        )
        val classB = TimetableEntryEntity(
            id = 2L,
            title = "Chemistry",
            daysMask = HabitGrowthMath.bitFor(DayOfWeek.MONDAY),
            startHour = 9,
            startMinute = 30,
            endHour = 10,
            endMinute = 30,
            notify60MinBefore = true,
            notify30MinBefore = false
        )
        val at0800 = ZonedDateTime.of(2026, 12, 28, 8, 0, 0, 0, zone)
        val batch = TimetableMath.findNextAlarmBatch(listOf(classA, classB), at0800)
        assertEquals(2, batch.size)
        assertEquals(setOf("Physics", "Chemistry"), batch.map { it.entry.title }.toSet())
    }

    @Test
    fun `midnight crossing timetable slot stays live after midnight`() {
        val zone = ZoneId.of("UTC")
        val lateStudy = TimetableEntryEntity(
            id = 3L,
            title = "Night Lab",
            daysMask = HabitGrowthMath.bitFor(DayOfWeek.MONDAY),
            startHour = 23,
            startMinute = 0,
            endHour = 0,
            endMinute = 30
        )
        // Tuesday 00:15 (after Monday 23:00 start, before 00:30 end)
        val tuesday0015 = ZonedDateTime.of(2026, 12, 29, 0, 15, 0, 0, zone)
        val status = TimetableMath.findCurrentAndNext(listOf(lateStudy), tuesday0015)
        assertEquals("Night Lab", status.currentEntry?.title)
    }

    @Test
    fun `historical best streak is computed from full habit log history`() {
        val zone = ZoneId.of("UTC")
        val createdMs = LocalDate.of(2026, 11, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val habit = DailyHabitEntity(
            id = 7L,
            title = "Journal",
            createdAtEpochMs = createdMs,
            scheduledDaysMask = DailyHabitEntity.DAYS_EVERY_DAY,
            bestStreak = 0
        )
        // Had a 5-day streak in Nov (Nov 1..5), missed a month, now 1-day streak on Dec 27
        val logs = listOf(
            HabitLogEntity(7L, "2026-11-01", 1),
            HabitLogEntity(7L, "2026-11-02", 1),
            HabitLogEntity(7L, "2026-11-03", 1),
            HabitLogEntity(7L, "2026-11-04", 1),
            HabitLogEntity(7L, "2026-11-05", 1),
            HabitLogEntity(7L, "2026-12-27", 1)
        )
        val stats = HabitGrowthMath.computeStats(habit, logs, today = LocalDate.of(2026, 12, 27), zone = zone)
        assertEquals(1, stats.currentStreak)
        assertEquals(5, stats.bestStreak)
    }
}
