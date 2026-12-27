package org.commitmentblocker.enforcement

import android.app.KeyguardManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.telecom.TelecomManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.commitmentblocker.commitment.BedtimeConfig
import org.commitmentblocker.commitment.BedtimeDecision
import org.commitmentblocker.commitment.BedtimeLockPolicy
import org.commitmentblocker.commitment.BedtimeStatus
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.CommitmentLoadResult
import org.commitmentblocker.persistence.CommitmentRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bedtime Lock: during the commitment's bedtime window, every time the phone wakes up (power button,
 * notification, boot + unlock) the screen is turned straight off again with
 * [DevicePolicyManager.lockNow]. Android gives normal apps no way to power the phone off or on, so this
 * is the strongest thing we can do without root, and the phone's own scheduled power on/off still works
 * alongside it.
 *
 * It is cheap to call on every wake / window event: the commitment and window are cached for
 * [CACHE_TTL_MS], and "trusted now" is derived from the monotonic clock rather than the wall clock, so
 * moving the system clock does not end the window early.
 *
 * Calls, ringtones and alarm / dialer apps are never locked over (see [BedtimeLockPolicy]).
 */
@Singleton
class BedtimeLockController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: CommitmentRepository,
    private val preferences: AppPreferencesDataStore,
    private val coordinator: EnforcementCoordinator
) {

    private class Cached(
        val commitmentId: String,
        val timezoneId: String,
        val expiresAtEpochMs: Long,
        val config: BedtimeConfig?,
        /** trustedNow - elapsedRealtime at load time; adding the current elapsedRealtime yields trusted now. */
        val trustedOffsetMs: Long,
        val loadedAtElapsedMs: Long
    ) {
        fun trustedNow(elapsedNow: Long): Long = trustedOffsetMs + elapsedNow
    }

    private val lockMutex = Mutex()

    @Volatile
    private var cached: Cached? = null

    @Volatile
    private var lastLockElapsedMs: Long = Long.MIN_VALUE

    @Volatile
    private var exemptCache: Pair<Long, Set<String>>? = null

    private val dpm: DevicePolicyManager
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    /** Forget cached commitment data (call after a commitment is activated or expires). */
    fun invalidateCache() {
        cached = null
    }

    /**
     * True only if Nerd can actually lock the screen: an active admin that has been granted the force-lock
     * policy (an admin enabled before the policy was declared is active but cannot lock). A Device Owner
     * can always lock.
     */
    fun isAdminActive(): Boolean =
        try {
            val admin = CommitmentDeviceAdminReceiver.componentName(context)
            dpm.isDeviceOwnerApp(context.packageName) ||
                (dpm.isAdminActive(admin) && dpm.hasGrantedPolicy(admin, DeviceAdminInfo.USES_POLICY_FORCE_LOCK))
        } catch (_: Exception) {
            false
        }

    private fun isSecureKeyguardShowing(): Boolean =
        try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.isKeyguardLocked && km.isDeviceSecure
        } catch (_: Exception) {
            false
        }

    /**
     * Locks the screen if we are inside the bedtime window. Returns the decision so callers can log it.
     * [foregroundPackage] is whatever app is currently on screen, used to avoid locking over alarms/calls.
     */
    suspend fun enforceIfNeeded(foregroundPackage: String?): BedtimeDecision = lockMutex.withLock {
        val elapsedNow = SystemClock.elapsedRealtime()
        val snapshot = loadCached(elapsedNow) ?: return@withLock BedtimeDecision.NO_BEDTIME
        val trustedNow = snapshot.trustedNow(elapsedNow)
        if (trustedNow >= snapshot.expiresAtEpochMs) {
            cached = null
            return@withLock BedtimeDecision.NO_BEDTIME
        }

        val lastLock = lastLockElapsedMs
        val decision = BedtimeLockPolicy.decide(
            config = snapshot.config,
            trustedNowEpochMs = trustedNow,
            timezoneId = snapshot.timezoneId,
            adminActive = isAdminActive(),
            callOrRingtoneActive = isCallOrRingtoneActive(),
            secureKeyguardShowing = isSecureKeyguardShowing(),
            foregroundPackage = foregroundPackage,
            exemptPackages = exemptPackages(elapsedNow),
            msSinceLastLock = if (lastLock == Long.MIN_VALUE) Long.MAX_VALUE else elapsedNow - lastLock
        )
        if (decision == BedtimeDecision.LOCK) {
            try {
                dpm.lockNow()
                lastLockElapsedMs = elapsedNow
            } catch (e: SecurityException) {
                // force-lock policy missing (admin enabled before the policy was declared): needs re-enabling.
                Log.w(TAG, "lockNow refused: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "lockNow failed", e)
            }
        }
        decision
    }

    /** Current bedtime state for the UI, or null when the active commitment has no bedtime. */
    suspend fun currentStatus(): BedtimeStatus? {
        val elapsedNow = SystemClock.elapsedRealtime()
        val snapshot = loadCached(elapsedNow, forceRefresh = true) ?: return null
        val config = snapshot.config ?: return null
        return BedtimeLockPolicy.status(config, snapshot.trustedNow(elapsedNow), snapshot.timezoneId, isAdminActive())
    }

    private suspend fun loadCached(elapsedNow: Long, forceRefresh: Boolean = false): Cached? {
        val existing = cached
        if (!forceRefresh && existing != null && elapsedNow - existing.loadedAtElapsedMs in 0 until CACHE_TTL_MS) {
            return existing
        }
        return try {
            val load = repository.loadVerifiedActiveCommitment()
            if (load is CommitmentLoadResult.None) {
                cached = null
                return null
            }
            if (load !is CommitmentLoadResult.Valid) {
                // Fail closed on storage corruption: retain any previously verified bedtime window
                // instead of silently unlocking Bedtime Lock.
                return existing
            }
            val commitment = load.commitment
            // Capture fresh monotonic elapsed time INSIDE evaluateTrustedClock's mutex so out-of-order
            // timestamps never trigger false reboot detection.
            val (trustedNow, _) = coordinator.evaluateTrustedClock()
            val freshElapsed = SystemClock.elapsedRealtime()
            val fresh = Cached(
                commitmentId = commitment.id,
                timezoneId = commitment.timezoneId,
                expiresAtEpochMs = commitment.expiresAtEpochMs,
                config = preferences.getBedtimeConfig(commitment.id),
                trustedOffsetMs = trustedNow - freshElapsed,
                loadedAtElapsedMs = freshElapsed
            )
            cached = fresh
            fresh
        } catch (e: Exception) {
            Log.w(TAG, "Could not refresh bedtime state", e)
            existing
        }
    }

    private fun isCallOrRingtoneActive(): Boolean =
        try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audio.mode != AudioManager.MODE_NORMAL) return true
            // Alarm apps play on USAGE_ALARM while keeping AudioManager.MODE_NORMAL.
            audio.activePlaybackConfigurations.any { cfg ->
                val usage = cfg.audioAttributes.usage
                usage == AudioAttributes.USAGE_ALARM ||
                    usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE ||
                    usage == AudioAttributes.USAGE_VOICE_COMMUNICATION
            }
        } catch (_: Exception) {
            false
        }

    private fun exemptPackages(elapsedNow: Long): Set<String> {
        val existing = exemptCache
        if (existing != null && elapsedNow - existing.first in 0 until EXEMPT_CACHE_TTL_MS) return existing.second
        val result = HashSet(BedtimeLockPolicy.ALWAYS_EXEMPT_PACKAGES)
        try {
            context.getSystemService(Context.TELECOM_SERVICE).let { it as? TelecomManager }
                ?.defaultDialerPackage?.let { result.add(it) }
        } catch (_: Exception) {
        }
        try {
            context.packageManager.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)
                .forEach { info ->
                    // System clock apps only: any user-installed app can declare this intent filter.
                    val app = info.activityInfo?.applicationInfo
                    val isSystem = app != null &&
                        (app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                    if (isSystem) info.activityInfo?.packageName?.let { result.add(it) }
                }
        } catch (_: Exception) {
        }
        exemptCache = elapsedNow to result
        return result
    }

    private companion object {
        const val TAG = "BedtimeLock"
        const val CACHE_TTL_MS = 30_000L
        const val EXEMPT_CACHE_TTL_MS = 10 * 60_000L
    }
}

/** Releases the Device Admin (and with it the uninstall lock) once a commitment has legitimately ended. */
object DeviceAdminGate {
    /** No-op for a Device Owner (those are released by ADB / factory reset, never by the app). */
    fun releaseIfStandardAdmin(context: Context) {
        try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (dpm.isDeviceOwnerApp(context.packageName)) return
            val admin = CommitmentDeviceAdminReceiver.componentName(context)
            if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        } catch (e: Exception) {
            Log.w("DeviceAdminGate", "Could not release device admin", e)
        }
    }
}
