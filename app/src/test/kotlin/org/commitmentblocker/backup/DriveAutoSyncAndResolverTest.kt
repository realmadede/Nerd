package org.commitmentblocker.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveAutoSyncAndResolverTest {

    @Test
    fun `auto sync intervals cover off, 24h, 7d, and 30d with exact hours`() {
        assertEquals(4, AutoSyncInterval.entries.size)
        assertEquals(0L, AutoSyncInterval.OFF.intervalHours)
        assertEquals(24L, AutoSyncInterval.DAILY.intervalHours)
        assertEquals(168L, AutoSyncInterval.WEEKLY.intervalHours)
        assertEquals(720L, AutoSyncInterval.MONTHLY.intervalHours)

        assertEquals(AutoSyncInterval.OFF, AutoSyncInterval.fromKey(null))
        assertEquals(AutoSyncInterval.OFF, AutoSyncInterval.fromKey("unknown"))
        assertEquals(AutoSyncInterval.DAILY, AutoSyncInterval.fromKey("24h"))
        assertEquals(AutoSyncInterval.WEEKLY, AutoSyncInterval.fromKey("7d"))
        assertEquals(AutoSyncInterval.MONTHLY, AutoSyncInterval.fromKey("30d"))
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
