package org.commitmentblocker.focus

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdGlassBackdrop
import org.commitmentblocker.ui.theme.CommitmentBlockerTheme
import org.commitmentblocker.ui.theme.NerdPalette

/**
 * Shared Alarm-stream audio & rhythmic vibration engine for Timetable Alarms.
 * Loops the system default alarm ringtone on [AudioAttributes.USAGE_ALARM] with a gentle
 * 5-second fade-in and a 60-second safety auto-stop so it never rings endlessly.
 */
object TimetableAlarmRinger {

    private const val FADE_IN_MS = 5_000L
    private const val FADE_STEPS = 25
    private const val AUTO_STOP_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()

    private var mediaPlayer: MediaPlayer? = null
    private var activeVibrator: Vibrator? = null
    private var fadeJob: Job? = null
    private var autoStopJob: Job? = null

    fun start(context: Context) {
        val appCtx = context.applicationContext
        stop()

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (uri != null) {
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(appCtx, uri)
                    isLooping = true
                    setVolume(0.15f, 0.15f)
                    prepare()
                    start()
                }
                synchronized(lock) { mediaPlayer = player }
                fadeJob = scope.launch {
                    val stepDelay = FADE_IN_MS / FADE_STEPS
                    for (i in 1..FADE_STEPS) {
                        delay(stepDelay)
                        val vol = (0.15f + 0.85f * (i.toFloat() / FADE_STEPS.toFloat())).coerceIn(0.15f, 1f)
                        synchronized(lock) {
                            runCatching { mediaPlayer?.setVolume(vol, vol) }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                val effect = VibrationEffect.createWaveform(longArrayOf(0L, 450L, 550L), 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val vibAttrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build()
                    vibrator.vibrate(effect, vibAttrs)
                } else {
                    @Suppress("DEPRECATION")
                    val audioAttrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(effect, audioAttrs)
                }
                synchronized(lock) { activeVibrator = vibrator }
            }
        } catch (_: Exception) {
        }

        autoStopJob = scope.launch {
            delay(AUTO_STOP_MS)
            stop()
        }
    }

    fun stop() {
        fadeJob?.cancel()
        fadeJob = null
        autoStopJob?.cancel()
        autoStopJob = null
        synchronized(lock) {
            mediaPlayer?.let { p ->
                runCatching { if (p.isPlaying) p.stop() }
                runCatching { p.release() }
            }
            mediaPlayer = null
            activeVibrator?.let { v ->
                runCatching { v.cancel() }
            }
            activeVibrator = null
        }
    }
}

/**
 * Full-screen Liquid Glass Timetable Alarm screen that wakes the lock screen, rings on the
 * Alarm audio stream, and offers one-tap Dismiss or 10-minute Snooze.
 */
class TimetableAlarmActivity : ComponentActivity() {

    private var entryIdState by mutableLongStateOf(0L)
    private var titleState by mutableStateOf("Upcoming Class")
    private var locationState by mutableStateOf("")
    private var startTimeState by mutableStateOf("08:00")
    private var timeRangeState by mutableStateOf("")
    private var leadMinutesState by mutableIntStateOf(60)
    private var isSnoozedState by mutableStateOf(false)
    private var notifIdState by mutableIntStateOf(0)
    private var endEpochMsState by mutableLongStateOf(0L)
    private var endTimeLabelState by mutableStateOf("")
    private var isDndAlreadyOnState by mutableStateOf(false)

    private fun readExtras(src: Intent?) {
        entryIdState = src?.getLongExtra(EXTRA_ENTRY_ID, 0L) ?: 0L
        titleState = src?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Upcoming Class" }
        locationState = src?.getStringExtra(EXTRA_LOCATION).orEmpty()
        startTimeState = src?.getStringExtra(EXTRA_START_TIME).orEmpty().ifBlank { "08:00" }
        timeRangeState = src?.getStringExtra(EXTRA_TIME_RANGE).orEmpty()
        leadMinutesState = src?.getIntExtra(EXTRA_LEAD_MINUTES, 60) ?: 60
        isSnoozedState = src?.getBooleanExtra(EXTRA_IS_SNOOZED, false) ?: false
        notifIdState = src?.getIntExtra(EXTRA_NOTIFICATION_ID, 0) ?: 0
        endEpochMsState = src?.getLongExtra(EXTRA_END_EPOCH_MS, 0L) ?: 0L
        endTimeLabelState = src?.getStringExtra(EXTRA_END_TIME).orEmpty()
        isDndAlreadyOnState = DndController(applicationContext).isSystemDndActive()
    }

    private fun silenceForClassAndDismiss() {
        TimetableAlarmRinger.stop()
        cancelAlarmNotification()
        val dnd = DndController(applicationContext)
        if (!dnd.hasDndPermission()) {
            runCatching { startActivity(dnd.createDndSettingsIntent()) }
            finish()
            return
        }
        val targetEnd = endEpochMsState.takeIf { it > System.currentTimeMillis() }
            ?: (System.currentTimeMillis() + 90 * 60_000L)
        if (dnd.enableClassDndUntil(targetEnd)) {
            TimetableAlarmScheduler.scheduleClassDndRestore(applicationContext, targetEnd)
        }
        finish()
    }

    private fun cancelAlarmNotification() {
        if (notifIdState != 0) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(notifIdState)
            }
        }
    }

    private fun dismissAlarm() {
        TimetableAlarmRinger.stop()
        cancelAlarmNotification()
        finish()
    }

    private fun snoozeAlarm() {
        TimetableAlarmRinger.stop()
        cancelAlarmNotification()
        TimetableAlarmScheduler.scheduleSnoozeAlarm(
            context = applicationContext,
            entryId = entryIdState,
            title = titleState,
            location = locationState,
            startTime = startTimeState,
            timeRange = timeRangeState,
            endTime = endTimeLabelState,
            endEpochMs = endEpochMsState,
            leadMinutes = leadMinutesState
        )
        finish()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            TimetableAlarmRinger.stop()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
        TimetableAlarmRinger.start(applicationContext)
    }

    override fun onDestroy() {
        TimetableAlarmRinger.stop()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        readExtras(intent)
        TimetableAlarmRinger.start(applicationContext)

        setContent {
            BackHandler { dismissAlarm() }

            val accentColor = if (isSnoozedState || leadMinutesState <= 30) AMBER_ACCENT else NerdPalette.LimeAccent
            val eyebrow = when {
                isSnoozedState -> "SNOOZED CLASS"
                leadMinutesState >= 60 -> "UPCOMING CLASS · IN 1H"
                else -> "UPCOMING CLASS · IN ${leadMinutesState}M"
            }
            val metaLine = buildString {
                if (locationState.isNotBlank()) {
                    append(locationState)
                    if (timeRangeState.isNotBlank()) append(" · ")
                }
                if (timeRangeState.isNotBlank()) append(timeRangeState)
            }

            val infiniteTransition = rememberInfiniteTransition(label = "alarmBreath")
            val breathAlpha by infiniteTransition.animateFloat(
                initialValue = 0.08f,
                targetValue = 0.22f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1_800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alarmAuraAlpha"
            )

            CommitmentBlockerTheme {
                NerdGlassBackdrop {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = breathAlpha),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = size.minDimension * 0.72f
                                ),
                                radius = size.minDimension * 0.72f,
                                center = center
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 28.dp,
                                tintColor = NerdPalette.IndigoGlassTint,
                                tintStrength = 0.45f
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(accentColor.copy(alpha = 0.14f))
                                            .border(0.75.dp, accentColor.copy(alpha = 0.35f), CircleShape)
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = eyebrow,
                                            color = accentColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 1.1.sp
                                        )
                                    }

                                    Spacer(Modifier.height(18.dp))

                                    DotMatrixText(
                                        text = startTimeState,
                                        dotSize = 6.dp,
                                        dotGap = 3.dp,
                                        charGap = 8.dp
                                    )

                                    Spacer(Modifier.height(16.dp))

                                    Text(
                                        text = titleState,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = NerdPalette.TextPrimary,
                                        textAlign = TextAlign.Center
                                    )

                                    if (metaLine.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = metaLine,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = NerdPalette.TextSecondary,
                                            textAlign = TextAlign.Center
                                        )
                                    }

                                    Spacer(Modifier.height(26.dp))

                                    val showSilencePrimary = (leadMinutesState <= 30 || isSnoozedState) && !isDndAlreadyOnState
                                    if (showSilencePrimary) {
                                        val silenceLabel = if (endTimeLabelState.isNotBlank()) {
                                            "Silence until $endTimeLabelState"
                                        } else {
                                            "Silence for class"
                                        }
                                        GlassPillButton(
                                            text = silenceLabel,
                                            accent = true,
                                            onClick = { silenceForClassAndDismiss() },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            GlassOutlinedPillButton(
                                                text = "Dismiss",
                                                onClick = { dismissAlarm() },
                                                modifier = Modifier.weight(1f)
                                            )
                                            GlassOutlinedPillButton(
                                                text = "Snooze 10m",
                                                onClick = { snoozeAlarm() },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    } else {
                                        GlassPillButton(
                                            text = "Dismiss",
                                            accent = true,
                                            onClick = { dismissAlarm() },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        GlassOutlinedPillButton(
                                            text = "Snooze 10m",
                                            onClick = { snoozeAlarm() },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_ENTRY_ID = "extra_entry_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_LOCATION = "extra_location"
        const val EXTRA_START_TIME = "extra_start_time"
        const val EXTRA_TIME_RANGE = "extra_time_range"
        const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
        const val EXTRA_IS_SNOOZED = "extra_is_snoozed"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_END_EPOCH_MS = "extra_end_epoch_ms"
        const val EXTRA_END_TIME = "extra_end_time"

        private val AMBER_ACCENT = Color(0xFFF59E0B)

        fun buildIntent(
            context: Context,
            entryId: Long,
            title: String,
            location: String,
            startTime: String,
            timeRange: String,
            endTime: String,
            endEpochMs: Long,
            leadMinutes: Int,
            isSnoozed: Boolean,
            notificationId: Int
        ): Intent = Intent(context, TimetableAlarmActivity::class.java).apply {
            putExtra(EXTRA_ENTRY_ID, entryId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_LOCATION, location)
            putExtra(EXTRA_START_TIME, startTime)
            putExtra(EXTRA_TIME_RANGE, timeRange)
            putExtra(EXTRA_END_TIME, endTime)
            putExtra(EXTRA_END_EPOCH_MS, endEpochMs)
            putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
            putExtra(EXTRA_IS_SNOOZED, isSnoozed)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
    }
}
