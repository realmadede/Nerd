package org.commitmentblocker.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateHandlerSafetyTest {

    @Test
    fun requireHttpsUrlAllowsHttpsAndBlocksInsecureSchemes() {
        UpdateHandler.requireHttpsUrl("https://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk")

        assertThrows(SecurityException::class.java) {
            UpdateHandler.requireHttpsUrl("http://github.com/realmadede/Nerd/releases/latest/download/Nerd-latest.apk")
        }
        assertThrows(SecurityException::class.java) {
            UpdateHandler.requireHttpsUrl("file:///sdcard/evil.apk")
        }
        assertThrows(SecurityException::class.java) {
            UpdateHandler.requireHttpsUrl("")
        }
    }

    @Test
    fun extractSha256DigestParsesValidGitHubAssetDigest() {
        val hex = "a".repeat(64)
        assertEquals(hex, UpdateHandler.extractSha256Digest("sha256:$hex"))
        assertEquals(hex, UpdateHandler.extractSha256Digest("SHA256:${hex.uppercase()}"))
        assertEquals("", UpdateHandler.extractSha256Digest("sha256:short"))
        assertEquals("", UpdateHandler.extractSha256Digest("md5:$hex"))
        assertEquals("", UpdateHandler.extractSha256Digest(""))
    }
}
