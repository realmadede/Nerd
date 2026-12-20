package org.commitmentblocker.persistence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesDataStoreTest {

    @Test
    fun starPromptShowsInitiallyAndRepeatsEvery30DaysAfterDismiss() {
        val t0 = 1_700_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L

        // Never dismissed, not starred -> show
        assertTrue(AppPreferencesDataStore.shouldShowStarPrompt(starred = false, dismissedAtEpochMs = 0L, nowEpochMs = t0))

        // Dismissed at t0 -> hidden for 29 days
        assertFalse(AppPreferencesDataStore.shouldShowStarPrompt(starred = false, dismissedAtEpochMs = t0, nowEpochMs = t0 + 29L * dayMs))

        // 30 days after dismiss -> show again
        assertTrue(AppPreferencesDataStore.shouldShowStarPrompt(starred = false, dismissedAtEpochMs = t0, nowEpochMs = t0 + 30L * dayMs))

        // Starred -> never show again even after 30+ days
        assertFalse(AppPreferencesDataStore.shouldShowStarPrompt(starred = true, dismissedAtEpochMs = 0L, nowEpochMs = t0))
        assertFalse(AppPreferencesDataStore.shouldShowStarPrompt(starred = true, dismissedAtEpochMs = t0, nowEpochMs = t0 + 60L * dayMs))
    }

    @Test
    fun formatDisplayNameEnforcesUppercase() {
        assertEquals("BAGOMWA RAPHAEL", AppPreferencesDataStore.formatDisplayName("  bagomwa   raphael "))
        assertEquals("MADEDE", AppPreferencesDataStore.formatDisplayName("madede"))
        assertEquals("JOHN DOE", AppPreferencesDataStore.formatDisplayName("jOHN dOE"))
    }
}
