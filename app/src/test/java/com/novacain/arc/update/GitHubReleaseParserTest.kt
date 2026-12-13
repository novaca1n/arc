package com.novacain.arc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseParserTest {

    @Test
    fun skipsDraftsAndReleasesWithoutApkAndPicksFirstApk() {
        val json = """
            [
              {
                "tag_name": "v0.1.0-alpha9",
                "name": "Draft release",
                "draft": true,
                "prerelease": true,
                "body": "Hidden draft",
                "published_at": "2026-12-13T10:00:00Z",
                "html_url": "https://github.com/novaca1n/arc/releases/tag/v0.1.0-alpha9",
                "assets": [
                  {
                    "name": "arc-draft.apk",
                    "size": 1024,
                    "browser_download_url": "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha9/arc-draft.apk"
                  }
                ]
              },
              {
                "tag_name": "v0.1.0-alpha4",
                "name": "No APK",
                "draft": false,
                "prerelease": true,
                "body": "Only checksum",
                "assets": [
                  {
                    "name": "checksums.sha256",
                    "size": 128,
                    "browser_download_url": "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha4/checksums.sha256"
                  }
                ]
              },
              {
                "tag_name": "v0.1.0-alpha3",
                "name": "arc 0.1.0-alpha3",
                "draft": false,
                "prerelease": true,
                "body": "### Highlights\n- Built-in updater",
                "published_at": "2026-12-13T11:00:00Z",
                "html_url": "https://github.com/novaca1n/arc/releases/tag/v0.1.0-alpha3",
                "assets": [
                  {
                    "name": "arc.sha256",
                    "size": 64,
                    "browser_download_url": "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha3/arc.sha256"
                  },
                  {
                    "name": "arc-v0.1.0-alpha3-release.apk",
                    "size": 12345678,
                    "browser_download_url": "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha3/arc-v0.1.0-alpha3-release.apk"
                  },
                  {
                    "name": "arc-debug.apk",
                    "size": 99999999,
                    "browser_download_url": "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha3/arc-debug.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val releases = GitHubReleaseParser.parseReleases(json)
        assertEquals(1, releases.size)
        val release = releases.single()
        assertEquals("v0.1.0-alpha3", release.tag)
        assertTrue(release.prerelease)
        assertEquals("arc-v0.1.0-alpha3-release.apk", release.apkName)
        assertEquals(12345678L, release.apkSizeBytes)
        assertEquals("### Highlights\n- Built-in updater", release.body)

        val latest = GitHubReleaseParser.pickLatestNewer(releases, "0.1.0-alpha2")
        assertNotNull(latest)
        assertEquals("v0.1.0-alpha3", latest?.tag)

        assertNull(GitHubReleaseParser.pickLatestNewer(releases, "0.1.0-alpha3"))
        assertNull(GitHubReleaseParser.pickLatestNewer(releases, "0.1.0"))
    }

    @Test
    fun roundTripsCachedJson() {
        val original = AppRelease(
            tag = "v0.1.0-alpha3",
            name = "arc 0.1.0-alpha3",
            body = "Fixed things",
            prerelease = true,
            publishedAt = "2026-12-13T11:00:00Z",
            htmlUrl = "https://github.com/novaca1n/arc/releases/tag/v0.1.0-alpha3",
            apkName = "arc-release.apk",
            apkUrl = "https://github.com/novaca1n/arc/releases/download/v0.1.0-alpha3/arc-release.apk",
            apkSizeBytes = 4200000L,
            version = SemVer.parse("v0.1.0-alpha3")!!,
        )

        val encoded = GitHubReleaseParser.toJson(original)
        val decoded = GitHubReleaseParser.fromJson(encoded)
        assertEquals(original, decoded)
    }
}
