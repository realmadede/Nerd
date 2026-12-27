package org.commitmentblocker.backup

import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveAutoSyncAndResolverTest {

    @Test
    fun `legacy auto sync intervals migrate cleanly into instant auto-backup boolean`() {
        assertFalse(AppPreferencesDataStore.isLegacyIntervalEnabled(null))
        assertFalse(AppPreferencesDataStore.isLegacyIntervalEnabled(""))
        assertFalse(AppPreferencesDataStore.isLegacyIntervalEnabled("off"))
        assertFalse(AppPreferencesDataStore.isLegacyIntervalEnabled("OFF"))

        assertTrue(AppPreferencesDataStore.isLegacyIntervalEnabled("24h"))
        assertTrue(AppPreferencesDataStore.isLegacyIntervalEnabled("7d"))
        assertTrue(AppPreferencesDataStore.isLegacyIntervalEnabled("30d"))
        assertTrue(AppPreferencesDataStore.isLegacyIntervalEnabled("instant"))
    }

    @Test
    fun `auto backup observer watches all backed-up Room tables including loans, habit logs, and timetable`() {
        val watched = DriveAutoBackupObserver.BACKUP_TABLES.toSet()
        assertEquals(
            setOf(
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
            ),
            watched
        )
    }

    @Test
    fun `sha256 content hash is deterministic and sensitive to edits`() {
        val hashA = BackupCrypto.sha256Hex("""{"expenses":[{"title":"Coffee","amount":5000}]}""")
        val hashB = BackupCrypto.sha256Hex("""{"expenses":[{"title":"Coffee","amount":5000}]}""")
        val hashC = BackupCrypto.sha256Hex("""{"expenses":[{"title":"Coffee","amount":6000}]}""")

        assertEquals(64, hashA.length)
        assertEquals(hashA, hashB)
        assertNotEquals(hashA, hashC)
    }

    @Test
    fun `drive provider resolver maps SAF authorities to human-readable provider names`() {
        assertEquals(
            "Google Drive",
            DriveProviderResolver.resolveProviderNameFromAuthority("com.google.android.apps.docs.storage")
        )
        assertEquals(
            "OneDrive",
            DriveProviderResolver.resolveProviderNameFromAuthority("com.microsoft.skydrive.content.StorageAccessProvider")
        )
        assertEquals(
            "Dropbox",
            DriveProviderResolver.resolveProviderNameFromAuthority("com.dropbox.product.android.dbapp.document_provider.documents")
        )
        assertEquals(
            "Proton Drive",
            DriveProviderResolver.resolveProviderNameFromAuthority("me.proton.android.drive.documents")
        )
        assertEquals(
            "Nextcloud",
            DriveProviderResolver.resolveProviderNameFromAuthority("org.nextcloud.documents")
        )
        assertEquals(
            "Device Storage",
            DriveProviderResolver.resolveProviderNameFromAuthority("com.android.externalstorage.documents")
        )
        assertNull(DriveProviderResolver.resolveProviderNameFromAuthority("com.example.custom.provider"))
        assertNull(DriveProviderResolver.resolveProviderNameFromAuthority(null))
    }
}
