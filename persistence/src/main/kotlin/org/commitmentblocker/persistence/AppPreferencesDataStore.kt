package org.commitmentblocker.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import org.commitmentblocker.commitment.BedtimeConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "commitment_blocker_prefs"
)

/**
 * Local-only DataStore for user profile (name only, zero accounts), UI preferences,
 * default currency (TZS), and secondary fail-closed recovery markers.
 */
@Singleton
class AppPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dataStore = context.appPreferencesDataStore

    val userDisplayName: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_USER_DISPLAY_NAME] ?: ""
    }

    val onboardingCompleted: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_COMPLETED] ?: false
    }

    val defaultCurrencyCode: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_DEFAULT_CURRENCY] ?: DEFAULT_CURRENCY_TZS
    }

    val grayscaleDuringFocus: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_GRAYSCALE_DURING_FOCUS] ?: false
    }

    val focusSuspendTrackedApps: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_FOCUS_SUSPEND_APPS] ?: true
    }

    val mindfulFrictionEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_MINDFUL_FRICTION] ?: false
    }

    val suppressBlockedNotifications: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_SUPPRESS_BLOCKED_NOTIFICATIONS] ?: true
    }

    val biometricLockEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_BIOMETRIC_LOCK] ?: false
    }

    val breathArrivalEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_BREATH_ARRIVAL_ENABLED] ?: false
    }

    val starPromptState: Flow<Pair<Boolean, Long>> = dataStore.data.map { prefs ->
        val starred = prefs[KEY_STAR_PROMPT_STARRED] ?: false
        val dismissedAt = prefs[KEY_STAR_PROMPT_DISMISSED_AT_MS] ?: 0L
        starred to dismissedAt
    }

    val cloudSyncUri: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CLOUD_SYNC_URI] ?: ""
    }

    val cloudSyncProviderName: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CLOUD_SYNC_PROVIDER_NAME] ?: ""
    }

    val cloudSyncFileName: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CLOUD_SYNC_FILE_NAME] ?: ""
    }

    val lastCloudSyncEpochMs: Flow<Long> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_CLOUD_SYNC_EPOCH_MS] ?: 0L
    }

    val lastCloudSyncError: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_CLOUD_SYNC_ERROR] ?: ""
    }

    val autoBackupEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_AUTO_BACKUP_ENABLED] ?: isLegacyIntervalEnabled(prefs[KEY_AUTO_SYNC_INTERVAL])
    }

    val cloudSyncPending: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_CLOUD_SYNC_PENDING] ?: false
    }

    val hasAutoSyncPassphrase: Flow<Boolean> = dataStore.data.map { prefs ->
        !prefs[KEY_AUTO_SYNC_PASSPHRASE_BLOB].isNullOrBlank()
    }

    val lastProtectedPackages: Flow<Set<String>> = dataStore.data.map { prefs ->
        prefs[KEY_FAIL_CLOSED_PACKAGES] ?: emptySet()
    }

    val hadActiveCommitmentMarker: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_COMMITMENT_MARKER] ?: false
    }

    val lastUsageQueryEpochMs: Flow<Long> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_USAGE_QUERY_EPOCH_MS] ?: 0L
    }

    suspend fun saveOnboardingProfile(displayName: String) {
        val formatted = formatDisplayName(displayName)
        dataStore.edit { prefs ->
            prefs[KEY_USER_DISPLAY_NAME] = formatted
            prefs[KEY_ONBOARDING_COMPLETED] = true
        }
    }

    suspend fun updateDisplayName(displayName: String) {
        val formatted = formatDisplayName(displayName)
        dataStore.edit { prefs ->
            prefs[KEY_USER_DISPLAY_NAME] = formatted
        }
    }

    suspend fun setDefaultCurrencyCode(code: String) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_CURRENCY] = code
        }
    }

    suspend fun setGrayscaleDuringFocus(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_GRAYSCALE_DURING_FOCUS] = enabled }
    }

    suspend fun setFocusSuspendTrackedApps(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_FOCUS_SUSPEND_APPS] = enabled }
    }

    suspend fun setMindfulFrictionEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_MINDFUL_FRICTION] = enabled }
    }

    suspend fun setSuppressBlockedNotifications(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SUPPRESS_BLOCKED_NOTIFICATIONS] = enabled }
    }

    suspend fun isSuppressBlockedNotificationsNow(): Boolean =
        dataStore.data.first()[KEY_SUPPRESS_BLOCKED_NOTIFICATIONS] ?: true

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setBreathArrivalEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_BREATH_ARRIVAL_ENABLED] = enabled }
    }

    suspend fun saveActiveFocusSnapshot(
        snapshot: ActiveFocusSnapshot,
        preserveDistractions: Boolean = true
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_FOCUS_MODE] = snapshot.mode
            prefs[KEY_ACTIVE_FOCUS_PLANNED_MIN] = snapshot.plannedMinutes
            prefs[KEY_ACTIVE_FOCUS_SHORT_BREAK] = snapshot.shortBreakMinutes
            prefs[KEY_ACTIVE_FOCUS_LONG_BREAK] = snapshot.longBreakMinutes
            prefs[KEY_ACTIVE_FOCUS_TITLE] = snapshot.title
            prefs[KEY_ACTIVE_FOCUS_CATEGORY] = snapshot.category
            prefs[KEY_ACTIVE_FOCUS_TASK_ID] = snapshot.linkedTaskId ?: -1L
            prefs[KEY_ACTIVE_FOCUS_HABIT_ID] = snapshot.linkedHabitId ?: -1L
            prefs[KEY_ACTIVE_FOCUS_STARTED_AT_MS] = snapshot.startedAtEpochMs
            prefs[KEY_ACTIVE_FOCUS_PHASE_END_MS] = snapshot.phaseEndEpochMs
            prefs[KEY_ACTIVE_FOCUS_IS_BREAK] = snapshot.isBreakPhase
            prefs[KEY_ACTIVE_FOCUS_ROUND] = snapshot.pomodoroRound
            prefs[KEY_ACTIVE_FOCUS_IS_PAUSED] = snapshot.isPaused
            prefs[KEY_ACTIVE_FOCUS_PAUSED_REMAINING_SEC] = snapshot.pausedRemainingSeconds
            prefs[KEY_ACTIVE_FOCUS_PAUSED_STARTED_WALL_MS] = snapshot.pausedStartedWallEpochMs
            prefs[KEY_ACTIVE_FOCUS_PAUSED_ACCUM_MS] = snapshot.pausedAccumulatedMs
            prefs[KEY_ACTIVE_FOCUS_GRAYSCALE_APPLIED] = snapshot.grayscaleApplied
            if (!preserveDistractions) {
                prefs[KEY_ACTIVE_FOCUS_DISTRACTIONS] = snapshot.distractionAttempts
            }
            prefs[KEY_ACTIVE_FOCUS_DND_ACTIVE] = snapshot.dndActive
        }
    }

    suspend fun getActiveFocusSnapshotNow(): ActiveFocusSnapshot? {
        val prefs = dataStore.data.first()
        val mode = prefs[KEY_ACTIVE_FOCUS_MODE] ?: return null
        return ActiveFocusSnapshot(
            mode = mode,
            plannedMinutes = prefs[KEY_ACTIVE_FOCUS_PLANNED_MIN] ?: 25,
            shortBreakMinutes = prefs[KEY_ACTIVE_FOCUS_SHORT_BREAK] ?: 5,
            longBreakMinutes = prefs[KEY_ACTIVE_FOCUS_LONG_BREAK] ?: 15,
            title = prefs[KEY_ACTIVE_FOCUS_TITLE] ?: "Deep Focus",
            category = prefs[KEY_ACTIVE_FOCUS_CATEGORY] ?: "",
            linkedTaskId = (prefs[KEY_ACTIVE_FOCUS_TASK_ID] ?: -1L).takeIf { it > 0L },
            linkedHabitId = (prefs[KEY_ACTIVE_FOCUS_HABIT_ID] ?: -1L).takeIf { it > 0L },
            startedAtEpochMs = prefs[KEY_ACTIVE_FOCUS_STARTED_AT_MS] ?: 0L,
            phaseEndEpochMs = prefs[KEY_ACTIVE_FOCUS_PHASE_END_MS] ?: 0L,
            isBreakPhase = prefs[KEY_ACTIVE_FOCUS_IS_BREAK] ?: false,
            pomodoroRound = prefs[KEY_ACTIVE_FOCUS_ROUND] ?: 1,
            isPaused = prefs[KEY_ACTIVE_FOCUS_IS_PAUSED] ?: false,
            pausedRemainingSeconds = prefs[KEY_ACTIVE_FOCUS_PAUSED_REMAINING_SEC] ?: 0,
            pausedStartedWallEpochMs = prefs[KEY_ACTIVE_FOCUS_PAUSED_STARTED_WALL_MS] ?: 0L,
            pausedAccumulatedMs = prefs[KEY_ACTIVE_FOCUS_PAUSED_ACCUM_MS] ?: 0L,
            grayscaleApplied = prefs[KEY_ACTIVE_FOCUS_GRAYSCALE_APPLIED] ?: false,
            distractionAttempts = prefs[KEY_ACTIVE_FOCUS_DISTRACTIONS] ?: 0,
            dndActive = prefs[KEY_ACTIVE_FOCUS_DND_ACTIVE] ?: false
        )
    }

    suspend fun incrementActiveFocusDistractions() {
        dataStore.edit { prefs ->
            val current = prefs[KEY_ACTIVE_FOCUS_DISTRACTIONS] ?: 0
            prefs[KEY_ACTIVE_FOCUS_DISTRACTIONS] = current + 1
        }
    }

    suspend fun clearActiveFocusSnapshot() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACTIVE_FOCUS_MODE)
            prefs.remove(KEY_ACTIVE_FOCUS_PLANNED_MIN)
            prefs.remove(KEY_ACTIVE_FOCUS_SHORT_BREAK)
            prefs.remove(KEY_ACTIVE_FOCUS_LONG_BREAK)
            prefs.remove(KEY_ACTIVE_FOCUS_TITLE)
            prefs.remove(KEY_ACTIVE_FOCUS_CATEGORY)
            prefs.remove(KEY_ACTIVE_FOCUS_TASK_ID)
            prefs.remove(KEY_ACTIVE_FOCUS_HABIT_ID)
            prefs.remove(KEY_ACTIVE_FOCUS_STARTED_AT_MS)
            prefs.remove(KEY_ACTIVE_FOCUS_PHASE_END_MS)
            prefs.remove(KEY_ACTIVE_FOCUS_IS_BREAK)
            prefs.remove(KEY_ACTIVE_FOCUS_ROUND)
            prefs.remove(KEY_ACTIVE_FOCUS_IS_PAUSED)
            prefs.remove(KEY_ACTIVE_FOCUS_PAUSED_REMAINING_SEC)
            prefs.remove(KEY_ACTIVE_FOCUS_PAUSED_STARTED_WALL_MS)
            prefs.remove(KEY_ACTIVE_FOCUS_PAUSED_ACCUM_MS)
            prefs.remove(KEY_ACTIVE_FOCUS_GRAYSCALE_APPLIED)
            prefs.remove(KEY_ACTIVE_FOCUS_DISTRACTIONS)
            prefs.remove(KEY_ACTIVE_FOCUS_DND_ACTIVE)
        }
    }

    suspend fun dismissStarPrompt(nowEpochMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[KEY_STAR_PROMPT_DISMISSED] = true
            prefs[KEY_STAR_PROMPT_DISMISSED_AT_MS] = nowEpochMs
        }
    }

    suspend fun markStarredOnGitHub() {
        dataStore.edit { prefs ->
            prefs[KEY_STAR_PROMPT_STARRED] = true
            prefs[KEY_STAR_PROMPT_DISMISSED] = true
        }
    }

    suspend fun setCloudSyncUri(uri: String) {
        dataStore.edit { prefs -> prefs[KEY_CLOUD_SYNC_URI] = uri }
    }

    suspend fun getCloudSyncUriNow(): String =
        dataStore.data.first()[KEY_CLOUD_SYNC_URI] ?: ""

    suspend fun setCloudSyncTargetMetadata(providerName: String, fileName: String) {
        dataStore.edit { prefs ->
            prefs[KEY_CLOUD_SYNC_PROVIDER_NAME] = providerName
            prefs[KEY_CLOUD_SYNC_FILE_NAME] = fileName
        }
    }

    suspend fun getCloudSyncProviderNameNow(): String =
        dataStore.data.first()[KEY_CLOUD_SYNC_PROVIDER_NAME] ?: ""

    suspend fun recordCloudSyncSuccess(
        providerName: String,
        fileName: String,
        epochMs: Long = System.currentTimeMillis(),
        payloadHash: String = ""
    ) {
        dataStore.edit { prefs ->
            if (providerName.isNotBlank()) prefs[KEY_CLOUD_SYNC_PROVIDER_NAME] = providerName
            if (fileName.isNotBlank()) prefs[KEY_CLOUD_SYNC_FILE_NAME] = fileName
            if (payloadHash.isNotBlank()) prefs[KEY_LAST_SYNCED_PAYLOAD_HASH] = payloadHash
            prefs[KEY_LAST_CLOUD_SYNC_EPOCH_MS] = epochMs
            prefs[KEY_LAST_CLOUD_SYNC_ERROR] = ""
            prefs[KEY_CLOUD_SYNC_PENDING] = false
        }
    }

    suspend fun recordCloudSyncError(errorMessage: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_CLOUD_SYNC_ERROR] = errorMessage
            if (errorMessage.isNotBlank()) {
                prefs[KEY_CLOUD_SYNC_PENDING] = false
            }
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_ENABLED] = enabled
            prefs[KEY_AUTO_SYNC_INTERVAL] = if (enabled) AUTO_SYNC_INSTANT else AUTO_SYNC_OFF
            if (!enabled) {
                prefs[KEY_CLOUD_SYNC_PENDING] = false
            }
        }
    }

    suspend fun isAutoBackupEnabledNow(): Boolean {
        val prefs = dataStore.data.first()
        return prefs[KEY_AUTO_BACKUP_ENABLED] ?: isLegacyIntervalEnabled(prefs[KEY_AUTO_SYNC_INTERVAL])
    }

    suspend fun setCloudSyncPending(pending: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CLOUD_SYNC_PENDING] = pending
        }
    }

    suspend fun getLastSyncedPayloadHashNow(): String =
        dataStore.data.first()[KEY_LAST_SYNCED_PAYLOAD_HASH] ?: ""

    suspend fun clearLastSyncedPayloadHash() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_LAST_SYNCED_PAYLOAD_HASH)
        }
    }

    suspend fun setAutoSyncPassphraseBlob(encryptedBlob: String) {
        dataStore.edit { prefs ->
            if (encryptedBlob.isBlank()) {
                prefs.remove(KEY_AUTO_SYNC_PASSPHRASE_BLOB)
            } else {
                prefs[KEY_AUTO_SYNC_PASSPHRASE_BLOB] = encryptedBlob
            }
        }
    }

    suspend fun getAutoSyncPassphraseBlobNow(): String =
        dataStore.data.first()[KEY_AUTO_SYNC_PASSPHRASE_BLOB] ?: ""

    suspend fun clearAutoSyncPassphraseBlob() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_AUTO_SYNC_PASSPHRASE_BLOB)
        }
    }

    suspend fun isMindfulFrictionEnabledNow(): Boolean =
        dataStore.data.first()[KEY_MINDFUL_FRICTION] ?: false

    suspend fun setFocusSessionActive(active: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_FOCUS_SESSION_ACTIVE] = active }
    }

    suspend fun setFocusSessionEndEpochMs(endEpochMs: Long) {
        dataStore.edit { prefs -> prefs[KEY_FOCUS_SESSION_END_EPOCH_MS] = endEpochMs }
    }

    suspend fun getFocusSessionEndEpochMs(): Long =
        dataStore.data.first()[KEY_FOCUS_SESSION_END_EPOCH_MS] ?: 0L

    suspend fun isFocusSessionRunningNow(): Boolean =
        dataStore.data.first()[KEY_FOCUS_SESSION_ACTIVE] ?: false

    suspend fun isFocusLockActiveNow(): Boolean {
        val prefs = dataStore.data.first()
        val running = prefs[KEY_FOCUS_SESSION_ACTIVE] ?: false
        val lockTracked = prefs[KEY_FOCUS_SUSPEND_APPS] ?: true
        return running && lockTracked
    }

    /**
     * Last Focus configuration the user actually started (in the app, Quick Settings tile or widget).
     * The Home Screen widget starts sessions from this so one tap repeats your usual setup.
     */
    suspend fun getWidgetFocusConfig(): WidgetFocusConfig {
        val prefs = dataStore.data.first()
        return WidgetFocusConfig.sanitized(
            mode = prefs[KEY_WIDGET_FOCUS_MODE],
            timerMinutes = prefs[KEY_LAST_TIMER_MINUTES],
            pomodoroMinutes = prefs[KEY_LAST_POMODORO_MINUTES],
            shortBreakMinutes = prefs[KEY_LAST_SHORT_BREAK_MINUTES],
            longBreakMinutes = prefs[KEY_LAST_LONG_BREAK_MINUTES]
        )
    }

    suspend fun setWidgetFocusMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[KEY_WIDGET_FOCUS_MODE] = WidgetFocusConfig.sanitizeMode(mode)
        }
    }

    /** Remembers the configuration of a Focus session that just started. */
    suspend fun recordFocusConfig(mode: String, minutes: Int, shortBreakMinutes: Int, longBreakMinutes: Int) {
        val safeMode = WidgetFocusConfig.sanitizeMode(mode)
        dataStore.edit { prefs ->
            prefs[KEY_WIDGET_FOCUS_MODE] = safeMode
            when (safeMode) {
                WidgetFocusConfig.MODE_TIMER ->
                    prefs[KEY_LAST_TIMER_MINUTES] = minutes.coerceIn(WidgetFocusConfig.MIN_MINUTES, WidgetFocusConfig.MAX_MINUTES)
                WidgetFocusConfig.MODE_POMODORO -> {
                    prefs[KEY_LAST_POMODORO_MINUTES] = minutes.coerceIn(WidgetFocusConfig.MIN_MINUTES, WidgetFocusConfig.MAX_MINUTES)
                    prefs[KEY_LAST_SHORT_BREAK_MINUTES] = shortBreakMinutes.coerceIn(1, 30)
                    prefs[KEY_LAST_LONG_BREAK_MINUTES] = longBreakMinutes.coerceIn(5, 45)
                }
                else -> Unit
            }
        }
    }

    /**
     * Bedtime Lock window of a commitment. Written once, when the commitment is activated, and keyed by
     * the commitment id so a window can never leak into a later commitment.
     */
    suspend fun setBedtimeConfig(commitmentId: String, config: BedtimeConfig?) {
        dataStore.edit { prefs ->
            if (config == null) {
                prefs.remove(KEY_BEDTIME_COMMITMENT_ID)
                prefs.remove(KEY_BEDTIME_START_MIN)
                prefs.remove(KEY_BEDTIME_END_MIN)
            } else {
                prefs[KEY_BEDTIME_COMMITMENT_ID] = commitmentId
                prefs[KEY_BEDTIME_START_MIN] = config.startMinutes
                prefs[KEY_BEDTIME_END_MIN] = config.endMinutes
            }
        }
    }

    /** The bedtime window for [commitmentId], or null if none was set or it belongs to another commitment. */
    suspend fun getBedtimeConfig(commitmentId: String): BedtimeConfig? {
        val prefs = dataStore.data.first()
        if (prefs[KEY_BEDTIME_COMMITMENT_ID] != commitmentId) return null
        val start = prefs[KEY_BEDTIME_START_MIN] ?: return null
        val end = prefs[KEY_BEDTIME_END_MIN] ?: return null
        return BedtimeConfig.create(start, end)
    }

    /**
     * Immutable "Block new app installs" lock keyed by [commitmentId] so it activates with the
     * commitment, cannot be loosened mid-commitment, and releases automatically on expiration.
     */
    suspend fun setInstallLockEnabled(commitmentId: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            if (!enabled) {
                prefs.remove(KEY_INSTALL_LOCK_COMMITMENT_ID)
                prefs.remove(KEY_INSTALL_LOCK_ENABLED)
            } else {
                prefs[KEY_INSTALL_LOCK_COMMITMENT_ID] = commitmentId
                prefs[KEY_INSTALL_LOCK_ENABLED] = true
            }
        }
    }

    suspend fun isInstallLockEnabled(commitmentId: String): Boolean {
        val prefs = dataStore.data.first()
        return prefs[KEY_INSTALL_LOCK_COMMITMENT_ID] == commitmentId &&
            (prefs[KEY_INSTALL_LOCK_ENABLED] ?: false)
    }

    suspend fun setLastDisciplineScore(score: Int) {
        dataStore.edit { prefs -> prefs[KEY_LAST_DISCIPLINE_SCORE] = score }
    }

    suspend fun getLastDisciplineScore(): Int =
        dataStore.data.first()[KEY_LAST_DISCIPLINE_SCORE] ?: 0

    suspend fun setActiveCommitmentFailClosedMarker(active: Boolean, packages: Set<String>) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_COMMITMENT_MARKER] = active
            prefs[KEY_FAIL_CLOSED_PACKAGES] = if (active) packages else emptySet()
        }
    }

    suspend fun getFailClosedMarker(): Pair<Boolean, Set<String>> {
        val prefs = dataStore.data.first()
        return (prefs[KEY_ACTIVE_COMMITMENT_MARKER] ?: false) to
            (prefs[KEY_FAIL_CLOSED_PACKAGES] ?: emptySet())
    }

    suspend fun setLastUsageQueryEpochMs(epochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_USAGE_QUERY_EPOCH_MS] = epochMs
        }
    }

    suspend fun getLastUsageQueryEpochMs(): Long {
        val prefs = dataStore.data.first()
        return prefs[KEY_LAST_USAGE_QUERY_EPOCH_MS] ?: 0L
    }

    companion object {
        const val DEFAULT_CURRENCY_TZS = "TZS"
        const val AUTO_SYNC_OFF = "off"
        const val AUTO_SYNC_INSTANT = "instant"
        const val STAR_PROMPT_REPEAT_INTERVAL_MS = 30L * 24L * 60L * 60L * 1000L

        fun isLegacyIntervalEnabled(key: String?): Boolean =
            !key.isNullOrBlank() && !key.equals(AUTO_SYNC_OFF, ignoreCase = true)

        fun shouldShowStarPrompt(
            starred: Boolean,
            dismissedAtEpochMs: Long,
            nowEpochMs: Long
        ): Boolean {
            if (starred) return false
            if (dismissedAtEpochMs <= 0L) return true
            return (nowEpochMs - dismissedAtEpochMs) >= STAR_PROMPT_REPEAT_INTERVAL_MS
        }

        fun formatDisplayName(raw: String): String =
            raw.trim()
                .replace(Regex("\\s+"), " ")
                .uppercase()
        private val KEY_USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        private val KEY_ACTIVE_COMMITMENT_MARKER = booleanPreferencesKey("active_commitment_marker")
        private val KEY_FAIL_CLOSED_PACKAGES = stringSetPreferencesKey("fail_closed_packages")
        private val KEY_LAST_USAGE_QUERY_EPOCH_MS = longPreferencesKey("last_usage_query_epoch_ms")
        private val KEY_GRAYSCALE_DURING_FOCUS = booleanPreferencesKey("grayscale_during_focus")
        private val KEY_FOCUS_SUSPEND_APPS = booleanPreferencesKey("focus_suspend_apps")
        private val KEY_MINDFUL_FRICTION = booleanPreferencesKey("mindful_friction")
        private val KEY_SUPPRESS_BLOCKED_NOTIFICATIONS = booleanPreferencesKey("suppress_blocked_notifications")
        private val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        private val KEY_BREATH_ARRIVAL_ENABLED = booleanPreferencesKey("breath_arrival_enabled")
        private val KEY_ACTIVE_FOCUS_MODE = stringPreferencesKey("active_focus_mode")
        private val KEY_ACTIVE_FOCUS_PLANNED_MIN = androidx.datastore.preferences.core.intPreferencesKey("active_focus_planned_min")
        private val KEY_ACTIVE_FOCUS_SHORT_BREAK = androidx.datastore.preferences.core.intPreferencesKey("active_focus_short_break")
        private val KEY_ACTIVE_FOCUS_LONG_BREAK = androidx.datastore.preferences.core.intPreferencesKey("active_focus_long_break")
        private val KEY_ACTIVE_FOCUS_TITLE = stringPreferencesKey("active_focus_title")
        private val KEY_ACTIVE_FOCUS_CATEGORY = stringPreferencesKey("active_focus_category")
        private val KEY_ACTIVE_FOCUS_TASK_ID = longPreferencesKey("active_focus_task_id")
        private val KEY_ACTIVE_FOCUS_HABIT_ID = longPreferencesKey("active_focus_habit_id")
        private val KEY_ACTIVE_FOCUS_STARTED_AT_MS = longPreferencesKey("active_focus_started_at_ms")
        private val KEY_ACTIVE_FOCUS_PHASE_END_MS = longPreferencesKey("active_focus_phase_end_ms")
        private val KEY_ACTIVE_FOCUS_IS_BREAK = booleanPreferencesKey("active_focus_is_break")
        private val KEY_ACTIVE_FOCUS_ROUND = androidx.datastore.preferences.core.intPreferencesKey("active_focus_round")
        private val KEY_ACTIVE_FOCUS_IS_PAUSED = booleanPreferencesKey("active_focus_is_paused")
        private val KEY_ACTIVE_FOCUS_PAUSED_REMAINING_SEC = androidx.datastore.preferences.core.intPreferencesKey("active_focus_paused_remaining_sec")
        private val KEY_ACTIVE_FOCUS_PAUSED_STARTED_WALL_MS = longPreferencesKey("active_focus_paused_started_wall_ms")
        private val KEY_ACTIVE_FOCUS_PAUSED_ACCUM_MS = longPreferencesKey("active_focus_paused_accum_ms")
        private val KEY_ACTIVE_FOCUS_GRAYSCALE_APPLIED = booleanPreferencesKey("active_focus_grayscale_applied")
        private val KEY_ACTIVE_FOCUS_DISTRACTIONS = androidx.datastore.preferences.core.intPreferencesKey("active_focus_distractions")
        private val KEY_ACTIVE_FOCUS_DND_ACTIVE = booleanPreferencesKey("active_focus_dnd_active")
        private val KEY_STAR_PROMPT_DISMISSED = booleanPreferencesKey("star_prompt_dismissed")
        private val KEY_STAR_PROMPT_STARRED = booleanPreferencesKey("star_prompt_starred")
        private val KEY_STAR_PROMPT_DISMISSED_AT_MS = longPreferencesKey("star_prompt_dismissed_at_ms")
        private val KEY_CLOUD_SYNC_URI = stringPreferencesKey("cloud_sync_uri")
        private val KEY_CLOUD_SYNC_PROVIDER_NAME = stringPreferencesKey("cloud_sync_provider_name")
        private val KEY_CLOUD_SYNC_FILE_NAME = stringPreferencesKey("cloud_sync_file_name")
        private val KEY_LAST_CLOUD_SYNC_EPOCH_MS = longPreferencesKey("last_cloud_sync_epoch_ms")
        private val KEY_LAST_CLOUD_SYNC_ERROR = stringPreferencesKey("last_cloud_sync_error")
        private val KEY_AUTO_SYNC_INTERVAL = stringPreferencesKey("auto_sync_interval")
        private val KEY_AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        private val KEY_CLOUD_SYNC_PENDING = booleanPreferencesKey("cloud_sync_pending")
        private val KEY_LAST_SYNCED_PAYLOAD_HASH = stringPreferencesKey("last_synced_payload_hash")
        private val KEY_AUTO_SYNC_PASSPHRASE_BLOB = stringPreferencesKey("auto_sync_passphrase_blob")
        private val KEY_FOCUS_SESSION_ACTIVE = booleanPreferencesKey("focus_session_active")
        private val KEY_FOCUS_SESSION_END_EPOCH_MS = longPreferencesKey("focus_session_end_epoch_ms")
        private val KEY_BEDTIME_COMMITMENT_ID = stringPreferencesKey("bedtime_commitment_id")
        private val KEY_BEDTIME_START_MIN = androidx.datastore.preferences.core.intPreferencesKey("bedtime_start_min")
        private val KEY_BEDTIME_END_MIN = androidx.datastore.preferences.core.intPreferencesKey("bedtime_end_min")
        private val KEY_INSTALL_LOCK_COMMITMENT_ID = stringPreferencesKey("install_lock_commitment_id")
        private val KEY_INSTALL_LOCK_ENABLED = booleanPreferencesKey("install_lock_enabled")
        private val KEY_LAST_DISCIPLINE_SCORE = androidx.datastore.preferences.core.intPreferencesKey("last_discipline_score")
        private val KEY_WIDGET_FOCUS_MODE = stringPreferencesKey("widget_focus_mode")
        private val KEY_LAST_TIMER_MINUTES = androidx.datastore.preferences.core.intPreferencesKey("last_timer_minutes")
        private val KEY_LAST_POMODORO_MINUTES = androidx.datastore.preferences.core.intPreferencesKey("last_pomodoro_minutes")
        private val KEY_LAST_SHORT_BREAK_MINUTES = androidx.datastore.preferences.core.intPreferencesKey("last_short_break_minutes")
        private val KEY_LAST_LONG_BREAK_MINUTES = androidx.datastore.preferences.core.intPreferencesKey("last_long_break_minutes")
    }
}

/**
 * Focus configuration shared between the app and the Home Screen widget.
 * Pure data + validation so it can be unit-tested without Android.
 */
data class WidgetFocusConfig(
    val mode: String = MODE_TIMER,
    val timerMinutes: Int = DEFAULT_MINUTES,
    val pomodoroMinutes: Int = DEFAULT_MINUTES,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15
) {
    /** Planned minutes for the currently selected [mode] (Stopwatch has no planned length). */
    val minutesForMode: Int
        get() = when (mode) {
            MODE_POMODORO -> pomodoroMinutes
            MODE_STOPWATCH -> 0
            else -> timerMinutes
        }

    companion object {
        const val MODE_TIMER = "Timer"
        const val MODE_POMODORO = "Pomodoro"
        const val MODE_STOPWATCH = "Stopwatch"
        const val DEFAULT_MINUTES = 25
        const val MIN_MINUTES = 1
        const val MAX_MINUTES = 180

        /** Cycle order used by the widget's mode chip. */
        val MODES: List<String> = listOf(MODE_TIMER, MODE_POMODORO, MODE_STOPWATCH)

        fun sanitizeMode(raw: String?): String = raw?.takeIf { it in MODES } ?: MODE_TIMER

        fun nextMode(current: String): String {
            val index = MODES.indexOf(sanitizeMode(current))
            return MODES[(index + 1) % MODES.size]
        }

        fun sanitized(
            mode: String?,
            timerMinutes: Int?,
            pomodoroMinutes: Int?,
            shortBreakMinutes: Int?,
            longBreakMinutes: Int?
        ): WidgetFocusConfig = WidgetFocusConfig(
            mode = sanitizeMode(mode),
            timerMinutes = (timerMinutes ?: DEFAULT_MINUTES).coerceIn(MIN_MINUTES, MAX_MINUTES),
            pomodoroMinutes = (pomodoroMinutes ?: DEFAULT_MINUTES).coerceIn(MIN_MINUTES, MAX_MINUTES),
            shortBreakMinutes = (shortBreakMinutes ?: 5).coerceIn(1, 30),
            longBreakMinutes = (longBreakMinutes ?: 15).coerceIn(5, 45)
        )
    }
}

/**
 * Persisted live Focus session state so Android OEM process kills or Doze sleep never drop
 * an active Focus session or leave locks stuck.
 */
data class ActiveFocusSnapshot(
    val mode: String,
    val plannedMinutes: Int,
    val shortBreakMinutes: Int,
    val longBreakMinutes: Int,
    val title: String,
    val category: String,
    val linkedTaskId: Long?,
    val linkedHabitId: Long?,
    val startedAtEpochMs: Long,
    val phaseEndEpochMs: Long,
    val isBreakPhase: Boolean,
    val pomodoroRound: Int,
    val isPaused: Boolean,
    val pausedRemainingSeconds: Int,
    val pausedStartedWallEpochMs: Long = 0L,
    val pausedAccumulatedMs: Long,
    val grayscaleApplied: Boolean = false,
    val distractionAttempts: Int,
    val dndActive: Boolean
)
