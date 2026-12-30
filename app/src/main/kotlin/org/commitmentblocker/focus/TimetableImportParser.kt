package org.commitmentblocker.focus

import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import java.time.DayOfWeek

/**
 * A parsed candidate timetable entry produced by Smart Paste or on-device OCR scanning
 * before the user confirms and saves it into Room.
 */
data class ParsedTimetableDraft(
    val title: String,
    val location: String,
    val daysMask: Int,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
) {
    val dedupKey: String
        get() = "${title.trim().lowercase()}|$daysMask|$startHour:$startMinute|$endHour:$endMinute"

    val formattedTimeRange: String
        get() = "%02d:%02d–%02d:%02d".format(startHour, startMinute, endHour, endMinute)
}

/**
 * Pure Kotlin, offline parser for bulk timetable imports.
 * Supports:
 *  - Pipe-delimited lines from our Copy AI Prompt: `Mon | 08:00-10:00 | Operating Systems | Hall B204`
 *  - CSV / TSV rows in either Day-first or Subject-first order
 *  - Multi-day expressions (`Mon/Wed/Fri`, `Mon, Thu`, `Mon-Fri`, `Weekdays`)
 *  - Freeform & OCR text with day section headers + time ranges (`8:00 AM - 10:00 AM`, `08:00-10:00`, `0800-1000`)
 */
object TimetableImportParser {

    const val AI_TIMETABLE_PROMPT =
        "Extract every class from this timetable into plain lines with NO markdown, NO code fences, and NO extra text. " +
            "Use this exact format, one class per line:\n" +
            "Day | HH:MM-HH:MM | Subject | Room\n" +
            "Rules: Use 24-hour time (e.g. 08:00-10:00), short days (Mon, Tue, Wed, Thu, Fri, Sat, Sun — or comma-separated like Mon,Wed if identical time), " +
            "and leave Room blank after the last | if unknown."

    private val TIME_RANGE_REGEX = Regex(
        """(?<!\d)(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?\s*(?:-|–|—|to)\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?(?!\d)""",
        RegexOption.IGNORE_CASE
    )
    private val COMPACT_24H_RANGE_REGEX = Regex(
        """(?<!\d)([01]\d|2[0-3])([0-5]\d)\s*(?:-|–|—|to)\s*([01]\d|2[0-3])([0-5]\d)(?!\d)""",
        RegexOption.IGNORE_CASE
    )
    private val SINGLE_TIME_REGEX = Regex(
        """(?<!\d)(\d{1,2}):([0-5]\d)\s*(am|pm)?(?!\d)""",
        RegexOption.IGNORE_CASE
    )

    private val DAY_TOKENS: List<Pair<Regex, DayOfWeek>> = listOf(
        Regex("""\b(monday|mon)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.MONDAY,
        Regex("""\b(tuesday|tues|tue)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.TUESDAY,
        Regex("""\b(wednesday|weds|wed)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.WEDNESDAY,
        Regex("""\b(thursday|thurs|thur|thu)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.THURSDAY,
        Regex("""\b(friday|fri)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.FRIDAY,
        Regex("""\b(saturday|sat)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.SATURDAY,
        Regex("""\b(sunday|sun)\b""", RegexOption.IGNORE_CASE) to DayOfWeek.SUNDAY
    )

    private val DAY_RANGE_REGEX = Regex(
        """\b(mon|monday|tue|tues|tuesday|wed|weds|wednesday|thu|thur|thurs|thursday|fri|friday|sat|saturday|sun|sunday)\s*(?:-|–|—|to)\s*(mon|monday|tue|tues|tuesday|wed|weds|wednesday|thu|thur|thurs|thursday|fri|friday|sat|saturday|sun|sunday)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ROOM_HINT_REGEX = Regex(
        """\b(?:room|rm|hall|lab|lt|theatre|theater|bldg|building|block|floor)\s*[A-Za-z0-9.\-]+\b""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String): List<ParsedTimetableDraft> {
        if (rawInput.isBlank()) return emptyList()

        val cleanedLines = rawInput
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.trim().trimStart('-', '*', '•', '·').trim() }
            .filter { it.isNotEmpty() && !it.startsWith("```") }

        val results = mutableListOf<ParsedTimetableDraft>()
        val seenKeys = mutableSetOf<String>()
        var currentDayMask = 0

        for (line in cleanedLines) {
            if (isHeaderRow(line)) continue

            // 1. Structured pipe-delimited line: Day | HH:MM-HH:MM | Subject | Room
            if (line.contains('|')) {
                val parsed = parseStructuredLine(line, "|", currentDayMask)
                if (parsed != null) {
                    currentDayMask = parsed.daysMask
                    if (seenKeys.add(parsed.dedupKey)) results += parsed
                    continue
                }
            }

            // 2. Tab-delimited line (copied from spreadsheets / portals)
            if (line.contains('\t')) {
                val parsed = parseStructuredLine(line, "\t", currentDayMask)
                if (parsed != null) {
                    currentDayMask = parsed.daysMask
                    if (seenKeys.add(parsed.dedupKey)) results += parsed
                    continue
                }
            }

            // 3. CSV line (at least 2 commas and contains a time)
            if (line.count { it == ',' } >= 2 && containsTime(line)) {
                val parsed = parseCsvLine(line, currentDayMask)
                if (parsed != null) {
                    currentDayMask = parsed.daysMask
                    if (seenKeys.add(parsed.dedupKey)) results += parsed
                    continue
                }
            }

            // 4. Standalone day header line (e.g. "Monday" or "TUESDAY")
            val lineDayMask = extractDaysMask(line)
            if (lineDayMask > 0 && !containsTime(line) && stripDayWords(line).length <= 4) {
                currentDayMask = lineDayMask
                continue
            }

            // 5. Freeform / OCR line containing a time range (or single time)
            val freeform = parseFreeformLine(line, lineDayMask.takeIf { it > 0 } ?: currentDayMask)
            if (freeform != null) {
                if (lineDayMask > 0) currentDayMask = lineDayMask
                if (seenKeys.add(freeform.dedupKey)) results += freeform
            }
        }

        return deduplicateDrafts(results)
    }

    /**
     * Normalizes a class title for fuzzy duplicate detection (ignores case, punctuation, extra spaces).
     */
    fun normalizeTitle(title: String): String =
        title.lowercase()
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()

    fun titlesMatch(a: String, b: String): Boolean {
        val na = normalizeTitle(a)
        val nb = normalizeTitle(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        return na.length >= 4 && nb.length >= 4 && (na.contains(nb) || nb.contains(na))
    }

    fun isDuplicateOnSameDay(
        startHourA: Int,
        startMinuteA: Int,
        endHourA: Int,
        endMinuteA: Int,
        titleA: String,
        startHourB: Int,
        startMinuteB: Int,
        endHourB: Int,
        endMinuteB: Int,
        titleB: String
    ): Boolean {
        val sA = startHourA * 60 + startMinuteA
        val eA = endHourA * 60 + endMinuteA
        val sB = startHourB * 60 + startMinuteB
        val eB = endHourB * 60 + endMinuteB
        // Exact same time slot on the same day is always a duplicate slot
        if (sA == sB && eA == eB) return true
        // Overlapping time on the same day with matching/similar title is also a duplicate
        val overlaps = sA < eB && sB < eA
        return overlaps && titlesMatch(titleA, titleB)
    }

    /**
     * Returns the subset of [draft.daysMask] that is NOT already covered by any entry in [existing].
     * Returns 0 if every scheduled day of [draft] is already a duplicate.
     */
    fun remainingUniqueDaysMask(
        draft: ParsedTimetableDraft,
        existing: List<TimetableEntryEntity>
    ): Int {
        var remaining = draft.daysMask
        for (bitIdx in 0..6) {
            val bit = 1 shl bitIdx
            if ((remaining and bit) == 0) continue
            val covered = existing.any { e ->
                (e.daysMask and bit) != 0 && isDuplicateOnSameDay(
                    draft.startHour, draft.startMinute, draft.endHour, draft.endMinute, draft.title,
                    e.startHour, e.startMinute, e.endHour, e.endMinute, e.title
                )
            }
            if (covered) {
                remaining = remaining and bit.inv()
            }
        }
        return remaining
    }

    /**
     * Deduplicates parsed drafts within a single OCR scan or paste batch per day & time slot.
     */
    fun deduplicateDrafts(drafts: List<ParsedTimetableDraft>): List<ParsedTimetableDraft> {
        val kept = mutableListOf<ParsedTimetableDraft>()
        for (candidate in drafts) {
            var remainingMask = candidate.daysMask
            for (bitIdx in 0..6) {
                val bit = 1 shl bitIdx
                if ((remainingMask and bit) == 0) continue
                val covered = kept.any { k ->
                    (k.daysMask and bit) != 0 && isDuplicateOnSameDay(
                        candidate.startHour, candidate.startMinute, candidate.endHour, candidate.endMinute, candidate.title,
                        k.startHour, k.startMinute, k.endHour, k.endMinute, k.title
                    )
                }
                if (covered) {
                    remainingMask = remainingMask and bit.inv()
                }
            }
            if (remainingMask > 0) {
                kept += candidate.copy(daysMask = remainingMask)
            }
        }
        return kept
    }

    /**
     * Finds duplicate existing Room entries whose scheduled days are completely covered by a
     * cleaner/earlier kept entry. Prefers keeping entries with a non-blank location and fuller title.
     */
    fun findDuplicateEntityIdsToDelete(entries: List<TimetableEntryEntity>): List<Long> {
        if (entries.size <= 1) return emptyList()
        val prioritized = entries.sortedWith(
            compareByDescending<TimetableEntryEntity> { it.location.isNotBlank() }
                .thenByDescending { Integer.bitCount(it.daysMask) }
                .thenByDescending { it.title.length }
                .thenBy { it.id }
        )
        val kept = mutableListOf<TimetableEntryEntity>()
        val toDelete = mutableListOf<Long>()
        for (entry in prioritized) {
            var uncoveredMask = entry.daysMask
            for (bitIdx in 0..6) {
                val bit = 1 shl bitIdx
                if ((uncoveredMask and bit) == 0) continue
                val covered = kept.any { k ->
                    (k.daysMask and bit) != 0 && isDuplicateOnSameDay(
                        entry.startHour, entry.startMinute, entry.endHour, entry.endMinute, entry.title,
                        k.startHour, k.startMinute, k.endHour, k.endMinute, k.title
                    )
                }
                if (covered) {
                    uncoveredMask = uncoveredMask and bit.inv()
                }
            }
            if (uncoveredMask == 0) {
                toDelete += entry.id
            } else {
                kept += entry
            }
        }
        return toDelete
    }

    /**
     * Exports timetable entries into clean `Day | HH:MM-HH:MM | Subject | Room` lines
     * ready to share with classmates or re-import via Smart Paste.
     */
    fun formatForExport(entries: List<TimetableEntryEntity>): String {
        if (entries.isEmpty()) return ""
        return entries
            .sortedWith(
                compareBy<TimetableEntryEntity>(
                    { firstScheduledDayOrdinal(it.daysMask) },
                    { it.startHour },
                    { it.startMinute },
                    { it.title.lowercase() }
                )
            )
            .joinToString("\n") { e ->
                val days = DayOfWeek.entries
                    .filter { HabitGrowthMath.isScheduledOn(e.daysMask, it) }
                    .joinToString(",") { it.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } }
                    .ifBlank { "Mon" }
                val time = "%02d:%02d-%02d:%02d".format(e.startHour, e.startMinute, e.endHour, e.endMinute)
                if (e.location.isNotBlank()) "$days | $time | ${e.title} | ${e.location}"
                else "$days | $time | ${e.title} |"
            }
    }

    private fun firstScheduledDayOrdinal(daysMask: Int): Int =
        DayOfWeek.entries.indexOfFirst { HabitGrowthMath.isScheduledOn(daysMask, it) }
            .takeIf { it >= 0 } ?: 7

    private fun isHeaderRow(line: String): Boolean {
        val lower = line.lowercase()
        val hasSubject = "subject" in lower || "course" in lower || "class" in lower || "title" in lower
        val hasTime = "time" in lower || "start" in lower
        return hasSubject && hasTime && !containsTime(line)
    }

    private fun parseStructuredLine(
        line: String,
        delimiter: String,
        fallbackDayMask: Int
    ): ParsedTimetableDraft? {
        val parts = line.split(delimiter).map { it.trim() }
        if (parts.size < 3) return null

        var daysMask = 0
        var timeRange: TimeRange? = null
        var singleStart: Pair<Int, Int>? = null
        var singleEnd: Pair<Int, Int>? = null
        val textCols = mutableListOf<String>()

        for (part in parts) {
            if (part.isEmpty()) continue
            val range = extractTimeRange(part)
            if (range != null && timeRange == null) {
                timeRange = range
                continue
            }
            val single = extractSingleTime(part)
            if (single != null && timeRange == null) {
                if (singleStart == null) {
                    singleStart = single
                    continue
                } else if (singleEnd == null) {
                    singleEnd = single
                    continue
                }
            }
            val dMask = extractDaysMask(part)
            if (dMask > 0 && daysMask == 0 && stripDayWords(part).length <= 4) {
                daysMask = dMask
                continue
            }
            textCols += part
        }

        val resolvedTime = timeRange ?: run {
            val s = singleStart ?: return null
            val e = singleEnd ?: defaultEndTime(s.first, s.second)
            TimeRange(s.first, s.second, e.first, e.second)
        }
        if (!resolvedTime.isValid) return null

        val resolvedDays = when {
            daysMask > 0 -> daysMask
            fallbackDayMask > 0 -> fallbackDayMask
            else -> DailyHabitEntity.DAYS_WEEKDAYS
        }

        val title = textCols.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val location = textCols.drop(1).joinToString(" · ").trim()

        return ParsedTimetableDraft(
            title = cleanText(title),
            location = cleanText(location),
            daysMask = resolvedDays,
            startHour = resolvedTime.startHour,
            startMinute = resolvedTime.startMinute,
            endHour = resolvedTime.endHour,
            endMinute = resolvedTime.endMinute
        )
    }

    private fun parseCsvLine(line: String, fallbackDayMask: Int): ParsedTimetableDraft? {
        // Simple CSV split respecting double-quoted fields
        val fields = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    fields += sb.toString().trim()
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        fields += sb.toString().trim()
        return parseStructuredLine(fields.joinToString("|"), "|", fallbackDayMask)
    }

    private fun parseFreeformLine(line: String, resolvedDayMask: Int): ParsedTimetableDraft? {
        val rangeMatch = extractTimeRangeWithSpan(line)
        val (timeRange, matchedSpan) = if (rangeMatch != null) {
            rangeMatch
        } else {
            val singleMatch = SINGLE_TIME_REGEX.find(line) ?: return null
            val s = parseSingleMatch(singleMatch) ?: return null
            val e = defaultEndTime(s.first, s.second)
            TimeRange(s.first, s.second, e.first, e.second) to singleMatch.range
        }
        if (!timeRange.isValid) return null

        val withoutTime = (line.substring(0, matchedSpan.first) + " " + line.substring(matchedSpan.last + 1)).trim()
        val withoutDays = stripDayWords(withoutTime).trim(' ', '-', '–', '—', ':', ',', '|', '·')
        if (withoutDays.length < 2) return null

        var title = withoutDays
        var location = ""
        val roomMatch = ROOM_HINT_REGEX.find(withoutDays)
        if (roomMatch != null) {
            location = roomMatch.value.trim()
            title = (withoutDays.substring(0, roomMatch.range.first) + " " +
                withoutDays.substring(roomMatch.range.last + 1))
                .trim(' ', '-', '–', '—', ':', ',', '|', '·', '(', ')')
        }
        if (title.isBlank()) title = withoutDays

        val finalDays = if (resolvedDayMask > 0) resolvedDayMask else DailyHabitEntity.DAYS_WEEKDAYS
        return ParsedTimetableDraft(
            title = cleanText(title),
            location = cleanText(location),
            daysMask = finalDays,
            startHour = timeRange.startHour,
            startMinute = timeRange.startMinute,
            endHour = timeRange.endHour,
            endMinute = timeRange.endMinute
        )
    }

    internal fun extractDaysMask(text: String): Int {
        val lower = text.lowercase()
        if (Regex("""\b(weekdays|mon\s*-\s*fri|monday\s*-\s*friday)\b""").containsMatchIn(lower)) {
            return DailyHabitEntity.DAYS_WEEKDAYS
        }
        if (Regex("""\b(everyday|daily|every day)\b""").containsMatchIn(lower)) {
            return 0b1111111
        }
        var mask = 0
        DAY_RANGE_REGEX.findAll(text).forEach { m ->
            val startDay = parseSingleDayName(m.groupValues[1])
            val endDay = parseSingleDayName(m.groupValues[2])
            if (startDay != null && endDay != null) {
                var d = startDay.value
                val target = endDay.value
                for (step in 0..6) {
                    mask = mask or HabitGrowthMath.bitFor(DayOfWeek.of(d))
                    if (d == target) break
                    d = if (d == 7) 1 else d + 1
                }
            }
        }
        DAY_TOKENS.forEach { (regex, day) ->
            if (regex.containsMatchIn(text)) {
                mask = mask or HabitGrowthMath.bitFor(day)
            }
        }
        return mask
    }

    private fun parseSingleDayName(token: String): DayOfWeek? = when (token.lowercase().take(3)) {
        "mon" -> DayOfWeek.MONDAY
        "tue" -> DayOfWeek.TUESDAY
        "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY
        "sat" -> DayOfWeek.SATURDAY
        "sun" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun stripDayWords(text: String): String {
        var out = text
        out = DAY_RANGE_REGEX.replace(out, " ")
        out = Regex("""\b(weekdays|everyday|daily|every day)\b""", RegexOption.IGNORE_CASE).replace(out, " ")
        DAY_TOKENS.forEach { (regex, _) ->
            out = regex.replace(out, " ")
        }
        return out.replace(Regex("""[,/&]+"""), " ").replace(Regex("""\s+"""), " ").trim()
    }

    private fun containsTime(text: String): Boolean =
        TIME_RANGE_REGEX.containsMatchIn(text) ||
            COMPACT_24H_RANGE_REGEX.containsMatchIn(text) ||
            SINGLE_TIME_REGEX.containsMatchIn(text)

    private fun extractTimeRange(text: String): TimeRange? = extractTimeRangeWithSpan(text)?.first

    private fun extractTimeRangeWithSpan(text: String): Pair<TimeRange, IntRange>? {
        COMPACT_24H_RANGE_REGEX.find(text)?.let { m ->
            val sH = m.groupValues[1].toIntOrNull() ?: return null
            val sM = m.groupValues[2].toIntOrNull() ?: return null
            val eH = m.groupValues[3].toIntOrNull() ?: return null
            val eM = m.groupValues[4].toIntOrNull() ?: return null
            val range = TimeRange(sH, sM, eH, eM)
            if (range.isValid) return range to m.range
        }
        TIME_RANGE_REGEX.find(text)?.let { m ->
            val rawSH = m.groupValues[1].toIntOrNull() ?: return null
            val rawSM = m.groupValues[2].toIntOrNull() ?: 0
            val startAmPm = m.groupValues[3].lowercase()
            val rawEH = m.groupValues[4].toIntOrNull() ?: return null
            val rawEM = m.groupValues[5].toIntOrNull() ?: 0
            val endAmPm = m.groupValues[6].lowercase()

            // Require at least one minute group or AM/PM marker so plain numbers like "1-3" aren't treated as times
            val hasTimeIndicator = m.groupValues[2].isNotEmpty() ||
                m.groupValues[5].isNotEmpty() ||
                startAmPm.isNotEmpty() ||
                endAmPm.isNotEmpty()
            if (!hasTimeIndicator) return null

            val effectiveStartAmPm = if (startAmPm.isEmpty() && endAmPm.isNotEmpty() && rawSH in 1..12 && rawSH <= rawEH) {
                endAmPm
            } else {
                startAmPm
            }
            val sH = normalizeHour(rawSH, effectiveStartAmPm) ?: return null
            val eH = normalizeHour(rawEH, endAmPm) ?: return null
            if (rawSM !in 0..59 || rawEM !in 0..59) return null

            val range = TimeRange(sH, rawSM, eH, rawEM)
            if (range.isValid) return range to m.range
        }
        return null
    }

    private fun extractSingleTime(text: String): Pair<Int, Int>? {
        val m = SINGLE_TIME_REGEX.find(text) ?: return null
        return parseSingleMatch(m)
    }

    private fun parseSingleMatch(m: MatchResult): Pair<Int, Int>? {
        val rawH = m.groupValues[1].toIntOrNull() ?: return null
        val rawM = m.groupValues[2].toIntOrNull() ?: return null
        val amPm = m.groupValues[3].lowercase()
        val h = normalizeHour(rawH, amPm) ?: return null
        if (rawM !in 0..59) return null
        return h to rawM
    }

    private fun normalizeHour(hour: Int, amPm: String): Int? = when (amPm) {
        "am" -> when (hour) {
            12 -> 0
            in 1..11 -> hour
            else -> null
        }
        "pm" -> when (hour) {
            12 -> 12
            in 1..11 -> hour + 12
            else -> null
        }
        else -> if (hour in 0..23) hour else null
    }

    private fun defaultEndTime(startHour: Int, startMinute: Int): Pair<Int, Int> {
        val total = (startHour * 60 + startMinute + 60).coerceAtMost(23 * 60 + 55)
        return (total / 60) to (total % 60)
    }

    private fun cleanText(s: String): String =
        s.replace(Regex("""\s+"""), " ").trim(' ', '-', '–', '—', ':', ',', '|', '·')

    private data class TimeRange(
        val startHour: Int,
        val startMinute: Int,
        val endHour: Int,
        val endMinute: Int
    ) {
        val isValid: Boolean
            get() = startHour in 0..23 &&
                endHour in 0..23 &&
                startMinute in 0..59 &&
                endMinute in 0..59 &&
                (endHour * 60 + endMinute) > (startHour * 60 + startMinute)
    }
}
