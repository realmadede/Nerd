package org.commitmentblocker.usage

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import org.commitmentblocker.enforcement.BedtimeLockController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground monitoring service active during an ACTIVE commitment.
 *
 * Reconciles foreground usage frequently (every 5 seconds while screen is interactive)
 * and responds to screen-on/screen-off broadcasts to minimize overshoot before
 * DevicePolicyManager suspends an application.
 */
@AndroidEntryPoint
class ForegroundMonitorService : Service() {

    @Inject
    lateinit var usageStatsTracker: UsageStatsTracker

    @Inject
    lateinit var bedtimeLockController: BedtimeLockController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    @Volatile
    private var screenInteractive: Boolean = true

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    serviceScope.launch { usageStatsTracker.reconcileUsageAndEnforce() }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    restartMonitorLoop()
                    serviceScope.launch {
                        usageStatsTracker.reconcileUsageAndEnforce()
                        // Short grace so an alarm / incoming-call screen can claim the foreground first.
                        delay(BEDTIME_WAKE_GRACE_MS)
                        enforceBedtime()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    screenInteractive = true
                    restartMonitorLoop()
                    serviceScope.launch {
                        usageStatsTracker.reconcileUsageAndEnforce()
                        enforceBedtime()
                    }
                }
            }
        }
    }

    private val packageInstallReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_PACKAGE_ADDED ||
                intent?.action == Intent.ACTION_PACKAGE_REPLACED
            ) {
                serviceScope.launch { usageStatsTracker.reconcileUsageAndEnforce() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        screenInteractive = try {
            (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
        } catch (_: Exception) {
            true
        }
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageInstallReceiver, pkgFilter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (monitorJob?.isActive != true) {
            restartMonitorLoop()
        }
        return START_STICKY
    }

    private fun restartMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                try {
                    val outcome = usageStatsTracker.reconcileUsageAndEnforce()
                    if (outcome.expiredNow || outcome.commitmentStatus == null) {
                        bedtimeLockController.invalidateCache()
                        stopSelf()
                        return@launch
                    }
                    if (screenInteractive) enforceBedtime()
                } catch (_: Exception) {
                    // Never crash the monitoring loop; WorkManager will also reconcile.
                }
                val pollDelayMs = if (screenInteractive) ACTIVE_POLL_INTERVAL_MS else IDLE_POLL_INTERVAL_MS
                delay(pollDelayMs)
            }
        }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(packageInstallReceiver)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun enforceBedtime() {
        try {
            bedtimeLockController.enforceIfNeeded(CommitmentAccessibilityService.currentForegroundPackage)
        } catch (_: Exception) {
            // Bedtime must never take the monitor down.
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Commitment Protection Active",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Monitors active usage to enforce your daily application commitments."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nerd Shield Active")
            .setContentText("Enforcing your daily app limits")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    companion object {
        private const val CHANNEL_ID = "commitment_enforcement_monitor"
        private const val NOTIFICATION_ID = 4101
        private const val ACTIVE_POLL_INTERVAL_MS = 5_000L
        private const val IDLE_POLL_INTERVAL_MS = 30_000L
        private const val BEDTIME_WAKE_GRACE_MS = 1_200L

        fun start(context: Context) {
            val intent = Intent(context, ForegroundMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForegroundMonitorService::class.java))
        }
    }
}
