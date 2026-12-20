package org.commitmentblocker.scheduler

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.commitmentblocker.commitment.CommitmentStatus
import org.commitmentblocker.enforcement.EnforcementCoordinator
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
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
    private val enforcementCoordinator: EnforcementCoordinator,
    private val repository: CommitmentRepository,
    private val scheduler: CommitmentScheduler
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            usageStatsTracker.reconcileUsageAndEnforce()
            val outcome = enforcementCoordinator.reconcile()

            when (outcome.commitmentStatus) {
                CommitmentStatus.ACTIVE -> {
                    ForegroundMonitorService.start(appContext)
                    val load = repository.loadVerifiedActiveCommitment()
                    if (load is CommitmentLoadResult.Valid) {
                        scheduler.scheduleNextMidnightReset(
                            trustedNowEpochMs = outcome.trustedNowEpochMs,
                            commitmentTimezoneId = load.commitment.timezoneId
                        )
                    }
                }
                CommitmentStatus.EXPIRED, null -> {
                    ForegroundMonitorService.stop(appContext)
                    scheduler.cancelMidnightReset()
                    if (outcome.commitmentStatus == CommitmentStatus.EXPIRED) {
                        scheduler.cancelPeriodicReconciliation()
                    }
                }
                else -> Unit
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
