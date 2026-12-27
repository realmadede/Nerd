package org.commitmentblocker.expenses

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.commitmentblocker.MainActivity
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class BillingCycle(val label: String, val days: Int) {
    WEEKLY("Weekly", 7),
    MONTHLY("Monthly", 30),
    QUARTERLY("Quarterly", 90),
    YEARLY("Yearly", 365);

    companion object {
        fun fromDays(days: Int): BillingCycle = entries.firstOrNull { it.days == days } ?: MONTHLY
    }
}

enum class ReminderAlertKind {
    NONE,
    SEVEN_DAYS,
    THREE_DAYS
}

data class SubscriptionCheckOutcome(
    val updatedEntity: RecurringExpenseEntity,
    val daysRemaining: Long,
    val alertKind: ReminderAlertKind,
    val shouldAutoLogRenewal: Boolean,
    val autoLogDateIso: String = "",
    val autoLogDatesIso: List<String> = emptyList(),
    val isInitialCycleLog: Boolean = false
)

/**
 * Pure offline subscription renewal & reminder logic (7-day and 3-day local alerts).
 */
object SubscriptionReminderMath {

    private const val MAX_CATCHUP_CYCLES = 12

    /**
     * Advances [cycles] billing cycles directly from [startDate] so month-end billing dates
     * like Jan 31 -> Feb 28 -> Mar 31 never permanently drift down to the 28th.
     */
    fun advanceCycles(startDate: LocalDate, cycleDays: Int, cycles: Int): LocalDate {
        val safeCycles = cycles.coerceAtLeast(0).toLong()
        return when (cycleDays) {
            30 -> startDate.plusMonths(safeCycles)
            90 -> startDate.plusMonths(safeCycles * 3L)
            365 -> startDate.plusYears(safeCycles)
            else -> startDate.plusDays(safeCycles * cycleDays.coerceAtLeast(1).toLong())
        }
    }

    fun computeCurrentCycleDate(
        startDate: LocalDate,
        cycleDays: Int,
        today: LocalDate = LocalDate.now()
    ): LocalDate {
        if (startDate.isAfter(today)) return startDate
        var current = startDate
        var cycle = 1
        while (cycle <= 1200) {
            val next = advanceCycles(startDate, cycleDays, cycle)
            if (next.isAfter(today)) break
            current = next
            cycle++
        }
        return current
    }

    fun computeNextRenewalDate(
        startDate: LocalDate,
        cycleDays: Int,
        today: LocalDate = LocalDate.now()
    ): LocalDate {
        var cycle = 1
        var next = advanceCycles(startDate, cycleDays, cycle)
        while (next.isBefore(today) && cycle < 1200) {
            cycle++
            next = advanceCycles(startDate, cycleDays, cycle)
        }
        return next
    }

    fun advanceOneCycle(date: LocalDate, cycleDays: Int): LocalDate =
        advanceCycles(date, cycleDays, 1)

    fun monthlyEquivalentMinorUnits(amountMinorUnits: Long, cycleDays: Int): Long = when (cycleDays) {
        7 -> (amountMinorUnits * 52L) / 12L
        30 -> amountMinorUnits
        90 -> amountMinorUnits / 3L
        365 -> amountMinorUnits / 12L
        else -> (amountMinorUnits * 30L) / cycleDays.coerceAtLeast(1).toLong()
    }

    fun evaluate(
        sub: RecurringExpenseEntity,
        today: LocalDate = LocalDate.now()
    ): SubscriptionCheckOutcome {
        val parsedStart = runCatching { LocalDate.parse(sub.startDateIso) }.getOrNull()
            ?: today.withDayOfMonth(sub.dayOfMonth.coerceIn(1, today.lengthOfMonth()))
        val currentCycleDate = computeCurrentCycleDate(parsedStart, sub.billingCycleDays, today)
        var nextRenewal = runCatching { LocalDate.parse(sub.nextRenewalDateIso) }.getOrNull()
            ?: computeNextRenewalDate(parsedStart, sub.billingCycleDays, today)

        val datesToLog = mutableListOf<String>()
        var isInitialLog = false
        var updatedLastLogged = sub.lastLoggedMonthIso
        val lastLoggedDate = runCatching { LocalDate.parse(sub.lastLoggedMonthIso) }.getOrNull()
        val legacyMonthIso = if (sub.billingCycleDays >= 28 && sub.lastLoggedMonthIso.length == 7) {
            sub.lastLoggedMonthIso
        } else {
            ""
        }

        if (!nextRenewal.isAfter(today)) {
            // Collect every due cycle from nextRenewal through today (anchored to parsedStart, capped to avoid floods).
            var cycle = 1
            while (cycle <= 1200) {
                val d = advanceCycles(parsedStart, sub.billingCycleDays, cycle)
                if (d.isAfter(today)) break
                if (!d.isBefore(nextRenewal)) {
                    val dIso = d.toString()
                    val alreadyCoveredByDate = lastLoggedDate != null && !d.isAfter(lastLoggedDate)
                    val alreadyCoveredByLegacyMonth = legacyMonthIso.isNotEmpty() && dIso.startsWith(legacyMonthIso)
                    if (!alreadyCoveredByDate && !alreadyCoveredByLegacyMonth && sub.lastLoggedMonthIso != dIso) {
                        datesToLog += dIso
                    }
                }
                cycle++
            }
            if (datesToLog.size > MAX_CATCHUP_CYCLES) {
                val trimmed = datesToLog.takeLast(MAX_CATCHUP_CYCLES)
                datesToLog.clear()
                datesToLog.addAll(trimmed)
            }
            if (datesToLog.isNotEmpty()) {
                updatedLastLogged = datesToLog.last()
            }
            if (!nextRenewal.isAfter(today)) {
                nextRenewal = computeNextRenewalDate(parsedStart, sub.billingCycleDays, today.plusDays(1))
            }
        } else if (sub.lastLoggedMonthIso.isBlank() && !currentCycleDate.isAfter(today)) {
            // Count the current active billing cycle immediately in Spending & monthly budgets
            isInitialLog = true
            val currentIso = currentCycleDate.toString()
            datesToLog += currentIso
            updatedLastLogged = currentIso
        }

        val shouldAutoLog = datesToLog.isNotEmpty()
        val autoLogDateIso = datesToLog.lastOrNull().orEmpty()

        val nextIso = nextRenewal.toString()
        val daysRemaining = ChronoUnit.DAYS.between(today, nextRenewal).coerceAtLeast(0L)

        val alertKind = when {
            sub.notify3DaysBefore && daysRemaining in 1L..3L && sub.lastNotified3dRenewalIso != nextIso ->
                ReminderAlertKind.THREE_DAYS
            sub.notify7DaysBefore && daysRemaining in 4L..7L && sub.lastNotified7dRenewalIso != nextIso ->
                ReminderAlertKind.SEVEN_DAYS
            else -> ReminderAlertKind.NONE
        }

        val updated = sub.copy(
            startDateIso = parsedStart.toString(),
            nextRenewalDateIso = nextIso,
            lastLoggedMonthIso = updatedLastLogged,
            lastNotified7dRenewalIso = if (alertKind == ReminderAlertKind.SEVEN_DAYS) nextIso else sub.lastNotified7dRenewalIso,
            lastNotified3dRenewalIso = if (alertKind == ReminderAlertKind.THREE_DAYS) nextIso else sub.lastNotified3dRenewalIso
        )

        return SubscriptionCheckOutcome(
            updatedEntity = updated,
            daysRemaining = daysRemaining,
            alertKind = alertKind,
            shouldAutoLogRenewal = shouldAutoLog,
            autoLogDateIso = autoLogDateIso,
            autoLogDatesIso = datesToLog,
            isInitialCycleLog = isInitialLog
        )
    }
}

object SubscriptionNotifier {
    private const val CHANNEL_ID = "nerd_subscription_reminders"
    private const val WORK_NAME = "nerd_subscription_reminder_daily"

    fun scheduleDailyCheck(context: Context) {
        val request = PeriodicWorkRequestBuilder<SubscriptionReminderWorker>(12, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    suspend fun checkAllAndNotify(context: Context, expenseDao: ExpenseDao, today: LocalDate = LocalDate.now()) {
        val subs = expenseDao.getRecurringExpensesSnapshot()
        if (subs.isEmpty()) return

        ensureChannel(context)
        val dateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
        val existingExpenses = expenseDao.getAllExpensesSnapshot().toMutableList()

        subs.forEach { sub ->
            val outcome = SubscriptionReminderMath.evaluate(sub, today)
            if (outcome.updatedEntity != sub) {
                expenseDao.upsertRecurringExpense(outcome.updatedEntity)
            }
            if (outcome.shouldAutoLogRenewal) {
                val datesToLog = outcome.autoLogDatesIso.ifEmpty {
                    listOf(outcome.autoLogDateIso.ifBlank { today.toString() })
                }
                datesToLog.forEach { logDateIso ->
                    val alreadyLogged = existingExpenses.any { exp ->
                        exp.title.equals(sub.title, ignoreCase = true) &&
                            exp.amountMinorUnits == sub.amountMinorUnits &&
                            exp.currencyCode.equals(sub.currencyCode, ignoreCase = true) &&
                            exp.localDateIso == logDateIso
                    }
                    if (!alreadyLogged) {
                        val logDate = runCatching { LocalDate.parse(logDateIso) }.getOrDefault(today)
                        val entryTimestamp = if (logDate == today) {
                            System.currentTimeMillis()
                        } else {
                            logDate.atTime(12, 0)
                                .atZone(java.time.ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli()
                        }
                        val expense = ExpenseEntity(
                            title = sub.title,
                            amountMinorUnits = sub.amountMinorUnits,
                            currencyCode = sub.currencyCode,
                            category = sub.category,
                            note = if (outcome.isInitialCycleLog) "Subscription" else "Subscription renewal",
                            timestampEpochMs = entryTimestamp,
                            localDateIso = logDateIso
                        )
                        expenseDao.insertExpense(expense)
                        existingExpenses.add(expense)
                    }
                }
            }
            if (outcome.alertKind != ReminderAlertKind.NONE) {
                val currency = SupportedCurrency.fromCode(sub.currencyCode)
                val formattedAmt = currency.formatMinorUnits(sub.amountMinorUnits)
                val renewalDate = runCatching { LocalDate.parse(outcome.updatedEntity.nextRenewalDateIso) }
                    .getOrDefault(today.plusDays(outcome.daysRemaining))
                val dayWord = if (outcome.daysRemaining == 1L) "day" else "days"
                val title = "${sub.title} renews in ${outcome.daysRemaining} $dayWord"
                val body = if (outcome.alertKind == ReminderAlertKind.THREE_DAYS) {
                    "$formattedAmt due on ${renewalDate.format(dateFmt)} — review or cancel before it charges"
                } else {
                    "$formattedAmt due on ${renewalDate.format(dateFmt)}"
                }
                postNotification(context, sub.id.toInt() * 10 + outcome.alertKind.ordinal, title, body)
            }
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Subscription Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "7-day and 3-day renewal alerts for your tracked subscriptions."
        }
        manager.createNotificationChannel(channel)
    }

    private fun postNotification(context: Context, notificationId: Int, title: String, body: String) {
        try {
            val openIntent = PendingIntent.getActivity(
                context,
                notificationId,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(notificationId, notification)
        } catch (_: Exception) {
        }
    }
}

@HiltWorker
class SubscriptionReminderWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val expenseDao: ExpenseDao
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            SubscriptionNotifier.checkAllAndNotify(appContext, expenseDao)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
