package org.commitmentblocker.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class TimetableImportParserTest {

    @Test
    fun parsesAiPromptPipeLinesWithMultiDaysAndOptionalRoom() {
        val raw = """
            Mon | 08:00-10:00 | Operating Systems | Hall B204
            Mon, Wed | 14:00-15:30 | Calculus II |
            Fri | 09:00-11:00 | Physics Lab | Lab 3
        """.trimIndent()

        val parsed = TimetableImportParser.parse(raw)
        assertEquals(3, parsed.size)

        assertEquals("Operating Systems", parsed[0].title)
        assertEquals("Hall B204", parsed[0].location)
        assertEquals(8, parsed[0].startHour)
        assertEquals(10, parsed[0].endHour)
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[0].daysMask, DayOfWeek.MONDAY))

        assertEquals("Calculus II", parsed[1].title)
        assertEquals("", parsed[1].location)
        assertEquals(14, parsed[1].startHour)
        assertEquals(15, parsed[1].endHour)
        assertEquals(30, parsed[1].endMinute)
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[1].daysMask, DayOfWeek.MONDAY))
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[1].daysMask, DayOfWeek.WEDNESDAY))

        assertEquals("Physics Lab", parsed[2].title)
        assertEquals("Lab 3", parsed[2].location)
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[2].daysMask, DayOfWeek.FRIDAY))
    }

    @Test
    fun parsesCsvWithHeaderAndDeduplicates() {
        val raw = """
            Day,Start,End,Subject,Room
            Tue,08:30,10:00,Linear Algebra,Room 102
            Tue,08:30,10:00,Linear Algebra,Room 102
            Thu,13:00-15:00,Data Structures,LT2
        """.trimIndent()

        val parsed = TimetableImportParser.parse(raw)
        assertEquals(2, parsed.size)
        assertEquals("Linear Algebra", parsed[0].title)
        assertEquals(8, parsed[0].startHour)
        assertEquals(30, parsed[0].startMinute)
        assertEquals("Room 102", parsed[0].location)
        assertEquals("Data Structures", parsed[1].title)
        assertEquals(13, parsed[1].startHour)
        assertEquals(15, parsed[1].endHour)
    }

    @Test
    fun parsesOcrFreeformWithSectionHeadersAnd12HourTimes() {
        val raw = """
            Monday
            8:00 AM - 10:00 AM Computer Networks Room C12
            1400-1600 Discrete Math Hall A1

            Wednesday
            2:30 PM - 4:00 PM Algorithms
        """.trimIndent()

        val parsed = TimetableImportParser.parse(raw)
        assertEquals(3, parsed.size)

        assertEquals("Computer Networks", parsed[0].title)
        assertEquals("Room C12", parsed[0].location)
        assertEquals(8, parsed[0].startHour)
        assertEquals(10, parsed[0].endHour)
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[0].daysMask, DayOfWeek.MONDAY))

        assertEquals("Discrete Math", parsed[1].title)
        assertEquals("Hall A1", parsed[1].location)
        assertEquals(14, parsed[1].startHour)
        assertEquals(16, parsed[1].endHour)

        assertEquals("Algorithms", parsed[2].title)
        assertEquals(14, parsed[2].startHour)
        assertEquals(30, parsed[2].startMinute)
        assertEquals(16, parsed[2].endHour)
        assertTrue(HabitGrowthMath.isScheduledOn(parsed[2].daysMask, DayOfWeek.WEDNESDAY))
    }
}
