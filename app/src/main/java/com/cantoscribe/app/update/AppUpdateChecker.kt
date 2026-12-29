package com.cantoscribe.app.update

import com.cantoscribe.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Checks GitHub Releases (`atticus-sin/CantoScribe`) for newer app versions.
 */
class AppUpdateChecker(
    private val repoOwner: String = DEFAULT_REPO_OWNER,
    private val repoName: String = DEFAULT_REPO_NAME,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
) {

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CantoScribe-Android/$currentVersion")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub returned HTTP ${response.code}")
                }
                val body = response.body?.string()
                    ?: return@withContext UpdateCheckResult.Error("Empty response from GitHub")
                val release = parseLatestReleaseJson(body)
                    ?: return@withContext UpdateCheckResult.Error("Could not parse release metadata")

                if (isNewerVersion(release.versionName, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(release)
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersion = normalizeVersion(currentVersion),
                        latestVersion = release.versionName,
                    )
                }
            }
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Network error while checking updates")
        }
    }

    companion object {
        const val DEFAULT_REPO_OWNER = "atticus-sin"
        const val DEFAULT_REPO_NAME = "CantoScribe"

        fun parseLatestReleaseJson(json: String): AppReleaseInfo? {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            if (root.optBoolean("draft", false)) return null

            val tagName = root.optString("tag_name").trim()
            val htmlUrl = root.optString("html_url").trim()
            if (tagName.isBlank() || htmlUrl.isBlank()) return null

            val versionName = normalizeVersion(tagName)
            val releaseTitle = root.optString("name").trim().ifBlank { "CantoScribe $tagName" }
            val releaseNotes = root.optString("body").trim()

            var bestApkUrl: String? = null
            var bestApkName: String? = null
            var bestApkSize: Long? = null
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    val downloadUrl = asset.optString("browser_download_url").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                        val size = asset.optLong("size", -1L).takeIf { it > 0L }
                        val isPreferredAbi = name.contains("arm64", ignoreCase = true)
                        if (bestApkUrl == null || isPreferredAbi) {
                            bestApkUrl = downloadUrl
                            bestApkName = name
                            bestApkSize = size
                            if (isPreferredAbi) break
                        }
                    }
                }
            }

            return AppReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                releaseTitle = releaseTitle,
                releaseNotes = releaseNotes,
                htmlUrl = htmlUrl,
                apkDownloadUrl = bestApkUrl,
                apkFileName = bestApkName,
                apkSizeBytes = bestApkSize,
            )
        }

        fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V")

        /**
         * Returns true if [remoteVersion] is strictly newer than [currentVersion].
         * Supports standard semver (e.g. 1.2.0 > 1.1.9) and pre-release tags (1.2.0 > 1.2.0-beta1).
         */
        fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
            val remote = parseSemver(remoteVersion)
            val current = parseSemver(currentVersion)

            val maxLen = maxOf(remote.numbers.size, current.numbers.size)
            for (i in 0 until maxLen) {
                val r = remote.numbers.getOrElse(i) { 0 }
                val c = current.numbers.getOrElse(i) { 0 }
                if (r != c) return r > c
            }

            // Same numeric core: stable release is newer than a pre-release
            return when {
                remote.preRelease == null && current.preRelease != null -> true
                remote.preRelease != null && current.preRelease == null -> false
                remote.preRelease != null && current.preRelease != null -> remote.preRelease > current.preRelease
                else -> false
            }
        }

        private data class ParsedSemver(
            val numbers: List<Int>,
            val preRelease: String?,
        )

        private fun parseSemver(raw: String): ParsedSemver {
            val clean = normalizeVersion(raw).substringBefore("+")
            val core = clean.substringBefore("-")
            val pre = clean.substringAfter("-", "").takeIf { it.isNotBlank() }
            val nums = core.split(".").map { part ->
                part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
            return ParsedSemver(nums, pre)
        }
    }
}
