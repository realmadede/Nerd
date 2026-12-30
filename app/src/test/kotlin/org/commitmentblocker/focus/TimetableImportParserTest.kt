package org.commitmentblocker.focus

import org.commitmentblocker.persistence.TimetableEntryEntity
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

    @Test
    fun reconstructs2DDaysAcrossTopGridScreenshot() {
        val boxes = listOf(
            // Header row: Mon, Tue, Wed
            OcrLineBox("Mon", left = 220, top = 40, right = 340, bottom = 70),
            OcrLineBox("Tue", left = 420, top = 40, right = 540, bottom = 70),
            OcrLineBox("Wed", left = 620, top = 40, right = 740, bottom = 70),
            // Row 1: 08:00-10:00
            OcrLineBox("08:00-10:00", left = 20, top = 120, right = 180, bottom = 150),
            OcrLineBox("Operating Systems", left = 210, top = 115, right = 360, bottom = 140),
            OcrLineBox("Hall B204", left = 220, top = 142, right = 330, bottom = 165),
            OcrLineBox("Calculus II", left = 420, top = 120, right = 540, bottom = 150),
            // Row 2: 10:00-12:00
            OcrLineBox("10:00-12:00", left = 20, top = 220, right = 180, bottom = 250),
            OcrLineBox("Physics Lab", left = 615, top = 220, right = 745, bottom = 250)
        )

        val gridText = TimetableOcrScanner.reconstruct2DGrid(boxes)
        val parsed = TimetableImportParser.parse(gridText)
        assertEquals(3, parsed.size)
        assertTrue(parsed.any { it.title.contains("Operating Systems") && it.startHour == 8 && HabitGrowthMath.isScheduledOn(it.daysMask, DayOfWeek.MONDAY) })
        assertTrue(parsed.any { it.title == "Calculus II" && it.startHour == 8 && HabitGrowthMath.isScheduledOn(it.daysMask, DayOfWeek.TUESDAY) })
        assertTrue(parsed.any { it.title == "Physics Lab" && it.startHour == 10 && HabitGrowthMath.isScheduledOn(it.daysMask, DayOfWeek.WEDNESDAY) })
    }

    @Test
    fun detectsPerDayAndSlotDuplicatesAndCleansExistingRows() {
        val monBit = HabitGrowthMath.bitFor(DayOfWeek.MONDAY)
        val wedBit = HabitGrowthMath.bitFor(DayOfWeek.WEDNESDAY)
        val existing = listOf(
            TimetableEntryEntity(
                id = 1L,
                title = "Operating Systems",
                location = "Hall B204",
                daysMask = monBit,
                startHour = 8,
                startMinute = 0,
                endHour = 10,
                endMinute = 0
            ),
            TimetableEntryEntity(
                id = 2L,
                title = "Operating Systems Hall B204",
                location = "",
                daysMask = monBit,
                startHour = 8,
                startMinute = 0,
                endHour = 10,
                endMinute = 0
            )
        )

        // Existing cleanup keeps id=1 (has location) and deletes id=2
        assertEquals(listOf(2L), TimetableImportParser.findDuplicateEntityIdsToDelete(existing))

        // Importing Mon+Wed at 08:00-10:00 subtracts Monday (already exists) and keeps Wednesday
        val draft = ParsedTimetableDraft(
            title = "Operating Systems",
            location = "",
            daysMask = monBit or wedBit,
            startHour = 8,
            startMinute = 0,
            endHour = 10,
            endMinute = 0
        )
        assertEquals(wedBit, TimetableImportParser.remainingUniqueDaysMask(draft, existing))
    }
}
