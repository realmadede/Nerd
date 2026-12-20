package org.commitmentblocker.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import org.commitmentblocker.commitment.DailyResetEvaluator
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommitmentScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dailyResetEvaluator: DailyResetEvaluator
) {

    fun schedulePeriodicReconciliation() {
        val request = PeriodicWorkRequestBuilder<ReconciliationWorker>(
            15, TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateReconciliation() {
        val request = OneTimeWorkRequestBuilder<ReconciliationWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelPeriodicReconciliation() {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
    }

    fun scheduleNextMidnightReset(trustedNowEpochMs: Long, commitmentTimezoneId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextMidnightMs = dailyResetEvaluator.nextMidnightEpochMs(trustedNowEpochMs, commitmentTimezoneId)
        val pendingIntent = midnightPendingIntent()

        val canUseExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        if (canUseExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMidnightMs, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMidnightMs, pendingIntent)
        }
    }

    fun cancelMidnightReset() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(midnightPendingIntent())
    }

    private fun midnightPendingIntent(): PendingIntent {
        val intent = Intent(context, MidnightResetReceiver::class.java).apply {
            action = ACTION_MIDNIGHT_RESET
        }
        return PendingIntent.getBroadcast(
            context,
            MIDNIGHT_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_MIDNIGHT_RESET = "org.commitmentblocker.action.MIDNIGHT_RESET"
        private const val UNIQUE_PERIODIC_WORK_NAME = "commitment_periodic_reconciliation"
        private const val UNIQUE_IMMEDIATE_WORK_NAME = "commitment_immediate_reconciliation"
        private const val MIDNIGHT_REQUEST_CODE = 5101
    }
}
