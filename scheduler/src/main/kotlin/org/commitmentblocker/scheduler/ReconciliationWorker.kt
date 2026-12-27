package org.commitmentblocker.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.enforcement.BedtimeLockController
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import org.commitmentblocker.persistence.WidgetRefreshSignal
import org.commitmentblocker.usage.ForegroundMonitorService
import org.commitmentblocker.usage.UsageStatsTracker

/**
 * Periodic and event-driven WorkManager worker that reconciles time anchors,
 * daily resets, usage stats, commitment expiration, and DevicePolicyManager state.
 *
 * Ensures that killing the app process or rebooting the device cannot silently
 * disable enforcement.
 */
@HiltWorker
class ReconciliationWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val usageStatsTracker: UsageStatsTracker,
    private val bedtimeLockController: BedtimeLockController,
    private val repository: CommitmentRepository,
    private val scheduler: CommitmentScheduler
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            WORKER_CHANNEL_ID,
            "Commitment Sync",
            NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(appContext, WORKER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nerd Shield")
            .setContentText("Checking commitment status")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ForegroundInfo(
                WORKER_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            ForegroundInfo(WORKER_NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        return try {
            val outcome = usageStatsTracker.reconcileUsageAndEnforce()

            when (outcome.commitmentStatus) {
                CommitmentStatus.ACTIVE -> {
                    // Android 12+ can reject FGS starts from background workers; never let that
                    // abort midnight reset scheduling or the widget refresh below.
                    try {
                        ForegroundMonitorService.start(appContext)
                    } catch (_: Exception) {
                    }
                    val load = repository.loadVerifiedActiveCommitment()
                    if (load is CommitmentLoadResult.Valid) {
                        scheduler.scheduleNextMidnightReset(
                            trustedNowEpochMs = outcome.trustedNowEpochMs,
                            commitmentTimezoneId = load.commitment.timezoneId
                        )
                    }
                }
                CommitmentStatus.EXPIRED, null -> {
                    bedtimeLockController.invalidateCache()
                    ForegroundMonitorService.stop(appContext)
                    scheduler.cancelMidnightReset()
                    if (outcome.commitmentStatus == CommitmentStatus.EXPIRED || outcome.expiredNow) {
                        scheduler.cancelPeriodicReconciliation()
                    }
                }
                else -> Unit
            }
            // Midnight reset, boot, time change and the 15-minute pass all end here, so the Home Screen
            // widget never keeps showing yesterday's day count, allowances or score.
            WidgetRefreshSignal.send(appContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private companion object {
        const val WORKER_CHANNEL_ID = "commitment_reconciliation_worker"
        const val WORKER_NOTIFICATION_ID = 4102
    }
}
