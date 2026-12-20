package org.commitmentblocker.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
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
        val releaseUrl: String
    ) : UpdateCheckResult()

    data class Failed(val reason: String) : UpdateCheckResult()
}

/**
 * Opt-in, strictly user-initiated GitHub Releases update checker.
 * Sends zero telemetry, zero device identifiers, and performs zero background network calls.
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
            if (code == 404) {
                return@withContext UpdateCheckResult.UpToDate(currentVersionName)
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Failed("GitHub returned HTTP $code.")
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            evaluateReleaseJson(current, currentVersionName, body)
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Offline or unreachable: ${e.message ?: "network unavailable"}")
        } finally {
            connection?.disconnect()
        }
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
            val htmlUrl = obj.optString("html_url", "")
            val assets = obj.optJSONArray("assets")
            var directApkUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        directApkUrl = url
                        if (name.equals("Nerd-latest.apk", ignoreCase = true)) break
                    }
                }
            }
            val downloadUrl = directApkUrl.ifBlank { htmlUrl }
            val notes = obj.optString("body", "").take(600)

            if (latest > current) {
                UpdateCheckResult.UpdateAvailable(
                    currentVersion = currentVersionName,
                    latestVersion = tagName,
                    releaseNotes = notes,
                    releaseUrl = downloadUrl
                )
            } else {
                UpdateCheckResult.UpToDate(currentVersionName)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Malformed release response: ${e.message}")
        }
    }

    companion object {
        const val DEFAULT_GITHUB_REPO = "realmadede/Nerd"
    }
}
