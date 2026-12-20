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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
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
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    screenInteractive = true
                    serviceScope.launch { usageStatsTracker.reconcileUsageAndEnforce() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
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
            monitorJob = serviceScope.launch {
                while (isActive) {
                    try {
                        usageStatsTracker.reconcileUsageAndEnforce()
                    } catch (_: Exception) {
                        // Never crash the monitoring loop; WorkManager will also reconcile.
                    }
                    val pollDelayMs = if (screenInteractive) ACTIVE_POLL_INTERVAL_MS else IDLE_POLL_INTERVAL_MS
                    delay(pollDelayMs)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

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
            .setContentTitle("Commitment Blocker Active")
            .setContentText("Enforcing your immutable daily application limits.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    companion object {
        private const val CHANNEL_ID = "commitment_enforcement_monitor"
        private const val NOTIFICATION_ID = 4101
        private const val ACTIVE_POLL_INTERVAL_MS = 5_000L
        private const val IDLE_POLL_INTERVAL_MS = 30_000L

        fun start(context: Context) {
            val intent = Intent(context, ForegroundMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForegroundMonitorService::class.java))
        }
    }
}
