package org.commitmentblocker.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.commitmentblocker.MainActivity
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.BackupDataChangeTracker
import org.commitmentblocker.security.BackupPassphraseVault
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules instant, change-driven encrypted backups to the user's linked Drive file
 * (Google Drive, OneDrive, Nextcloud, Samsung, etc.) via Android WorkManager.
 *
 * Uses a short debounce window so rapid edits coalesce into a single upload, and
 * requires [NetworkType.CONNECTED] so offline edits automatically back up the moment
 * connectivity returns.
 */
object DriveAutoSyncScheduler {
    internal const val LEGACY_PERIODIC_WORK_NAME = "nerd_drive_auto_sync"
    internal const val INSTANT_WORK_NAME = "nerd_instant_drive_backup"
    const val DEBOUNCE_SECONDS = 8L
    private const val CHANNEL_ID = "nerd_drive_sync"
    private const val NOTIFICATION_ID = 4202

    fun scheduleInstantBackup(context: Context, immediate: Boolean = false) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val builder = OneTimeWorkRequestBuilder<DriveAutoSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
        if (!immediate) {
            builder.setInitialDelay(DEBOUNCE_SECONDS, TimeUnit.SECONDS)
        }
        workManager.enqueueUniqueWork(
            INSTANT_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            builder.build()
        )
    }

    fun cancelLegacyPeriodicWork(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
    }

    fun cancel(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(INSTANT_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
    }

    fun postSyncAttentionNotification(
        context: Context,
        providerName: String,
        errorDetail: String = ""
    ) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Drive Backup",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Alerts when automatic encrypted Drive backup needs attention."
            }
            manager.createNotificationChannel(channel)

            val safeProvider = providerName.ifBlank { "Drive" }
            val title = "$safeProvider backup needs attention"
            val body = errorDetail.ifBlank { "Open System to reconnect your Drive." }

            val openIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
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

/**
 * Watches all backed-up Room tables via [BackupDataChangeTracker] and triggers
 * a debounced automatic Drive backup whenever data changes (zero polling).
 */
@Singleton
class DriveAutoBackupObserver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val changeTracker: BackupDataChangeTracker,
    private val preferences: AppPreferencesDataStore,
    private val backupManager: EncryptedBackupManager
) {
    private val started = AtomicBoolean(false)

    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return
        DriveAutoSyncScheduler.cancelLegacyPeriodicWork(context)

        changeTracker.observeTables(BACKUP_TABLES) { _ ->
            if (backupManager.isRestoring) return@observeTables
            scope.launch {
                val enabled = preferences.isAutoBackupEnabledNow()
                val uri = preferences.getCloudSyncUriNow()
                val hasPassphrase = preferences.getAutoSyncPassphraseBlobNow().isNotBlank()
                if (enabled && uri.isNotBlank() && hasPassphrase) {
                    preferences.setCloudSyncPending(true)
                    DriveAutoSyncScheduler.scheduleInstantBackup(context, immediate = false)
                }
            }
        }
    }

    companion object {
        val BACKUP_TABLES: Array<String> = arrayOf(
            "expenses",
            "expense_budgets",
            "income_entries",
            "recurring_expenses",
            "loans",
            "todo_tasks",
            "focus_sessions",
            "daily_habits",
            "habit_logs",
            "timetable_entries"
        )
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
        if (!preferences.isAutoBackupEnabledNow()) {
            preferences.setCloudSyncPending(false)
            return Result.success()
        }

        val uriStr = preferences.getCloudSyncUriNow()
        if (uriStr.isBlank()) {
            preferences.setCloudSyncPending(false)
            return Result.success()
        }
        val uri = Uri.parse(uriStr)

        val encryptedBlob = preferences.getAutoSyncPassphraseBlobNow()
        val passphrase = passphraseVault.decrypt(encryptedBlob)
        if (passphrase.isNullOrBlank()) {
            val provider = preferences.getCloudSyncProviderNameNow().ifBlank { "Drive" }
            val msg = "Turn Auto-backup off and on to set your passphrase again."
            preferences.recordCloudSyncError(msg)
            DriveAutoSyncScheduler.postSyncAttentionNotification(
                context = appContext,
                providerName = provider,
                errorDetail = msg
            )
            return Result.failure()
        }

        val hasWritePermission = appContext.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == uri && perm.isWritePermission
        }
        val targetInfo = backupManager.resolveDriveTarget(uri)
        if (!hasWritePermission) {
            val msg = "Tap Change Drive to reconnect ${targetInfo.providerName}."
            preferences.recordCloudSyncError(msg)
            DriveAutoSyncScheduler.postSyncAttentionNotification(
                context = appContext,
                providerName = targetInfo.providerName,
                errorDetail = msg
            )
            return Result.failure()
        }

        val lastHash = preferences.getLastSyncedPayloadHashNow()
        val res = backupManager.exportEncryptedBackupToUri(
            uri = uri,
            passphrase = passphrase,
            skipIfUnchangedHash = lastHash.ifBlank { null }
        )
        return if (res.succeeded) {
            if (res.skippedUnchanged) {
                preferences.setCloudSyncPending(false)
            } else {
                preferences.recordCloudSyncSuccess(
                    providerName = res.providerName.ifBlank { targetInfo.providerName },
                    fileName = res.fileName.ifBlank { targetInfo.fileName },
                    payloadHash = res.payloadHash
                )
            }
            Result.success()
        } else {
            preferences.recordCloudSyncError(res.message)
            if (runAttemptCount >= 3) {
                DriveAutoSyncScheduler.postSyncAttentionNotification(
                    context = appContext,
                    providerName = res.providerName.ifBlank { targetInfo.providerName },
                    errorDetail = res.message
                )
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }
}
