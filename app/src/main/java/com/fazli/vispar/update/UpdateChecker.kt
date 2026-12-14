package com.fazli.vispar.update

import android.content.Context
import android.os.Build
import android.util.Log
import com.fazli.vispar.BuildConfig
import com.fazli.vispar.data.api.Api
import com.fazli.vispar.utils.DeviceUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Request

@Serializable
data class GitHubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0,
)

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
)

data class UpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val releaseUrl: String,
    val downloadUrl: String,
)

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Checks GitHub Releases for newer versions of Vispar and picks the right APK for this device
 * (phone vs Android TV and CPU architecture).
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val PREFS = "vispar_updates"
    private const val KEY_DISMISSED_TAG = "dismissed_tag"
    private const val KEY_DISMISSED_AT = "dismissed_at"
    private const val SNOOZE_MS = 24L * 60 * 60 * 1000

    private val latestReleaseUrl get() = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest"
    private val releasesListUrl get() = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases?per_page=10"

    /** True when [latestVersion] (e.g. "v1.2.0") is strictly newer than [currentVersion] ("1.1.0"). */
    fun isVersionNewer(currentVersion: String, latestVersion: String): Boolean {
        val current = parseVersion(currentVersion)
        val latest = parseVersion(latestVersion)
        if (latest.isEmpty()) return false
        for (i in 0 until maxOf(current.size, latest.size)) {
            val c = current.getOrElse(i) { 0 }
            val l = latest.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersion(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isBlank()) return emptyList()
        return cleaned.split('.').mapNotNull { it.toIntOrNull() }
    }

    /**
     * Picks the best APK asset for this device edition (android vs android-tv) and ABI, falling
     * back to the universal APK and finally the GitHub release page.
     */
    fun pickDownloadUrl(
        release: GitHubRelease,
        isTv: Boolean,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS ?: emptyArray(),
    ): String {
        val apks = release.assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
        }
        if (apks.isEmpty()) return release.htmlUrl

        val editionApks = apks.filter { asset ->
            val lower = asset.name.lowercase()
            if (isTv) lower.contains("-android-tv-")
            else lower.contains("-android-") && !lower.contains("-android-tv-")
        }.ifEmpty { apks }

        for (abi in supportedAbis) {
            val match = editionApks.firstOrNull { it.name.contains("-$abi.apk", ignoreCase = true) }
            if (match != null) return match.browserDownloadUrl
        }
        val universal = editionApks.firstOrNull { it.name.contains("-universal.apk", ignoreCase = true) }
        return universal?.browserDownloadUrl ?: release.htmlUrl
    }

    suspend fun checkForUpdate(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val release = fetchLatestRelease()
                ?: return@withContext UpdateCheckResult.UpToDate
            if (!isVersionNewer(BuildConfig.VERSION_NAME, release.tagName)) {
                return@withContext UpdateCheckResult.UpToDate
            }
            val isTv = BuildConfig.TV_BUILD || DeviceUtils.isTv(context)
            val versionName = release.tagName.trim().removePrefix("v").removePrefix("V")
            val downloadUrl = pickDownloadUrl(release, isTv)
            UpdateCheckResult.Available(
                UpdateInfo(
                    tagName = release.tagName,
                    versionName = versionName.ifBlank { release.tagName },
                    title = release.name.ifBlank { release.tagName },
                    notes = release.body.trim(),
                    releaseUrl = release.htmlUrl,
                    downloadUrl = downloadUrl.ifBlank { release.htmlUrl },
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed: ${e.message}")
            UpdateCheckResult.Error(e.message ?: "error")
        }
    }

    private fun fetchLatestRelease(): GitHubRelease? {
        val latestReq = Request.Builder()
            .url(latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .build()
        Api.client.newCall(latestReq).execute().use { res ->
            if (res.isSuccessful) {
                val body = res.body?.string().orEmpty()
                if (body.isNotBlank()) {
                    val release = Api.json.decodeFromString(GitHubRelease.serializer(), body)
                    if (!release.draft && !release.prerelease && release.tagName.isNotBlank()) {
                        return release
                    }
                }
            } else if (res.code != 404) {
                throw IllegalStateException("GitHub API HTTP ${res.code}")
            }
        }

        // Fallback when /releases/latest returns 404 or a draft.
        val listReq = Request.Builder()
            .url(releasesListUrl)
            .header("Accept", "application/vnd.github+json")
            .build()
        Api.client.newCall(listReq).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("GitHub API HTTP ${res.code}")
            val body = res.body?.string().orEmpty()
            if (body.isBlank()) return null
            val list = Api.json.decodeFromString<List<GitHubRelease>>(body)
            return list.firstOrNull { !it.draft && !it.prerelease && it.tagName.isNotBlank() }
        }
    }

    /** Avoids nagging on every launch if the user tapped "Later" for this version within 24 hours. */
    fun shouldNotify(context: Context, tagName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val dismissedTag = prefs.getString(KEY_DISMISSED_TAG, null)
        val dismissedAt = prefs.getLong(KEY_DISMISSED_AT, 0L)
        if (dismissedTag == tagName && nowMs - dismissedAt < SNOOZE_MS) return false
        return true
    }

    fun markDismissed(context: Context, tagName: String, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_TAG, tagName)
            .putLong(KEY_DISMISSED_AT, nowMs)
            .apply()
    }
}
