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

    val autoSyncIntervalKey: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_AUTO_SYNC_INTERVAL] ?: AUTO_SYNC_OFF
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
        epochMs: Long = System.currentTimeMillis()
    ) {
        dataStore.edit { prefs ->
            if (providerName.isNotBlank()) prefs[KEY_CLOUD_SYNC_PROVIDER_NAME] = providerName
            if (fileName.isNotBlank()) prefs[KEY_CLOUD_SYNC_FILE_NAME] = fileName
            prefs[KEY_LAST_CLOUD_SYNC_EPOCH_MS] = epochMs
            prefs[KEY_LAST_CLOUD_SYNC_ERROR] = ""
        }
    }

    suspend fun recordCloudSyncError(errorMessage: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_CLOUD_SYNC_ERROR] = errorMessage
        }
    }

    suspend fun setAutoSyncIntervalKey(intervalKey: String) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_SYNC_INTERVAL] = intervalKey
        }
    }

    suspend fun getAutoSyncIntervalKeyNow(): String =
        dataStore.data.first()[KEY_AUTO_SYNC_INTERVAL] ?: AUTO_SYNC_OFF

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
        const val STAR_PROMPT_REPEAT_INTERVAL_MS = 30L * 24L * 60L * 60L * 1000L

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
        private val KEY_STAR_PROMPT_DISMISSED = booleanPreferencesKey("star_prompt_dismissed")
        private val KEY_STAR_PROMPT_STARRED = booleanPreferencesKey("star_prompt_starred")
        private val KEY_STAR_PROMPT_DISMISSED_AT_MS = longPreferencesKey("star_prompt_dismissed_at_ms")
        private val KEY_CLOUD_SYNC_URI = stringPreferencesKey("cloud_sync_uri")
        private val KEY_CLOUD_SYNC_PROVIDER_NAME = stringPreferencesKey("cloud_sync_provider_name")
        private val KEY_CLOUD_SYNC_FILE_NAME = stringPreferencesKey("cloud_sync_file_name")
        private val KEY_LAST_CLOUD_SYNC_EPOCH_MS = longPreferencesKey("last_cloud_sync_epoch_ms")
        private val KEY_LAST_CLOUD_SYNC_ERROR = stringPreferencesKey("last_cloud_sync_error")
        private val KEY_AUTO_SYNC_INTERVAL = stringPreferencesKey("auto_sync_interval")
        private val KEY_AUTO_SYNC_PASSPHRASE_BLOB = stringPreferencesKey("auto_sync_passphrase_blob")
        private val KEY_FOCUS_SESSION_ACTIVE = booleanPreferencesKey("focus_session_active")
        private val KEY_FOCUS_SESSION_END_EPOCH_MS = longPreferencesKey("focus_session_end_epoch_ms")
        private val KEY_LAST_DISCIPLINE_SCORE = androidx.datastore.preferences.core.intPreferencesKey("last_discipline_score")
    }
}
