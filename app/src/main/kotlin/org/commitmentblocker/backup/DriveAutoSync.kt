package org.commitmentblocker.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.commitmentblocker.MainActivity
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.security.BackupPassphraseVault
import java.util.concurrent.TimeUnit

enum class AutoSyncInterval(
    val key: String,
    val shortLabel: String,
    val description: String,
    val intervalHours: Long
) {
    OFF("off", "Off", "Off", 0L),
    DAILY("24h", "24h", "Every 24 hours", 24L),
    WEEKLY("7d", "7d", "Every 7 days", 24L * 7L),
    MONTHLY("30d", "30d", "Every 30 days", 24L * 30L);

    companion object {
        fun fromKey(key: String?): AutoSyncInterval =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: OFF
    }
}

object DriveAutoSyncScheduler {
    private const val WORK_NAME = "nerd_drive_auto_sync"
    private const val CHANNEL_ID = "nerd_drive_sync"
    private const val NOTIFICATION_ID = 4201

    fun schedule(context: Context, interval: AutoSyncInterval) {
        val workManager = WorkManager.getInstance(context)
        if (interval == AutoSyncInterval.OFF || interval.intervalHours <= 0L) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<DriveAutoSyncWorker>(
            interval.intervalHours,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun ensureScheduledIfEnabled(context: Context, interval: AutoSyncInterval) {
        val workManager = WorkManager.getInstance(context)
        if (interval == AutoSyncInterval.OFF || interval.intervalHours <= 0L) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<DriveAutoSyncWorker>(
            interval.intervalHours,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    fun postSyncNotification(
        context: Context,
        succeeded: Boolean,
        providerName: String,
        fileName: String,
        errorDetail: String = ""
    ) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Drive Backup Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Brief status updates when Nerd auto-syncs your encrypted backup to Drive."
            }
            manager.createNotificationChannel(channel)

            val safeProvider = providerName.ifBlank { "Drive" }
            val title = if (succeeded) {
                "Synced to $safeProvider"
            } else {
                "$safeProvider auto-sync needs attention"
            }
            val body = if (succeeded) {
                "Encrypted backup ($fileName) is up to date."
            } else {
                errorDetail.ifBlank { "Open System → Encrypted backup to re-link your Drive." }
            }

            val openIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(
                    if (succeeded) android.R.drawable.stat_sys_upload_done
                    else android.R.drawable.stat_notify_error
                )
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
        }
    }
}

@HiltWorker
class DriveAutoSyncWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val backupManager: EncryptedBackupManager,
    private val preferences: AppPreferencesDataStore,
    private val passphraseVault: BackupPassphraseVault
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val interval = AutoSyncInterval.fromKey(preferences.getAutoSyncIntervalKeyNow())
        if (interval == AutoSyncInterval.OFF) return Result.success()

        val uriStr = preferences.getCloudSyncUriNow()
        if (uriStr.isBlank()) return Result.success()
        val uri = Uri.parse(uriStr)

        val encryptedBlob = preferences.getAutoSyncPassphraseBlobNow()
        val passphrase = passphraseVault.decrypt(encryptedBlob)
        if (passphrase.isNullOrBlank()) {
            val provider = preferences.getCloudSyncProviderNameNow().ifBlank { "Drive" }
            val msg = "Passphrase unavailable — re-enable Auto-sync in System"
            preferences.recordCloudSyncError(msg)
            DriveAutoSyncScheduler.postSyncNotification(
                context = appContext,
                succeeded = false,
                providerName = provider,
                fileName = "",
                errorDetail = msg
            )
            return Result.failure()
        }

        val hasWritePermission = appContext.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == uri && perm.isWritePermission
        }
        val targetInfo = backupManager.resolveDriveTarget(uri)
        if (!hasWritePermission) {
            val msg = "Drive access expired — tap Change Drive to re-link ${targetInfo.providerName}"
            preferences.recordCloudSyncError(msg)
            DriveAutoSyncScheduler.postSyncNotification(
                context = appContext,
                succeeded = false,
                providerName = targetInfo.providerName,
                fileName = targetInfo.fileName,
                errorDetail = msg
            )
            return Result.failure()
        }

        val res = backupManager.exportEncryptedBackupToUri(uri, passphrase)
        return if (res.succeeded) {
            preferences.recordCloudSyncSuccess(
                providerName = res.providerName.ifBlank { targetInfo.providerName },
                fileName = res.fileName.ifBlank { targetInfo.fileName }
            )
            DriveAutoSyncScheduler.postSyncNotification(
                context = appContext,
                succeeded = true,
                providerName = res.providerName.ifBlank { targetInfo.providerName },
                fileName = res.fileName.ifBlank { targetInfo.fileName }
            )
            Result.success()
        } else {
            preferences.recordCloudSyncError(res.message)
            Result.retry()
        }
    }
}
