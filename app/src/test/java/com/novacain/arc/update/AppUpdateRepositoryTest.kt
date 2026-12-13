package com.novacain.arc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateRepositoryTest {

    private class MemoryUpdateStore : UpdateStore {
        override var autoCheckEnabled: Boolean = true
        override var lastCheckMs: Long = 0L
        override var cachedReleaseJson: String? = null
        override var dismissedTag: String? = null
    }

    private fun releaseJson(tag: String): String = """
        [
          {
            "tag_name": "$tag",
            "name": "arc $tag",
            "draft": false,
            "prerelease": true,
            "body": "Changes in $tag",
            "assets": [
              {
                "name": "arc-$tag.apk",
                "size": 5000000,
                "browser_download_url": "https://github.com/novaca1n/arc/releases/download/$tag/arc-$tag.apk"
              }
            ]
          }
        ]
    """.trimIndent()

    @Test
    fun throttlesNonForcedChecksAndAllowsForceBypass() {
        var now = 1_000_000L
        var calls = 0
        val store = MemoryUpdateStore()
        val repo = AppUpdateRepository(
            source = ReleaseSource {
                calls++
                releaseJson("v0.1.0-alpha3")
            },
            store = store,
            currentVersion = "0.1.0-alpha2",
            clock = { now },
        )

        val first = repo.check(force = false)
        assertTrue(first is UpdateCheckResult.Available)
        assertEquals(1, calls)
        assertEquals(now, store.lastCheckMs)

        now += 60_000L
        val throttled = repo.check(force = false)
        assertTrue(throttled is UpdateCheckResult.Skipped)
        assertEquals("v0.1.0-alpha3", (throttled as UpdateCheckResult.Skipped).cached?.tag)
        assertEquals(1, calls)

        val forced = repo.check(force = true)
        assertTrue(forced is UpdateCheckResult.Available)
        assertEquals(2, calls)

        now += AppUpdateRepository.CHECK_INTERVAL_MS
        val afterInterval = repo.check(force = false)
        assertTrue(afterInterval is UpdateCheckResult.Available)
        assertEquals(3, calls)
    }

    @Test
    fun respectsAutoCheckDisabledAndPreservesLastCheckOnFailure() {
        var now = 1_000_000L
        var calls = 0
        var shouldFail = false
        val store = MemoryUpdateStore().apply { autoCheckEnabled = false }
        val repo = AppUpdateRepository(
            source = ReleaseSource {
                calls++
                if (shouldFail) throw UpdateCheckException(UpdateErrorKind.NETWORK, "Offline")
                releaseJson("v0.1.0-alpha3")
            },
            store = store,
            currentVersion = "0.1.0-alpha2",
            clock = { now },
        )

        val skipped = repo.check(force = false)
        assertTrue(skipped is UpdateCheckResult.Skipped)
        assertEquals(0, calls)

        shouldFail = true
        val failed = repo.check(force = true)
        assertTrue(failed is UpdateCheckResult.Failed)
        assertEquals(1, calls)
        assertEquals(0L, store.lastCheckMs)
        assertNull(store.cachedReleaseJson)
    }

    @Test
    fun dismissesSpecificTagAndReappearsForNewerTag() {
        var tag = "v0.1.0-alpha3"
        val store = MemoryUpdateStore()
        val repo = AppUpdateRepository(
            source = ReleaseSource { releaseJson(tag) },
            store = store,
            currentVersion = "0.1.0-alpha2",
        )

        val first = (repo.check(force = true) as UpdateCheckResult.Available).release
        assertFalse(repo.isDismissed(first))

        repo.dismiss(first.tag)
        assertTrue(repo.isDismissed(first))

        tag = "v0.1.0-alpha4"
        val newer = (repo.check(force = true) as UpdateCheckResult.Available).release
        assertNotNull(newer)
        assertFalse(repo.isDismissed(newer))
    }
}
