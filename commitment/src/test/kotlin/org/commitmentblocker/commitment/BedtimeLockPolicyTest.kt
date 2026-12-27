package org.commitmentblocker.commitment

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BedtimeLockPolicyTest {

    private val zone = "Africa/Dar_es_Salaam"
    private val night = BedtimeConfig(21 * 60, 6 * 60)

    private fun at(hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, 26, hour, minute).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()

    @Test
    fun `overnight window is inside after start and before end`() {
        assertTrue(BedtimeLockPolicy.isInsideWindow(night, at(21, 0), zone))
        assertTrue(BedtimeLockPolicy.isInsideWindow(night, at(23, 59), zone))
        assertTrue(BedtimeLockPolicy.isInsideWindow(night, at(0, 0), zone))
        assertTrue(BedtimeLockPolicy.isInsideWindow(night, at(5, 59), zone))
        assertFalse(BedtimeLockPolicy.isInsideWindow(night, at(6, 0), zone))
        assertFalse(BedtimeLockPolicy.isInsideWindow(night, at(12, 0), zone))
        assertFalse(BedtimeLockPolicy.isInsideWindow(night, at(20, 59), zone))
    }

    @Test
    fun `validation enforces sane window length`() {
        assertEquals(BedtimeConfig.Validation.OK, BedtimeConfig.validate(21 * 60, 6 * 60))
        assertEquals(BedtimeConfig.Validation.OK, BedtimeConfig.validate(22 * 60, 7 * 60))
        assertEquals(BedtimeConfig.Validation.OK, BedtimeConfig.validate(13 * 60, 14 * 60)) // exactly 1h
        assertEquals(BedtimeConfig.Validation.TOO_SHORT, BedtimeConfig.validate(21 * 60, 21 * 60))
        assertEquals(BedtimeConfig.Validation.TOO_SHORT, BedtimeConfig.validate(21 * 60, 21 * 60 + 30))
        assertEquals(BedtimeConfig.Validation.TOO_LONG, BedtimeConfig.validate(18 * 60, 7 * 60)) // 13h
        assertEquals(BedtimeConfig.Validation.TOO_LONG, BedtimeConfig.validate(0, 23 * 60 + 59))
        assertEquals(BedtimeConfig.Validation.OUT_OF_RANGE, BedtimeConfig.validate(-1, 60))
        assertEquals(BedtimeConfig.Validation.OUT_OF_RANGE, BedtimeConfig.validate(60, 1440))
        assertNull(BedtimeConfig.create(21 * 60, 21 * 60))
        assertEquals(BedtimeConfig(21 * 60, 6 * 60), BedtimeConfig.create(21 * 60, 6 * 60))
    }

    @Test
    fun `duration wraps across midnight`() {
        assertEquals(9 * 60, night.durationMinutes)
        assertEquals(60, BedtimeConfig(13 * 60, 14 * 60).durationMinutes)
    }

    @Test
    fun `formatting`() {
        assertEquals("21:00 – 06:00", night.formattedRange())
        assertEquals("06:05", BedtimeConfig.formatMinutes(6 * 60 + 5))
        assertEquals("00:00", BedtimeConfig.formatMinutes(1440))
        assertEquals("23:30", BedtimeConfig.formatMinutes(-30))
    }

    @Test
    fun `minutes until change counts to the end when inside and the start when outside`() {
        assertEquals(60, BedtimeLockPolicy.minutesUntilChange(night, at(5, 0), zone))
        assertEquals(9 * 60, BedtimeLockPolicy.minutesUntilChange(night, at(21, 0), zone))
        assertEquals(3 * 60, BedtimeLockPolicy.minutesUntilChange(night, at(18, 0), zone))
        assertEquals(15 * 60, BedtimeLockPolicy.minutesUntilChange(night, at(6, 0), zone))
        val s = BedtimeLockPolicy.status(night, at(23, 0), zone, adminActive = true)
        assertTrue(s.insideWindow)
        assertEquals(7 * 60, s.minutesUntilChange)
    }

    private fun decide(
        config: BedtimeConfig? = night,
        now: Long = at(23, 0),
        admin: Boolean = true,
        call: Boolean = false,
        keyguard: Boolean = false,
        fg: String? = "com.instagram.android",
        sinceLock: Long = Long.MAX_VALUE
    ) = BedtimeLockPolicy.decide(config, now, zone, admin, call, keyguard, fg, BedtimeLockPolicy.ALWAYS_EXEMPT_PACKAGES, sinceLock)

    @Test
    fun `locks when inside the window with admin active`() {
        assertEquals(BedtimeDecision.LOCK, decide())
        assertEquals(BedtimeDecision.LOCK, decide(fg = null))
        assertEquals(BedtimeDecision.LOCK, decide(now = at(3, 15)))
    }

    @Test
    fun `does not lock outside the window or without a bedtime or without admin`() {
        assertEquals(BedtimeDecision.OUTSIDE_WINDOW, decide(now = at(14, 0)))
        assertEquals(BedtimeDecision.NO_BEDTIME, decide(config = null))
        assertEquals(BedtimeDecision.ADMIN_INACTIVE, decide(admin = false))
    }

    @Test
    fun `never locks during a call or a ringtone and never over dialer or alarm apps`() {
        assertEquals(BedtimeDecision.CALL_IN_PROGRESS, decide(call = true))
        assertEquals(BedtimeDecision.EXEMPT_APP, decide(fg = "com.google.android.deskclock"))
        assertEquals(BedtimeDecision.EXEMPT_APP, decide(fg = "com.android.emergency"))
        assertEquals(BedtimeDecision.EXEMPT_APP, decide(fg = "com.samsung.android.incallui"))
    }

    @Test
    fun `does not lock over a secure lock screen so emergency calls and alarms stay reachable`() {
        assertEquals(BedtimeDecision.KEYGUARD_SHOWING, decide(keyguard = true))
        assertEquals(BedtimeDecision.KEYGUARD_SHOWING, decide(keyguard = true, fg = "com.android.systemui"))
        // outside the window the keyguard flag is irrelevant
        assertEquals(BedtimeDecision.OUTSIDE_WINDOW, decide(keyguard = true, now = at(14, 0)))
        // once unlocked the lock applies again
        assertEquals(BedtimeDecision.LOCK, decide(keyguard = false, fg = "com.android.systemui"))
    }

    @Test
    fun `cooldown prevents a lock loop but a stale lock does not`() {
        assertEquals(BedtimeDecision.COOLDOWN, decide(sinceLock = 500))
        assertEquals(BedtimeDecision.COOLDOWN, decide(sinceLock = 0))
        assertEquals(BedtimeDecision.LOCK, decide(sinceLock = BedtimeLockPolicy.MIN_RELOCK_INTERVAL_MS))
        assertEquals(BedtimeDecision.LOCK, decide(sinceLock = 60_000))
    }

    // ---- Settings guard ----

    private val settings = "com.android.settings"

    @Test
    fun `blocks Nerd app info with force stop and uninstall`() {
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("App info", "Nerd", "Force stop", "Uninstall"), "Nerd"))
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Storage & cache", "Clear data"), "Nerd"))
    }

    @Test
    fun `blocks device admin deactivation and the accessibility toggle for Nerd`() {
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Deactivate this device admin app"), "Nerd"))
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Use Nerd", "Off"), "Nerd"))
        assertTrue(SettingsGuardPolicy.shouldBlock("com.google.android.packageinstaller", listOf("Do you want to uninstall Nerd?"), "Nerd"))
    }

    @Test
    fun `leaves the rest of Settings alone`() {
        // The apps list shows the name but no action words.
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Apps", "Nerd", "Netflix", "Notes"), "Nerd"))
        // Another app's info page has action words but not Nerd's name.
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("TikTok", "Force stop", "Uninstall"), "Nerd"))
        // Wi-Fi etc.
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Wi-Fi", "Bluetooth", "Disable"), "Nerd"))
        // A longer word that merely contains the label is not the label.
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerdy Notes", "Uninstall"), "Nerd"))
    }

    @Test
    fun `lets Nerd's device admin be activated but not deactivated`() {
        assertFalse(
            SettingsGuardPolicy.shouldBlock(settings, listOf("Device admin apps", "Nerd", "Activate this device admin app", "Activate"), "Nerd")
        )
        assertTrue(
            SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Deactivate this device admin app"), "Nerd")
        )
    }

    @Test
    fun `whole word matching ignores look-alike words`() {
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Disabled apps"), "Nerd"))
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Uninstalled apps"), "Nerd"))
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Disable"), "Nerd"))
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Uninstall updates"), "Nerd"))
        // space-less scripts fall back to substring matching
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "是否卸载此应用"), "Nerd", listOf("卸载")))
    }

    @Test
    fun `ignores every package that is not a settings or installer package`() {
        assertFalse(SettingsGuardPolicy.shouldBlock("com.instagram.android", listOf("Nerd", "Force stop"), "Nerd"))
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, emptyList(), "Nerd"))
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Force stop"), "  "))
    }

    @Test
    fun `localized terms are honoured and matching is case-insensitive`() {
        assertTrue(SettingsGuardPolicy.shouldBlock(settings, listOf("NERD", "Lazimisha kusimamisha"), "nerd", listOf("lazimisha kusimamisha")))
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Lazimisha kusimamisha"), "Nerd"))
        // too-short terms are ignored so an empty resource string can't match everything
        assertFalse(SettingsGuardPolicy.shouldBlock(settings, listOf("Nerd", "Apps"), "Nerd", listOf("", "a")))
    }

    @Test
    fun `allows Android 9+ DeviceAdminAdd activation screen even when Uninstall app button is visible`() {
        assertFalse(
            SettingsGuardPolicy.shouldBlock(
                settings,
                listOf("Nerd", "Activate this device admin app", "Cancel", "Uninstall app"),
                "Nerd"
            )
        )
        // Deactivation screen with Uninstall app is still blocked
        assertTrue(
            SettingsGuardPolicy.shouldBlock(
                settings,
                listOf("Nerd", "Deactivate this device admin app", "Uninstall app"),
                "Nerd"
            )
        )
    }

    @Test
    fun `matches multiple labels including accessibility service label and Samsung turn off dialog`() {
        assertTrue(
            SettingsGuardPolicy.shouldBlock(
                packageName = settings,
                visibleTexts = listOf("Nerd Shield", "Turn off Nerd Shield?", "Turn off", "Cancel"),
                appLabels = listOf("Nerd Debug", "Nerd Shield")
            )
        )
        assertTrue(
            SettingsGuardPolicy.shouldBlock(
                packageName = settings,
                visibleTexts = listOf("Nerd Shield", "Nerd Shield verwenden", "Aus"),
                appLabels = listOf("Nerd", "Nerd Shield"),
                extraDangerTerms = listOf("Nerd Shield verwenden")
            )
        )
    }
}
