package org.commitmentblocker.focus

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.commitmentblocker.MainActivity
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject

data class TimetableStatus(
    val currentEntry: TimetableEntryEntity?,
    val nextEntry: TimetableEntryEntity?,
    val minutesUntilNext: Long?,
    val nextOccursToday: Boolean
)

data class TimetableAlarmEvent(
    val entry: TimetableEntryEntity,
    val leadMinutes: Int, // 60 or 30
    val triggerAt: ZonedDateTime
)

data class HabitReminderEvent(
    val habit: DailyHabitEntity,
    val triggerAt: ZonedDateTime
)

/**
 * Pure weekly timetable & habit reminder math (100% JVM-testable).
 * Supports simultaneous alerts, early-wakeup tolerance, and midnight-crossing slots.
 */
object TimetableMath {

    fun entriesForDay(entries: List<TimetableEntryEntity>, day: DayOfWeek): List<TimetableEntryEntity> =
        entries
            .filter { HabitGrowthMath.isScheduledOn(it.daysMask, day) }
            .sortedWith(compareBy({ it.startHour }, { it.startMinute }, { it.title.lowercase() }))

    fun formatTime(hour: Int, minute: Int): String = "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun formatTimeRange(entry: TimetableEntryEntity): String =
        "${formatTime(entry.startHour, entry.startMinute)} – ${formatTime(entry.endHour, entry.endMinute)}"

    /**
     * Returns true when [entry] is scheduled on [now]'s day and [now] is within 30 minutes
     * before its start time up until its end time.
     */
    fun isInDndPromptWindow(entry: TimetableEntryEntity, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        val today = now.toLocalDate()
        if (!HabitGrowthMath.isScheduledOn(entry.daysMask, today.dayOfWeek)) return false
        val startDt = today
            .atTime(entry.startHour.coerceIn(0, 23), entry.startMinute.coerceIn(0, 59))
            .atZone(now.zone)
        var endDt = today
            .atTime(entry.endHour.coerceIn(0, 23), entry.endMinute.coerceIn(0, 59))
            .atZone(now.zone)
        if (!endDt.isAfter(startDt)) {
            endDt = endDt.plusDays(1)
        }
        val windowStart = startDt.minusMinutes(30)
        return !now.isBefore(windowStart) && now.isBefore(endDt)
    }

    /**
     * Computes the exact wall-clock epoch ms when the current or upcoming instance of [entry] ends.
     */
    fun computeClassEndEpochMs(entry: TimetableEntryEntity, now: ZonedDateTime = ZonedDateTime.now()): Long {
        val today = now.toLocalDate()
        val startDt = today
            .atTime(entry.startHour.coerceIn(0, 23), entry.startMinute.coerceIn(0, 59))
            .atZone(now.zone)
        var endDt = today
            .atTime(entry.endHour.coerceIn(0, 23), entry.endMinute.coerceIn(0, 59))
            .atZone(now.zone)
        if (!endDt.isAfter(startDt)) {
            endDt = endDt.plusDays(1)
        }
        // If today's end already passed (e.g. triggered shortly before midnight for tomorrow's class), advance a day
        if (!endDt.isAfter(now)) {
            endDt = endDt.plusDays(1)
        }
        return endDt.toInstant().toEpochMilli()
    }

    fun findCurrentAndNext(
        entries: List<TimetableEntryEntity>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): TimetableStatus {
        if (entries.isEmpty()) return TimetableStatus(null, null, null, false)

        val todayDate = now.toLocalDate()
        val nowTime = now.toLocalTime()
        val todayEntries = entriesForDay(entries, todayDate.dayOfWeek)
        val yesterdayEntries = entriesForDay(entries, todayDate.minusDays(1).dayOfWeek)

        // Check both normal same-day slots and midnight-crossing slots (e.g., 23:00–00:30)
        val current = todayEntries.firstOrNull { e ->
            val start = LocalTime.of(e.startHour.coerceIn(0, 23), e.startMinute.coerceIn(0, 59))
            val end = LocalTime.of(e.endHour.coerceIn(0, 23), e.endMinute.coerceIn(0, 59))
            if (end.isAfter(start)) {
                !nowTime.isBefore(start) && nowTime.isBefore(end)
            } else {
                !nowTime.isBefore(start)
            }
        } ?: yesterdayEntries.firstOrNull { e ->
            val start = LocalTime.of(e.startHour.coerceIn(0, 23), e.startMinute.coerceIn(0, 59))
            val end = LocalTime.of(e.endHour.coerceIn(0, 23), e.endMinute.coerceIn(0, 59))
            !end.isAfter(start) && nowTime.isBefore(end)
        }

        // Find the earliest upcoming class across the next 7 days
        var bestEntry: TimetableEntryEntity? = null
        var bestStart: ZonedDateTime? = null
        for (dayOffset in 0L..7L) {
            val date = todayDate.plusDays(dayOffset)
            val dayEntries = entriesForDay(entries, date.dayOfWeek)
            for (e in dayEntries) {
                val startDt = date
                    .atTime(e.startHour.coerceIn(0, 23), e.startMinute.coerceIn(0, 59))
                    .atZone(now.zone)
                if (startDt.isAfter(now)) {
                    if (bestStart == null || startDt.isBefore(bestStart)) {
                        bestStart = startDt
                        bestEntry = e
                    }
                }
            }
            if (bestEntry != null) break
        }

        val minsUntil = bestStart?.let { Duration.between(now, it).toMinutes().coerceAtLeast(1L) }
        val nextToday = bestStart?.toLocalDate() == todayDate
        return TimetableStatus(
            currentEntry = current,
            nextEntry = bestEntry,
            minutesUntilNext = minsUntil,
            nextOccursToday = nextToday
        )
    }

    /**
     * Returns ALL 60m / 30m reminder triggers occurring at the earliest upcoming instant strictly
     * after [now] (so simultaneous triggers like 09:00-30m and 09:30-60m at 08:30 are all delivered).
     */
    fun findNextAlarmBatch(
        entries: List<TimetableEntryEntity>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): List<TimetableAlarmEvent> {
        val todayDate = now.toLocalDate()
        var earliestTime: ZonedDateTime? = null
        val batch = mutableListOf<TimetableAlarmEvent>()

        for (dayOffset in 0L..7L) {
            val date = todayDate.plusDays(dayOffset)
            val dayEntries = entriesForDay(entries, date.dayOfWeek)
            for (e in dayEntries) {
                val classStart = date
                    .atTime(e.startHour.coerceIn(0, 23), e.startMinute.coerceIn(0, 59))
                    .atZone(now.zone)
                val leads = buildList {
                    if (e.notify60MinBefore) add(60)
                    if (e.notify30MinBefore) add(30)
                }
                for (lead in leads) {
                    val trigger = classStart.minusMinutes(lead.toLong())
                    if (trigger.isAfter(now)) {
                        if (earliestTime == null || trigger.isBefore(earliestTime)) {
                            earliestTime = trigger
                            batch.clear()
                            batch.add(TimetableAlarmEvent(e, lead, trigger))
                        } else if (trigger.isEqual(earliestTime)) {
                            batch.add(TimetableAlarmEvent(e, lead, trigger))
                        }
                    }
                }
            }
        }
        return batch
    }

    fun findNextAlarmTrigger(
        entries: List<TimetableEntryEntity>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): TimetableAlarmEvent? = findNextAlarmBatch(entries, now).firstOrNull()

    /**
     * Returns ALL daily Habit reminder cues occurring at the earliest upcoming instant strictly
     * after [now], skipping today if the habit is already completed.
     */
    fun findNextHabitReminderBatch(
        habits: List<DailyHabitEntity>,
        logs: List<HabitLogEntity>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): List<HabitReminderEvent> {
        val withReminders = habits.filter { it.reminderHour in 0..23 && it.reminderMinute in 0..59 }
        if (withReminders.isEmpty()) return emptyList()

        val todayDate = now.toLocalDate()
        val logsByHabit = logs.groupBy { it.habitId }
        var earliestTime: ZonedDateTime? = null
        val batch = mutableListOf<HabitReminderEvent>()

        for (habit in withReminders) {
            val statsToday = HabitGrowthMath.computeStats(habit, logsByHabit[habit.id].orEmpty(), todayDate, now.zone)
            for (dayOffset in 0L..7L) {
                val date = todayDate.plusDays(dayOffset)
                if (!HabitGrowthMath.isScheduledOn(habit.scheduledDaysMask, date)) continue
                if (dayOffset == 0L && statsToday.isDoneToday) continue
                val trigger = date.atTime(habit.reminderHour, habit.reminderMinute).atZone(now.zone)
                if (trigger.isAfter(now)) {
                    if (earliestTime == null || trigger.isBefore(earliestTime)) {
                        earliestTime = trigger
                        batch.clear()
                        batch.add(HabitReminderEvent(habit, trigger))
                    } else if (trigger.isEqual(earliestTime)) {
                        batch.add(HabitReminderEvent(habit, trigger))
                    }
                    break
                }
            }
        }
        return batch
    }

    fun findNextHabitReminder(
        habits: List<DailyHabitEntity>,
        logs: List<HabitLogEntity>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): HabitReminderEvent? = findNextHabitReminderBatch(habits, logs, now).firstOrNull()
}

object TimetableAlarmScheduler {
    const val ACTION_TIMETABLE_REMINDER = "org.commitmentblocker.action.TIMETABLE_REMINDER"
    const val ACTION_TIMETABLE_SNOOZE = "org.commitmentblocker.action.TIMETABLE_SNOOZE"
    const val ACTION_TIMETABLE_DISMISS = "org.commitmentblocker.action.TIMETABLE_DISMISS"
    const val ACTION_TIMETABLE_SILENCE_CLASS = "org.commitmentblocker.action.TIMETABLE_SILENCE_CLASS"
    const val ACTION_TIMETABLE_RESTORE_DND = "org.commitmentblocker.action.TIMETABLE_RESTORE_DND"
    const val ACTION_HABIT_REMINDER = "org.commitmentblocker.action.HABIT_REMINDER"
    const val EXTRA_TRIGGER_EPOCH_MS = "extra_trigger_epoch_ms"
    const val EXTRA_SNOOZE_NOW = "extra_snooze_now"

    private const val REQ_TIMETABLE = 4301
    private const val REQ_HABIT = 4302
    private const val REQ_TIMETABLE_SNOOZE = 4303
    private const val REQ_TIMETABLE_RESTORE_DND = 4304
    private const val SNOOZE_DURATION_MS = 10 * 60_000L
    private const val CHANNEL_TIMETABLE = "nerd_timetable_reminders"
    private const val CHANNEL_TIMETABLE_ALARM = "nerd_timetable_alarms"
    private const val CHANNEL_HABIT = "nerd_habit_reminders"

    fun scheduleNextTimetableAlarm(
        context: Context,
        entries: List<TimetableEntryEntity>,
        referenceNow: ZonedDateTime = ZonedDateTime.now()
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextBatch = TimetableMath.findNextAlarmBatch(entries, referenceNow)
        val baseIntent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_TIMETABLE_REMINDER
        }
        if (nextBatch.isEmpty()) {
            val existing = PendingIntent.getBroadcast(
                context, REQ_TIMETABLE, baseIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (existing != null) am.cancel(existing)
            return
        }

        val triggerMs = nextBatch.first().triggerAt.toInstant().toEpochMilli()
        val intent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_TIMETABLE_REMINDER
            putExtra(EXTRA_TRIGGER_EPOCH_MS, triggerMs)
        }
        val pi = PendingIntent.getBroadcast(
            context, REQ_TIMETABLE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, triggerMs, pi)
    }

    fun scheduleNextHabitReminder(
        context: Context,
        habits: List<DailyHabitEntity>,
        logs: List<HabitLogEntity>,
        referenceNow: ZonedDateTime = ZonedDateTime.now()
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextBatch = TimetableMath.findNextHabitReminderBatch(habits, logs, referenceNow)
        val baseIntent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_HABIT_REMINDER
        }
        if (nextBatch.isEmpty()) {
            val existing = PendingIntent.getBroadcast(
                context, REQ_HABIT, baseIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (existing != null) am.cancel(existing)
            return
        }

        val triggerMs = nextBatch.first().triggerAt.toInstant().toEpochMilli()
        val intent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_HABIT_REMINDER
            putExtra(EXTRA_TRIGGER_EPOCH_MS, triggerMs)
        }
        val pi = PendingIntent.getBroadcast(
            context, REQ_HABIT, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, triggerMs, pi)
    }

    internal fun scheduleExactOrFallback(am: AlarmManager, triggerEpochMs: Long, pi: PendingIntent) {
        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerEpochMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerEpochMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerEpochMs, pi)
        } catch (_: Exception) {
        }
    }

    fun postTimetableNotification(
        context: Context,
        entryId: Long,
        title: String,
        location: String,
        startTime: String,
        leadMinutes: Int
    ) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_TIMETABLE,
                "Timetable Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "1-hour and 30-minute alerts before your scheduled classes."
            }
            nm.createNotificationChannel(channel)

            val leadLabel = if (leadMinutes >= 60) "in 1 hour" else "in $leadMinutes min"
            val notifTitle = "$title $leadLabel"
            val body = buildString {
                append("Starts at $startTime")
                if (location.isNotBlank()) append(" · $location")
            }
            val openIntent = PendingIntent.getActivity(
                context,
                (entryId.toInt() * 100) + leadMinutes,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_TIMETABLE)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(notifTitle)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(4400 + (entryId.toInt() % 50) * 2 + if (leadMinutes >= 60) 0 else 1, notification)
        } catch (_: Exception) {
        }
    }

    fun triggerTimetableAlarm(
        context: Context,
        entryId: Long,
        title: String,
        location: String,
        startTime: String,
        timeRange: String,
        endTime: String,
        endEpochMs: Long,
        leadMinutes: Int,
        isSnoozed: Boolean = false
    ) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_TIMETABLE_ALARM,
                "Timetable Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen ringing alarms before scheduled classes."
                setSound(null, null) // TimetableAlarmRinger owns the USAGE_ALARM ringtone + fade-in
                enableVibration(false)
                setBypassDnd(true)
            }
            nm.createNotificationChannel(channel)

            val notifId = 4450 + (entryId.toInt().and(0x3F)) * 2 + if (leadMinutes >= 60) 0 else 1
            val fullScreenIntent = TimetableAlarmActivity.buildIntent(
                context = context,
                entryId = entryId,
                title = title,
                location = location,
                startTime = startTime,
                timeRange = timeRange,
                endTime = endTime,
                endEpochMs = endEpochMs,
                leadMinutes = leadMinutes,
                isSnoozed = isSnoozed,
                notificationId = notifId
            )
            val fullScreenPi = PendingIntent.getActivity(
                context,
                notifId,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val dismissIntent = Intent(context, TimetableAlarmReceiver::class.java).apply {
                action = ACTION_TIMETABLE_DISMISS
                putExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, notifId)
            }
            val dismissPi = PendingIntent.getBroadcast(
                context,
                notifId + 1000,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val snoozeIntent = Intent(context, TimetableAlarmReceiver::class.java).apply {
                action = ACTION_TIMETABLE_SNOOZE
                putExtra(EXTRA_SNOOZE_NOW, true)
                putExtra(TimetableAlarmActivity.EXTRA_ENTRY_ID, entryId)
                putExtra(TimetableAlarmActivity.EXTRA_TITLE, title)
                putExtra(TimetableAlarmActivity.EXTRA_LOCATION, location)
                putExtra(TimetableAlarmActivity.EXTRA_START_TIME, startTime)
                putExtra(TimetableAlarmActivity.EXTRA_TIME_RANGE, timeRange)
                putExtra(TimetableAlarmActivity.EXTRA_END_TIME, endTime)
                putExtra(TimetableAlarmActivity.EXTRA_END_EPOCH_MS, endEpochMs)
                putExtra(TimetableAlarmActivity.EXTRA_LEAD_MINUTES, leadMinutes)
                putExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, notifId)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context,
                notifId + 2000,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val leadLabel = when {
                isSnoozed -> "snoozed"
                leadMinutes >= 60 -> "in 1 hour"
                else -> "in $leadMinutes min"
            }
            val body = buildString {
                append("Starts at $startTime")
                if (location.isNotBlank()) append(" · $location")
            }

            TimetableAlarmRinger.start(context)

            val builder = NotificationCompat.Builder(context, CHANNEL_TIMETABLE_ALARM)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("$title · $leadLabel")
                .setContentText(body)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(fullScreenPi)
                .setFullScreenIntent(fullScreenPi, true)
                .setDeleteIntent(dismissPi)

            val isDndActive = DndController(context.applicationContext).isSystemDndActive()
            if ((leadMinutes <= 30 || isSnoozed) && !isDndActive) {
                val silenceIntent = Intent(context, TimetableAlarmReceiver::class.java).apply {
                    action = ACTION_TIMETABLE_SILENCE_CLASS
                    putExtra(TimetableAlarmActivity.EXTRA_END_EPOCH_MS, endEpochMs)
                    putExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, notifId)
                }
                val silencePi = PendingIntent.getBroadcast(
                    context,
                    notifId + 3000,
                    silenceIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "Silence", silencePi)
            }
            builder.addAction(0, "Dismiss", dismissPi)
            builder.addAction(0, "Snooze 10m", snoozePi)

            nm.notify(notifId, builder.build())

            // Also attempt direct full-screen launch for unlocked devices when permitted
            runCatching { context.startActivity(fullScreenIntent) }
        } catch (_: Exception) {
        }
    }

    fun scheduleClassDndRestore(context: Context, endEpochMs: Long) {
        if (endEpochMs <= System.currentTimeMillis()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_TIMETABLE_RESTORE_DND
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_TIMETABLE_RESTORE_DND,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, endEpochMs, pi)
    }

    fun scheduleSnoozeAlarm(
        context: Context,
        entryId: Long,
        title: String,
        location: String,
        startTime: String,
        timeRange: String,
        endTime: String,
        endEpochMs: Long,
        leadMinutes: Int
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerMs = System.currentTimeMillis() + SNOOZE_DURATION_MS
        val intent = Intent(context, TimetableAlarmReceiver::class.java).apply {
            action = ACTION_TIMETABLE_SNOOZE
            putExtra(EXTRA_SNOOZE_NOW, false)
            putExtra(TimetableAlarmActivity.EXTRA_ENTRY_ID, entryId)
            putExtra(TimetableAlarmActivity.EXTRA_TITLE, title)
            putExtra(TimetableAlarmActivity.EXTRA_LOCATION, location)
            putExtra(TimetableAlarmActivity.EXTRA_START_TIME, startTime)
            putExtra(TimetableAlarmActivity.EXTRA_TIME_RANGE, timeRange)
            putExtra(TimetableAlarmActivity.EXTRA_END_TIME, endTime)
            putExtra(TimetableAlarmActivity.EXTRA_END_EPOCH_MS, endEpochMs)
            putExtra(TimetableAlarmActivity.EXTRA_LEAD_MINUTES, leadMinutes)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_TIMETABLE_SNOOZE + (entryId.toInt().and(0x3F)),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, triggerMs, pi)
    }

    fun postHabitNotification(context: Context, habitId: Long, title: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_HABIT,
                "Habit Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Gentle daily cues for your growth habits."
            }
            nm.createNotificationChannel(channel)

            val openIntent = PendingIntent.getActivity(
                context,
                4500 + (habitId.toInt() % 100),
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_HABIT)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText("Scheduled habit cue")
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(4500 + (habitId.toInt() % 100), notification)
        } catch (_: Exception) {
        }
    }
}

/**
 * Non-exported internal receiver for Timetable & Habit alarms.
 * Fires ALL simultaneous reminders scheduled at the target minute and advances the next
 * scheduling baseline past the fired instant so early wakeups never cause duplicate loops.
 */
@AndroidEntryPoint
class TimetableAlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var focusAndTodoDao: FocusAndTodoDao
    @Inject lateinit var dndController: DndController
    @Inject lateinit var focusTimerController: FocusTimerController

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = ZonedDateTime.now()
                val scheduledMs = intent.getLongExtra(TimetableAlarmScheduler.EXTRA_TRIGGER_EPOCH_MS, 0L)
                val scheduledTime = if (scheduledMs > 0L) {
                    ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(scheduledMs), now.zone)
                } else {
                    now
                }
                // Scan slightly before scheduledTime so early delivery (e.g., 5ms before) finds the exact batch
                val batchAnchor = scheduledTime.minusSeconds(30)
                val nextBaseline = (if (now.isAfter(scheduledTime)) now else scheduledTime).plusSeconds(5)

                when (action) {
                    TimetableAlarmScheduler.ACTION_TIMETABLE_REMINDER -> {
                        val entries = focusAndTodoDao.getTimetableEntriesSnapshot()
                        val dueBatch = TimetableMath.findNextAlarmBatch(entries, batchAnchor)
                            .filter { !it.triggerAt.isAfter(nextBaseline) }
                        dueBatch.forEach { ev ->
                            val startFormatted = TimetableMath.formatTime(ev.entry.startHour, ev.entry.startMinute)
                            val endFormatted = TimetableMath.formatTime(ev.entry.endHour, ev.entry.endMinute)
                            val endEpochMs = TimetableMath.computeClassEndEpochMs(ev.entry, now)
                            if (ev.entry.ringAsAlarm) {
                                TimetableAlarmScheduler.triggerTimetableAlarm(
                                    context = context,
                                    entryId = ev.entry.id,
                                    title = ev.entry.title,
                                    location = ev.entry.location,
                                    startTime = startFormatted,
                                    timeRange = TimetableMath.formatTimeRange(ev.entry),
                                    endTime = endFormatted,
                                    endEpochMs = endEpochMs,
                                    leadMinutes = ev.leadMinutes,
                                    isSnoozed = false
                                )
                            } else {
                                TimetableAlarmScheduler.postTimetableNotification(
                                    context = context,
                                    entryId = ev.entry.id,
                                    title = ev.entry.title,
                                    location = ev.entry.location,
                                    startTime = startFormatted,
                                    leadMinutes = ev.leadMinutes
                                )
                            }
                        }
                        TimetableAlarmScheduler.scheduleNextTimetableAlarm(context, entries, nextBaseline)
                    }
                    TimetableAlarmScheduler.ACTION_TIMETABLE_SILENCE_CLASS -> {
                        TimetableAlarmRinger.stop()
                        val notifId = intent.getIntExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, 0)
                        if (notifId != 0) {
                            runCatching {
                                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                nm.cancel(notifId)
                            }
                        }
                        val endEpochMs = intent.getLongExtra(TimetableAlarmActivity.EXTRA_END_EPOCH_MS, 0L)
                            .takeIf { it > System.currentTimeMillis() }
                            ?: (System.currentTimeMillis() + 90 * 60_000L)
                        if (dndController.enableClassDndUntil(endEpochMs)) {
                            TimetableAlarmScheduler.scheduleClassDndRestore(context, endEpochMs)
                        } else if (!dndController.hasDndPermission()) {
                            runCatching { context.startActivity(dndController.createDndSettingsIntent()) }
                        }
                    }
                    TimetableAlarmScheduler.ACTION_TIMETABLE_RESTORE_DND -> {
                        val focusActive = focusTimerController.state.value.isRunning &&
                            !focusTimerController.state.value.isBreakPhase
                        dndController.restoreClassDndIfDue(isFocusSessionActive = focusActive)
                    }
                    TimetableAlarmScheduler.ACTION_TIMETABLE_DISMISS -> {
                        TimetableAlarmRinger.stop()
                        val notifId = intent.getIntExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, 0)
                        if (notifId != 0) {
                            runCatching {
                                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                nm.cancel(notifId)
                            }
                        }
                    }
                    TimetableAlarmScheduler.ACTION_TIMETABLE_SNOOZE -> {
                        val snoozeNow = intent.getBooleanExtra(TimetableAlarmScheduler.EXTRA_SNOOZE_NOW, false)
                        val entryId = intent.getLongExtra(TimetableAlarmActivity.EXTRA_ENTRY_ID, 0L)
                        val title = intent.getStringExtra(TimetableAlarmActivity.EXTRA_TITLE).orEmpty().ifBlank { "Upcoming Class" }
                        val location = intent.getStringExtra(TimetableAlarmActivity.EXTRA_LOCATION).orEmpty()
                        val startTime = intent.getStringExtra(TimetableAlarmActivity.EXTRA_START_TIME).orEmpty().ifBlank { "08:00" }
                        val timeRange = intent.getStringExtra(TimetableAlarmActivity.EXTRA_TIME_RANGE).orEmpty()
                        val endTime = intent.getStringExtra(TimetableAlarmActivity.EXTRA_END_TIME).orEmpty()
                        val endEpochMs = intent.getLongExtra(TimetableAlarmActivity.EXTRA_END_EPOCH_MS, 0L)
                        val leadMinutes = intent.getIntExtra(TimetableAlarmActivity.EXTRA_LEAD_MINUTES, 30)
                        if (snoozeNow) {
                            TimetableAlarmRinger.stop()
                            val notifId = intent.getIntExtra(TimetableAlarmActivity.EXTRA_NOTIFICATION_ID, 0)
                            if (notifId != 0) {
                                runCatching {
                                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                    nm.cancel(notifId)
                                }
                            }
                            TimetableAlarmScheduler.scheduleSnoozeAlarm(
                                context = context,
                                entryId = entryId,
                                title = title,
                                location = location,
                                startTime = startTime,
                                timeRange = timeRange,
                                endTime = endTime,
                                endEpochMs = endEpochMs,
                                leadMinutes = leadMinutes
                            )
                        } else {
                            TimetableAlarmScheduler.triggerTimetableAlarm(
                                context = context,
                                entryId = entryId,
                                title = title,
                                location = location,
                                startTime = startTime,
                                timeRange = timeRange,
                                endTime = endTime,
                                endEpochMs = endEpochMs,
                                leadMinutes = leadMinutes,
                                isSnoozed = true
                            )
                        }
                    }
                    TimetableAlarmScheduler.ACTION_HABIT_REMINDER -> {
                        val habits = focusAndTodoDao.getHabitsSnapshot()
                        val logs = focusAndTodoDao.getHabitLogsSnapshot()
                        val dueBatch = TimetableMath.findNextHabitReminderBatch(habits, logs, batchAnchor)
                            .filter { !it.triggerAt.isAfter(nextBaseline) }
                        dueBatch.forEach { ev ->
                            val stats = HabitGrowthMath.computeStats(ev.habit, logs.filter { it.habitId == ev.habit.id })
                            if (stats.isScheduledToday && !stats.isDoneToday) {
                                TimetableAlarmScheduler.postHabitNotification(context, ev.habit.id, ev.habit.title)
                            }
                        }
                        TimetableAlarmScheduler.scheduleNextHabitReminder(context, habits, logs, nextBaseline)
                    }
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Exported receiver exclusively for OS boot, app update, and clock/timezone change broadcasts
 * so Timetable & Habit alarms stay armed without exposing custom reminder actions to third-party apps.
 */
@AndroidEntryPoint
class TimetableBootReceiver : BroadcastReceiver() {

    @Inject lateinit var focusAndTodoDao: FocusAndTodoDao
    @Inject lateinit var dndController: DndController
    @Inject lateinit var focusTimerController: FocusTimerController

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in HANDLED_ACTIONS) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entries = focusAndTodoDao.getTimetableEntriesSnapshot()
                TimetableAlarmScheduler.scheduleNextTimetableAlarm(context, entries)
                val habits = focusAndTodoDao.getHabitsSnapshot()
                val logs = focusAndTodoDao.getHabitLogsSnapshot()
                TimetableAlarmScheduler.scheduleNextHabitReminder(context, habits, logs)

                val pendingDndEnd = dndController.getPendingClassDndEndEpochMs()
                if (pendingDndEnd > 0L) {
                    if (pendingDndEnd <= System.currentTimeMillis()) {
                        val focusActive = focusTimerController.state.value.isRunning &&
                            !focusTimerController.state.value.isBreakPhase
                        dndController.restoreClassDndIfDue(isFocusSessionActive = focusActive)
                    } else {
                        TimetableAlarmScheduler.scheduleClassDndRestore(context, pendingDndEnd)
                    }
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
