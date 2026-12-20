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

    val biometricLockEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_BIOMETRIC_LOCK] ?: false
    }

    val starPromptDismissed: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_STAR_PROMPT_DISMISSED] ?: false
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

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setStarPromptDismissed(dismissed: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_STAR_PROMPT_DISMISSED] = dismissed }
    }

    suspend fun isMindfulFrictionEnabledNow(): Boolean =
        dataStore.data.first()[KEY_MINDFUL_FRICTION] ?: false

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

        fun formatDisplayName(raw: String): String =
            raw.trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { ch -> ch.titlecase() }
                }
        private val KEY_USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        private val KEY_ACTIVE_COMMITMENT_MARKER = booleanPreferencesKey("active_commitment_marker")
        private val KEY_FAIL_CLOSED_PACKAGES = stringSetPreferencesKey("fail_closed_packages")
        private val KEY_LAST_USAGE_QUERY_EPOCH_MS = longPreferencesKey("last_usage_query_epoch_ms")
        private val KEY_GRAYSCALE_DURING_FOCUS = booleanPreferencesKey("grayscale_during_focus")
        private val KEY_FOCUS_SUSPEND_APPS = booleanPreferencesKey("focus_suspend_apps")
        private val KEY_MINDFUL_FRICTION = booleanPreferencesKey("mindful_friction")
        private val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        private val KEY_STAR_PROMPT_DISMISSED = booleanPreferencesKey("star_prompt_dismissed")
    }
}
