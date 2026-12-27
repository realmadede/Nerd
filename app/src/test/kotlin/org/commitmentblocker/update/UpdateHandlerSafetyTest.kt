package org.commitmentblocker.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    @Test
    fun selectReleaseAssetsPrefersNerdLatestApkAndReturnsEmptyWhenNoApk() {
        val hex = "b".repeat(64)
        val selected = UpdateHandler.selectReleaseAssets(
            listOf(
                UpdateHandler.ReleaseAsset(
                    name = "Nerd-latest.apk",
                    downloadUrl = "https://github.com/realmadede/Nerd/releases/download/v4.9.0/Nerd-latest.apk",
                    rawDigest = "sha256:$hex"
                ),
                UpdateHandler.ReleaseAsset(
                    name = "nerd-v4.9.0.apk",
                    downloadUrl = "https://github.com/realmadede/Nerd/releases/download/v4.9.0/nerd-v4.9.0.apk",
                    rawDigest = ""
                ),
                UpdateHandler.ReleaseAsset(
                    name = "SHA256SUMS.txt",
                    downloadUrl = "https://github.com/realmadede/Nerd/releases/download/v4.9.0/SHA256SUMS.txt"
                )
            )
        )
        assertEquals("Nerd-latest.apk", selected.apkName)
        assertEquals(hex, selected.apkDigestSha256)
        assertTrue(selected.directApkUrl.endsWith("Nerd-latest.apk"))
        assertTrue(selected.checksumUrl.endsWith("SHA256SUMS.txt"))

        val none = UpdateHandler.selectReleaseAssets(
            listOf(UpdateHandler.ReleaseAsset("SHA256SUMS.txt", "https://example.com/SHA256SUMS.txt"))
        )
        assertEquals("", none.directApkUrl)
    }
}
