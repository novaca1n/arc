package com.novacain.arc.core.ipc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AsyncSafePrefsCacheTest {
    @Test
    fun returnsSafeDefaultsWhenProviderFailsOnEarlyBoot() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val cache = AsyncSafePrefsCache(
                fetchPrefsJson = { throw IllegalStateException("ContentProvider not ready") },
                fetchArcOptionsJson = { throw SecurityException("Binder failure") },
                executor = executor,
                asyncInit = false,
            )

            assertFalse(cache.getBoolean("enabled", false))
            assertTrue(cache.getBoolean("feedback", true))
            assertEquals(42, cache.getInt("count", 42))
            assertTrue(cache.getArcOptions().isEmpty())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun asyncInitNeverBlocksCallerAndUpdatesSnapshotInBackground() {
        val gate = CountDownLatch(1)
        val notified = CountDownLatch(1)
        val changedKeys = mutableListOf<String?>()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val cache = AsyncSafePrefsCache(
                fetchPrefsJson = {
                    gate.await(2, TimeUnit.SECONDS)
                    """{"enabled":true,"elasticity":0.8}"""
                },
                fetchArcOptionsJson = { """{"android":{"mode":"fast"}}""" },
                executor = executor,
                asyncInit = true,
            )
            cache.registerListener { key ->
                changedKeys += key
                notified.countDown()
            }

            // Constructor returned immediately before gate opened; reads are safe defaults
            assertFalse(cache.getBoolean("enabled", false))

            gate.countDown()
            assertTrue(notified.await(2, TimeUnit.SECONDS))
            assertTrue(cache.getBoolean("enabled", false))
            assertEquals(0.8f, cache.getFloat("elasticity", 0f), 0.001f)
            assertEquals("fast", cache.getArcOptions()["android"]?.get("mode"))
            assertEquals(1, changedKeys.size)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun transientRefreshErrorPreservesLastKnownGoodSnapshot() {
        val raw = AtomicReference("""{"enabled":true,"scanCode":105}""")
        val executor = Executors.newSingleThreadExecutor()
        try {
            val cache = AsyncSafePrefsCache(
                fetchPrefsJson = { raw.get() ?: throw RuntimeException("transient binder error") },
                fetchArcOptionsJson = { "{}" },
                executor = executor,
                asyncInit = false,
            )
            assertTrue(cache.getBoolean("enabled", false))
            assertEquals(105, cache.getInt("scanCode", 0))

            raw.set(null)
            cache.refreshNow(notifyListeners = true)

            assertTrue(cache.getBoolean("enabled", false))
            assertEquals(105, cache.getInt("scanCode", 0))
        } finally {
            executor.shutdownNow()
        }
    }
}
