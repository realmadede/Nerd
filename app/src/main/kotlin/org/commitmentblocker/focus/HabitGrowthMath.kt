package org.commitmentblocker.focus

import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.HabitLogEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class HabitDayState {
    DONE,
    MISSED,
    REST,
    TODAY_PENDING
}

data class HabitStats(
    val todayValue: Int,
    val targetValue: Int,
    val isDoneToday: Boolean,
    val isScheduledToday: Boolean,
    val currentStreak: Int,
    val bestStreak: Int,
    val consistency30dPct: Int,
    val last7Days: List<HabitDayState>, // oldest (today-6) .. today
    val neverMissTwiceNudge: Boolean
)

/**
 * Pure behavioral growth & consistency calculations for Check, Count, and Timed habits.
 * Respects custom weekly schedules (rest days never break streaks) and tracks real
 * 30-day consistency plus "Never Miss Twice" recovery nudges.
 */
object HabitGrowthMath {

    fun bitFor(day: DayOfWeek): Int = 1 shl (day.value - 1) // Mon=1 .. Sun=64

    fun isScheduledOn(daysMask: Int, day: DayOfWeek): Boolean {
        val safeMask = if (daysMask <= 0) DailyHabitEntity.DAYS_EVERY_DAY else daysMask
        return (safeMask and bitFor(day)) != 0
    }

    fun isScheduledOn(daysMask: Int, date: LocalDate): Boolean = isScheduledOn(daysMask, date.dayOfWeek)

    fun toggleDay(daysMask: Int, day: DayOfWeek): Int {
        val next = daysMask xor bitFor(day)
        return if (next == 0) daysMask else next // Always keep at least 1 scheduled day
    }

    fun formatDaysSummary(daysMask: Int): String {
        val safe = if (daysMask <= 0) DailyHabitEntity.DAYS_EVERY_DAY else daysMask
        if (safe == DailyHabitEntity.DAYS_EVERY_DAY) return "Every day"
        if (safe == DailyHabitEntity.DAYS_WEEKDAYS) return "Weekdays"
        val weekend = bitFor(DayOfWeek.SATURDAY) or bitFor(DayOfWeek.SUNDAY)
        if (safe == weekend) return "Weekends"
        val labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return DayOfWeek.entries.mapIndexedNotNull { idx, day ->
            if ((safe and bitFor(day)) != 0) labels[idx] else null
        }.joinToString(" · ")
    }

    fun computeStats(
        habit: DailyHabitEntity,
        logsForHabit: List<HabitLogEntity>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): HabitStats {
        val target = habit.targetValue.coerceAtLeast(1)
        val mask = if (habit.scheduledDaysMask <= 0) DailyHabitEntity.DAYS_EVERY_DAY else habit.scheduledDaysMask
        val valueByDate = HashMap<LocalDate, Int>(logsForHabit.size + 1)
        logsForHabit.forEach { log ->
            val d = runCatching { LocalDate.parse(log.localDateIso) }.getOrNull() ?: return@forEach
            val prev = valueByDate[d] ?: 0
            if (log.completedValue > prev) valueByDate[d] = log.completedValue
        }
        // Backward compatibility with legacy habits that only stored lastCompletedDateIso
        if (habit.lastCompletedDateIso.isNotBlank()) {
            runCatching { LocalDate.parse(habit.lastCompletedDateIso) }.getOrNull()?.let { legacyDate ->
                if ((valueByDate[legacyDate] ?: 0) < target) {
                    valueByDate[legacyDate] = target
                }
            }
        }

        fun isCompleted(date: LocalDate): Boolean = (valueByDate[date] ?: 0) >= target

        val todayVal = valueByDate[today] ?: 0
        val doneToday = todayVal >= target
        val scheduledToday = isScheduledOn(mask, today)

        // Last 7 days dot strip (oldest -> today)
        val last7 = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val scheduled = isScheduledOn(mask, date)
            when {
                isCompleted(date) -> HabitDayState.DONE
                !scheduled -> HabitDayState.REST
                date == today -> HabitDayState.TODAY_PENDING
                else -> HabitDayState.MISSED
            }
        }

        // Current streak: walk backward over scheduled days (unscheduled rest days don't break it!)
        var currentStreak = 0
        var cursor = if (doneToday) today else today.minusDays(1)
        var guard = 0
        while (guard < 400) {
            if (isCompleted(cursor)) {
                currentStreak++
                cursor = cursor.minusDays(1)
            } else if (!isScheduledOn(mask, cursor)) {
                cursor = cursor.minusDays(1)
            } else {
                break
            }
            guard++
        }

        // Best streak: scan full historical completed dates (respecting rest days) so
        // restored logs or past streaks are always reflected accurately.
        var historicalBest = 0
        val completedDates = valueByDate.entries
            .filter { it.value >= target }
            .map { it.key }
            .sorted()
        if (completedDates.isNotEmpty()) {
            var run = 0
            var prevDate: LocalDate? = null
            for (date in completedDates) {
                if (prevDate == null) {
                    run = 1
                } else {
                    // Check if any scheduled day was missed strictly between prevDate and date
                    var missedScheduled = false
                    var gap = prevDate.plusDays(1)
                    while (gap.isBefore(date)) {
                        if (isScheduledOn(mask, gap)) {
                            missedScheduled = true
                            break
                        }
                        gap = gap.plusDays(1)
                    }
                    run = if (!missedScheduled) run + 1 else 1
                }
                if (run > historicalBest) historicalBest = run
                prevDate = date
            }
        }
        val bestStreak = maxOf(
            habit.bestStreak,
            currentStreak,
            historicalBest,
            if (logsForHabit.isEmpty()) habit.currentStreak else 0
        )

        // 30-day consistency % across scheduled days since habit creation (at least today)
        val createdDate = if (habit.createdAtEpochMs > 0L) {
            Instant.ofEpochMilli(habit.createdAtEpochMs).atZone(zone).toLocalDate()
        } else {
            today
        }
        val windowStart = maxOf(createdDate, today.minusDays(29))
        var scheduledCount = 0
        var completedCount = 0
        var d = windowStart
        while (!d.isAfter(today)) {
            val done = isCompleted(d)
            if (isScheduledOn(mask, d)) {
                scheduledCount++
                if (done) completedCount++
            } else if (done) {
                // Extra credit on rest day counts without exceeding 100%
                completedCount++
            }
            d = d.plusDays(1)
        }
        val consistencyPct = if (scheduledCount > 0) {
            ((completedCount * 100) / scheduledCount).coerceIn(0, 100)
        } else {
            if (doneToday) 100 else 0
        }

        // "Never miss twice": true when today is scheduled & not yet done, and the most recent
        // scheduled day before today (after habit creation) was missed.
        var prevScheduledMissed = false
        if (scheduledToday && !doneToday) {
            var check = today.minusDays(1)
            var lookback = 0
            while (lookback < 7 && !check.isBefore(createdDate)) {
                if (isScheduledOn(mask, check)) {
                    prevScheduledMissed = !isCompleted(check)
                    break
                }
                check = check.minusDays(1)
                lookback++
            }
        }

        return HabitStats(
            todayValue = todayVal,
            targetValue = target,
            isDoneToday = doneToday,
            isScheduledToday = scheduledToday,
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            consistency30dPct = consistencyPct,
            last7Days = last7,
            neverMissTwiceNudge = prevScheduledMissed
        )
    }
}
