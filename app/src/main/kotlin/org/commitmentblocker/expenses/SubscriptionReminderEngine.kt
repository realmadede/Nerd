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
    val shouldAutoLogRenewal: Boolean
)

/**
 * Pure offline subscription renewal & reminder logic (7-day and 3-day local alerts).
 */
object SubscriptionReminderMath {

    fun computeNextRenewalDate(
        startDate: LocalDate,
        cycleDays: Int,
        today: LocalDate = LocalDate.now()
    ): LocalDate {
        var next = advanceOneCycle(startDate, cycleDays)
        var guard = 0
        while (next.isBefore(today) && guard < 1200) {
            next = advanceOneCycle(next, cycleDays)
            guard++
        }
        return next
    }

    fun advanceOneCycle(date: LocalDate, cycleDays: Int): LocalDate = when (cycleDays) {
        30 -> date.plusMonths(1)
        90 -> date.plusMonths(3)
        365 -> date.plusYears(1)
        else -> date.plusDays(cycleDays.coerceAtLeast(1).toLong())
    }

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
        var nextRenewal = runCatching { LocalDate.parse(sub.nextRenewalDateIso) }.getOrNull()
            ?: computeNextRenewalDate(parsedStart, sub.billingCycleDays, today)

        var shouldAutoLog = false
        val monthIso = today.toString().substring(0, 7)

        if (!nextRenewal.isAfter(today)) {
            if (sub.lastLoggedMonthIso != nextRenewal.toString() && sub.lastLoggedMonthIso != monthIso) {
                shouldAutoLog = true
            }
            if (nextRenewal.isBefore(today)) {
                nextRenewal = computeNextRenewalDate(parsedStart, sub.billingCycleDays, today)
            }
        }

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
            lastLoggedMonthIso = if (shouldAutoLog) nextIso else sub.lastLoggedMonthIso,
            lastNotified7dRenewalIso = if (alertKind == ReminderAlertKind.SEVEN_DAYS) nextIso else sub.lastNotified7dRenewalIso,
            lastNotified3dRenewalIso = if (alertKind == ReminderAlertKind.THREE_DAYS) nextIso else sub.lastNotified3dRenewalIso
        )

        return SubscriptionCheckOutcome(
            updatedEntity = updated,
            daysRemaining = daysRemaining,
            alertKind = alertKind,
            shouldAutoLogRenewal = shouldAutoLog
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

        subs.forEach { sub ->
            val outcome = SubscriptionReminderMath.evaluate(sub, today)
            if (outcome.updatedEntity != sub) {
                expenseDao.upsertRecurringExpense(outcome.updatedEntity)
            }
            if (outcome.shouldAutoLogRenewal) {
                expenseDao.insertExpense(
                    ExpenseEntity(
                        title = sub.title,
                        amountMinorUnits = sub.amountMinorUnits,
                        currencyCode = sub.currencyCode,
                        category = sub.category,
                        note = "Subscription renewal",
                        timestampEpochMs = System.currentTimeMillis(),
                        localDateIso = today.toString()
                    )
                )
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
