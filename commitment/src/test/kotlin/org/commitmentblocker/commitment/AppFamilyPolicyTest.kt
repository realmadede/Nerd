package org.commitmentblocker.commitment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFamilyPolicyTest {

    @Test
    fun `instagram lite and mods resolve to tracked instagram rule`() {
        val igRule = CommitmentAppRule("com.instagram.android", dailyLimitMinutes = 45)
        val rules = listOf(igRule)
        val labels = mapOf("com.instagram.android" to "Instagram")

        assertEquals(
            igRule,
            AppFamilyPolicy.findMatchingRule("com.instagram.lite", "Instagram Lite", rules, labels)
        )
        assertEquals(
            igRule,
            AppFamilyPolicy.findMatchingRule("com.instander.android", "Instander", rules, labels)
        )
        assertEquals(
            igRule,
            AppFamilyPolicy.findMatchingRule("com.custom.clone", "Instagram Pro", rules, labels)
        )
        // Unrelated app must NOT match
        assertNull(
            AppFamilyPolicy.findMatchingRule("com.whatsapp", "WhatsApp", rules, labels)
        )
        // Threads is a distinct family unless separately tracked
        assertNull(
            AppFamilyPolicy.findMatchingRule("com.instagram.barcelona", "Threads", rules, labels)
        )
    }

    @Test
    fun `tiktok lite and youtube revanced resolve to parent rules and companion domains`() {
        val tiktokRule = CommitmentAppRule("com.zhiliaoapp.musically", dailyLimitMinutes = 30)
        val ytRule = CommitmentAppRule("com.google.android.youtube", dailyLimitMinutes = 60)
        val rules = listOf(tiktokRule, ytRule)

        assertEquals(
            tiktokRule,
            AppFamilyPolicy.findMatchingRule("com.zhiliaoapp.musically.go", "TikTok Lite", rules)
        )
        assertEquals(
            ytRule,
            AppFamilyPolicy.findMatchingRule("app.revanced.android.youtube", "YouTube ReVanced", rules)
        )
        assertEquals(
            ytRule,
            AppFamilyPolicy.findMatchingRule("org.schabi.newpipe", "NewPipe", rules)
        )

        val domains = AppFamilyPolicy.companionDomainsFor(rules)
        assertTrue("tiktok.com" in domains)
        assertTrue("youtube.com" in domains)
        assertTrue("youtu.be" in domains)
        assertFalse("instagram.com" in domains)
    }

    @Test
    fun `dynamic heuristic matches lite variants of non-curated apps`() {
        val spotifyRule = CommitmentAppRule("com.spotify.music", dailyLimitMinutes = 45)
        val rules = listOf(spotifyRule)
        val labels = mapOf("com.spotify.music" to "Spotify")

        assertNotNull(
            AppFamilyPolicy.findMatchingRule("com.spotify.lite", "Spotify Lite", rules, labels)
        )
        assertEquals(
            setOf("com.spotify.lite"),
            AppFamilyPolicy.findInstalledSiblings(
                rule = spotifyRule,
                ruleLabel = "Spotify",
                installedApps = listOf(
                    "com.spotify.music" to "Spotify",
                    "com.spotify.lite" to "Spotify Lite",
                    "com.whatsapp" to "WhatsApp"
                )
            )
        )
    }

    @Test
    fun `install guard blocks app stores and apk install prompts while allowing uninstalls and own updates`() {
        assertTrue(AppFamilyPolicy.isBlockedInstallPrompt("com.android.vending", emptyList()))
        assertTrue(AppFamilyPolicy.isBlockedInstallPrompt("com.sec.android.app.samsungapps", emptyList()))

        // APK install prompt for Instagram Lite -> blocked
        assertTrue(
            AppFamilyPolicy.isBlockedInstallPrompt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Instagram Lite", "Do you want to install this app?", "Cancel", "Install"),
                ownLabels = listOf("Nerd")
            )
        )

        // Uninstalling Instagram Lite -> allowed!
        assertFalse(
            AppFamilyPolicy.isBlockedInstallPrompt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Instagram Lite", "Do you want to uninstall this app?", "Cancel", "OK"),
                ownLabels = listOf("Nerd")
            )
        )

        // Nerd's own signed update -> allowed!
        assertFalse(
            AppFamilyPolicy.isBlockedInstallPrompt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Nerd", "Do you want to install an update to this app?", "Install"),
                ownLabels = listOf("Nerd")
            )
        )

        // Third-party app containing "Nerd" as a substring (e.g. NerdWallet) must NOT bypass Install Lock!
        assertTrue(
            AppFamilyPolicy.isBlockedInstallPrompt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("NerdWallet", "Do you want to install this app?", "Install"),
                ownLabels = listOf("Nerd")
            )
        )
    }

    @Test
    fun `regression fixes prevent false sibling matches and mutual cancellation`() {
        val ytRule = CommitmentAppRule("com.google.android.youtube", dailyLimitMinutes = 30)
        val igRule = CommitmentAppRule("com.instagram.android", dailyLimitMinutes = 30)

        // YouTube Music / Studio / Kids must NOT be falsely locked when only YouTube is tracked
        assertNull(
            AppFamilyPolicy.findMatchingRule(
                "com.google.android.apps.youtube.music",
                "YouTube Music",
                listOf(ytRule)
            )
        )
        assertNull(
            AppFamilyPolicy.findMatchingRule(
                "com.google.android.apps.youtube.kids",
                "YouTube Kids",
                listOf(ytRule)
            )
        )

        // Threads beta package must resolve to Threads family, not Instagram
        assertNull(
            AppFamilyPolicy.findMatchingRule(
                "com.instagram.barcelona.beta",
                "Threads Beta",
                listOf(igRule)
            )
        )

        // Separately tracked siblings (allTrackedPackages) must NOT be returned as unmanaged siblings
        val igLiteRule = CommitmentAppRule("com.instagram.lite", dailyLimitMinutes = 15)
        val siblings = AppFamilyPolicy.findInstalledSiblings(
            rule = igRule,
            ruleLabel = "Instagram",
            installedApps = listOf(
                "com.instagram.android" to "Instagram",
                "com.instagram.lite" to "Instagram Lite",
                "com.instander.android" to "Instander"
            ),
            allTrackedPackages = setOf(igRule.packageName, igLiteRule.packageName)
        )
        assertEquals(setOf("com.instander.android"), siblings)

        // OEM generic segments like xiaomi/oplus must not cause cross-app false positives
        val miVideo = CommitmentAppRule("com.xiaomi.video", dailyLimitMinutes = 20)
        assertNull(
            AppFamilyPolicy.findMatchingRule(
                "com.xiaomi.calendar",
                "Calendar",
                listOf(miVideo),
                mapOf("com.xiaomi.video" to "Mi Video")
            )
        )
    }
}
