package com.fazli.vispar.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparison_detectsNewerVersions() {
        assertTrue(UpdateChecker.isVersionNewer("1.0.0", "v1.1.0"))
        assertTrue(UpdateChecker.isVersionNewer("1.1.0", "v1.1.1"))
        assertTrue(UpdateChecker.isVersionNewer("1.1.0", "2.0.0"))
        assertTrue(UpdateChecker.isVersionNewer("1.0", "v1.0.1"))
        assertFalse(UpdateChecker.isVersionNewer("1.1.0", "v1.1.0"))
        assertFalse(UpdateChecker.isVersionNewer("1.2.0", "v1.1.9"))
        assertFalse(UpdateChecker.isVersionNewer("1.1.0", ""))
    }

    @Test
    fun pickDownloadUrl_matchesEditionAndAbi() {
        val release = GitHubRelease(
            tagName = "v1.2.0",
            htmlUrl = "https://github.com/TssHack/vispar-app/releases/tag/v1.2.0",
            assets = listOf(
                GitHubAsset("Vispar-1.2.0-android-arm64-v8a.apk", "https://example.com/android-arm64.apk"),
                GitHubAsset("Vispar-1.2.0-android-universal.apk", "https://example.com/android-universal.apk"),
                GitHubAsset("Vispar-1.2.0-android-tv-arm64-v8a.apk", "https://example.com/tv-arm64.apk"),
                GitHubAsset("Vispar-1.2.0-android-tv-universal.apk", "https://example.com/tv-universal.apk"),
                GitHubAsset("SHA256SUMS.txt", "https://example.com/SHA256SUMS.txt"),
            )
        )

        assertEquals(
            "https://example.com/android-arm64.apk",
            UpdateChecker.pickDownloadUrl(release, isTv = false, supportedAbis = arrayOf("arm64-v8a", "armeabi-v7a"))
        )
        assertEquals(
            "https://example.com/android-universal.apk",
            UpdateChecker.pickDownloadUrl(release, isTv = false, supportedAbis = arrayOf("x86_64"))
        )
        assertEquals(
            "https://example.com/tv-arm64.apk",
            UpdateChecker.pickDownloadUrl(release, isTv = true, supportedAbis = arrayOf("arm64-v8a"))
        )
        assertEquals(
            "https://example.com/tv-universal.apk",
            UpdateChecker.pickDownloadUrl(release, isTv = true, supportedAbis = arrayOf("armeabi-v7a"))
        )
    }

    @Test
    fun pickDownloadUrl_fallsBackToReleasePageWhenNoApk() {
        val release = GitHubRelease(
            tagName = "v1.2.0",
            htmlUrl = "https://github.com/TssHack/vispar-app/releases/tag/v1.2.0",
            assets = emptyList()
        )
        assertEquals(
            "https://github.com/TssHack/vispar-app/releases/tag/v1.2.0",
            UpdateChecker.pickDownloadUrl(release, isTv = false, supportedAbis = arrayOf("arm64-v8a"))
        )
    }
}
