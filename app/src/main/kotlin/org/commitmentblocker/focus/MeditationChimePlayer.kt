package org.commitmentblocker.focus

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure Kotlin procedural meditation singing-bowl bell (zero audio asset bloat).
 * Runs on an independent process-level scope so FocusTimerService.stopSelf() never
 * cuts off the bell mid-ring, and uses USAGE_ALARM so it remains audible past DND.
 */
object MeditationChimePlayer {
    private const val SAMPLE_RATE = 24_000
    private const val DURATION_SECONDS = 2.0
    private val detachedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun playGentleBellDetached(context: Context) {
        val appCtx = context.applicationContext
        detachedScope.launch {
            playGentleBell(appCtx)
        }
    }

    suspend fun playGentleBell(context: Context) = withContext(Dispatchers.IO) {
        triggerSoftWaveHaptic(context)
        try {
            val totalSamples = (SAMPLE_RATE * DURATION_SECONDS).toInt()
            val pcm = ShortArray(totalSamples)
            val f1 = 432.0
            val f2 = 864.0
            val f3 = 1296.0

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / SAMPLE_RATE.toDouble()
                val attack = (t / 0.025).coerceAtMost(1.0)
                val decay1 = exp(-2.2 * t)
                val decay2 = exp(-3.8 * t)
                val decay3 = exp(-5.5 * t)
                val wave = 0.62 * sin(2.0 * PI * f1 * t) * decay1 +
                    0.26 * sin(2.0 * PI * f2 * t) * decay2 +
                    0.12 * sin(2.0 * PI * f3 * t) * decay3
                pcm[i] = (wave * attack * 0.48 * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()

            try {
                if (track.state != AudioTrack.STATE_INITIALIZED) return@withContext
                track.write(pcm, 0, pcm.size)
                track.play()
                kotlinx.coroutines.delay((DURATION_SECONDS * 1000).toLong() + 80L)
            } finally {
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                }
                runCatching { track.release() }
            }
        } catch (_: Exception) {
        }
    }

    private fun triggerSoftWaveHaptic(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 140L, 120L, 200L), -1))
        } catch (_: Exception) {
        }
    }
}
