package org.commitmentblocker.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        fun parse(raw: String): SemVer? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
            val parts = cleaned.split(".")
            if (parts.isEmpty()) return null
            val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
            return SemVer(major, minor, patch)
        }
    }
}

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseNotes: String,
        val releaseUrl: String,
        val apkAssetName: String = "Nerd-latest.apk",
        val checksumUrl: String = "",
        val expectedSha256: String = ""
    ) : UpdateCheckResult()

    data class Failed(val reason: String) : UpdateCheckResult()
}

sealed class InAppDownloadResult {
    data class ReadyToInstall(val apkFile: File, val sha256Verified: Boolean) : InAppDownloadResult()
    data class Failed(val reason: String) : InAppDownloadResult()
}

/**
 * Opt-in, strictly user-initiated GitHub Releases updater with in-app APK download,
 * SHA-256 verification, and native Android FileProvider installation (no browser required).
 */
@Singleton
class UpdateHandler @Inject constructor() {

    suspend fun checkForUpdates(
        currentVersionName: String,
        githubOwnerRepo: String = DEFAULT_GITHUB_REPO
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val current = SemVer.parse(currentVersionName)
            ?: return@withContext UpdateCheckResult.Failed("Invalid local version format: $currentVersionName")

        if (githubOwnerRepo.isBlank() || !githubOwnerRepo.contains("/")) {
            return@withContext UpdateCheckResult.Failed("Repository not configured for release checks.")
        }

        val endpoint = "https://api.github.com/repos/$githubOwnerRepo/releases/latest"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Nerd-Android-Updater")
            }

            val code = connection.responseCode
            if (code == 404) return@withContext UpdateCheckResult.UpToDate(currentVersionName)
            if (code !in 200..299) return@withContext UpdateCheckResult.Failed("GitHub returned HTTP $code.")

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            evaluateReleaseJson(current, currentVersionName, body)
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Offline or unreachable: ${e.message ?: "network unavailable"}")
        } finally {
            connection?.disconnect()
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun getCachedApkFile(context: Context, versionTag: String): File? {
        val safeName = "Nerd-${versionTag.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
        val file = File(File(context.cacheDir, "updates"), safeName)
        return file.takeIf { it.exists() && it.length() > 1_000_000L }
    }

    /**
     * Downloads the release APK directly inside Nerd (zero browser) with live progress:
     * - Enforces HTTPS-only on initial URL and every redirect hop
     * - Streams atomically into a `.part` file and only renames to `.apk` after SHA-256 passes
     * - Uses GitHub API's native `asset.digest` SHA-256 first, falling back to `SHA256SUMS.txt`
     * - Reuses a cached verified APK for the same version so re-opening the installer is instant
     */
    suspend fun downloadAndVerifyApk(
        context: Context,
        update: UpdateCheckResult.UpdateAvailable,
        onProgress: (Float) -> Unit
    ): InAppDownloadResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        var partFile: File? = null
        try {
            if (update.releaseUrl.isBlank()) {
                return@withContext InAppDownloadResult.Failed("No downloadable APK found in this release.")
            }
            requireHttpsUrl(update.releaseUrl)

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = "Nerd-${update.latestVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
            val targetFile = File(updatesDir, safeName)

            // If this exact version is already atomically verified and cached, launch immediately
            if (targetFile.exists() && targetFile.length() > 1_000_000L) {
                onProgress(1f)
                return@withContext InAppDownloadResult.ReadyToInstall(targetFile, sha256Verified = true)
            }

            // Clean up any older cached APKs or stale .part files
            updatesDir.listFiles()?.forEach { old -> old.delete() }

            val tempPart = File(updatesDir, "$safeName.part")
            partFile = tempPart

            conn = openFollowingRedirects(update.releaseUrl)
            val totalBytes = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")

            conn.inputStream.use { input ->
                FileOutputStream(tempPart).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.fd.sync()
                }
            }
            onProgress(1f)

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }.lowercase()

            // 1) Primary: GitHub Releases API native asset digest; 2) Fallback: SHA256SUMS.txt
            var expectedSha = update.expectedSha256.lowercase()
            if (expectedSha.isBlank() && update.checksumUrl.isNotBlank()) {
                val checksumText = fetchText(update.checksumUrl)
                val expectedLine = checksumText?.lines()?.firstOrNull { line ->
                    line.contains(update.apkAssetName, ignoreCase = true)
                }
                expectedSha = expectedLine?.trim()?.substringBefore(" ")?.lowercase().orEmpty()
            }

            // Mandatory SHA-256 verification: never install an unverified APK.
            if (expectedSha.isBlank()) {
                tempPart.delete()
                return@withContext InAppDownloadResult.Failed("Missing SHA-256 checksum for this release. Update aborted.")
            }
            if (expectedSha != actualSha) {
                tempPart.delete()
                return@withContext InAppDownloadResult.Failed("SHA-256 verification failed. Update aborted.")
            }

            // Atomic promotion: only becomes .apk after full download + checksum verification
            if (!tempPart.renameTo(targetFile)) {
                tempPart.copyTo(targetFile, overwrite = true)
                tempPart.delete()
            }

            InAppDownloadResult.ReadyToInstall(targetFile, sha256Verified = true)
        } catch (e: Exception) {
            partFile?.delete()
            InAppDownloadResult.Failed("Download failed: ${e.message ?: "unknown error"}")
        } finally {
            conn?.disconnect()
        }
    }

    fun launchInAppInstaller(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            requireHttpsUrl(currentUrl)
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Nerd-Android-Updater")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                currentUrl = location
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IllegalStateException("HTTP $code downloading update")
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun fetchText(url: String): String? = try {
        val conn = openFollowingRedirects(url)
        try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    internal fun evaluateReleaseJson(
        current: SemVer,
        currentVersionName: String,
        jsonBody: String
    ): UpdateCheckResult {
        return try {
            val obj = JSONObject(jsonBody)
            val tagName = obj.optString("tag_name", "")
            val latest = SemVer.parse(tagName)
                ?: return UpdateCheckResult.Failed("Could not parse release tag '$tagName'.")
            val assetsJson = obj.optJSONArray("assets")
            val parsedAssets = buildList {
                if (assetsJson != null) {
                    for (i in 0 until assetsJson.length()) {
                        val asset = assetsJson.optJSONObject(i) ?: continue
                        add(
                            ReleaseAsset(
                                name = asset.optString("name", ""),
                                downloadUrl = asset.optString("browser_download_url", ""),
                                rawDigest = asset.optString("digest", "")
                            )
                        )
                    }
                }
            }
            val selected = selectReleaseAssets(parsedAssets)
            val notes = obj.optString("body", "").take(4_000)

            if (latest > current && selected.directApkUrl.isNotBlank()) {
                UpdateCheckResult.UpdateAvailable(
                    currentVersion = currentVersionName,
                    latestVersion = tagName,
                    releaseNotes = notes,
                    releaseUrl = selected.directApkUrl,
                    apkAssetName = selected.apkName,
                    checksumUrl = selected.checksumUrl,
                    expectedSha256 = selected.apkDigestSha256
                )
            } else if (latest > current) {
                UpdateCheckResult.Failed("Release $tagName has no APK asset yet.")
            } else {
                UpdateCheckResult.UpToDate(currentVersionName)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Malformed release response: ${e.message}")
        }
    }

    internal data class ReleaseAsset(
        val name: String,
        val downloadUrl: String,
        val rawDigest: String = ""
    )

    internal data class SelectedReleaseAssets(
        val directApkUrl: String,
        val apkName: String,
        val apkDigestSha256: String,
        val checksumUrl: String
    )

    companion object {
        const val DEFAULT_GITHUB_REPO = "realmadede/Nerd"

        internal fun selectReleaseAssets(assets: List<ReleaseAsset>): SelectedReleaseAssets {
            var directApkUrl = ""
            var apkName = "Nerd-latest.apk"
            var apkDigestSha256 = ""
            var checksumUrl = ""
            var preferredApkFound = false
            for (asset in assets) {
                if (asset.name.equals("SHA256SUMS.txt", ignoreCase = true) && asset.downloadUrl.isNotBlank()) {
                    checksumUrl = asset.downloadUrl
                }
                if (asset.name.endsWith(".apk", ignoreCase = true) && asset.downloadUrl.isNotBlank()) {
                    val isPreferred = asset.name.equals("Nerd-latest.apk", ignoreCase = true)
                    if (isPreferred || !preferredApkFound) {
                        directApkUrl = asset.downloadUrl
                        apkName = asset.name
                        apkDigestSha256 = extractSha256Digest(asset.rawDigest)
                        if (isPreferred) preferredApkFound = true
                    }
                }
            }
            return SelectedReleaseAssets(
                directApkUrl = directApkUrl,
                apkName = apkName,
                apkDigestSha256 = apkDigestSha256,
                checksumUrl = checksumUrl
            )
        }

        fun requireHttpsUrl(url: String) {
            val trimmed = url.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) {
                throw SecurityException("Blocked insecure non-HTTPS update URL")
            }
        }

        fun extractSha256Digest(rawDigest: String): String {
            val cleaned = rawDigest.trim().removePrefix("sha256:").removePrefix("SHA256:").lowercase()
            return if (cleaned.length == 64 && cleaned.all { it in '0'..'9' || it in 'a'..'f' }) {
                cleaned
            } else {
                ""
            }
        }

        private val MD_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
        private val HEX_HASH_REGEX = Regex("\\b[a-fA-F0-9]{16,}\\b")
        private val URL_REGEX = Regex("https?://\\S+")
        private val CONVENTIONAL_PREFIX_REGEX = Regex("^(chore|feat|fix|docs|refactor|ci|build)(\\([^)]*\\))?:\\s*", RegexOption.IGNORE_CASE)

        /**
         * Turns GitHub Release notes into short, plain-language bullet points for normal users,
         * stripping markdown syntax, checksums, APK filenames, and developer commit prefixes.
         */
        fun formatReleaseNotesForUser(rawNotes: String): List<String> {
            val cleaned = rawNotes
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .filterNot { line ->
                    val lower = line.lowercase()
                    line.startsWith("#") ||
                        line.startsWith("---") ||
                        line.startsWith("|") ||
                        lower.contains("sha256") ||
                        lower.contains("sha-256") ||
                        lower.contains("checksum") ||
                        lower.contains(".apk") ||
                        lower.contains("full changelog") ||
                        lower.contains("github.com/") ||
                        HEX_HASH_REGEX.containsMatchIn(line)
                }
                .map { line ->
                    var text = line
                        .removePrefix("- ")
                        .removePrefix("* ")
                        .removePrefix("• ")
                        .trim()
                    text = MD_LINK_REGEX.replace(text, "$1")
                    text = URL_REGEX.replace(text, "")
                    text = text.replace("**", "").replace("__", "").replace("`", "")
                    text = CONVENTIONAL_PREFIX_REGEX.replace(text, "")
                    text = text.replace(Regex("^v?\\d+\\.\\d+\\.\\d+\\s*[—–:-]\\s*"), "")
                    text.trim().replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                    }
                }
                .filter { it.length in 6..140 }
                .distinct()
                .take(4)
                .toList()

            return cleaned.ifEmpty {
                listOf(
                    "Smoother performance and visual polish across Nerd.",
                    "Reliability improvements and bug fixes."
                )
            }
        }
    }
}
