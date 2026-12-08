package com.novacain.arc.runtime.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class GuardTest {
    private class FakeClock(
        var nowMs: Long = 1_000_000L,
        var elapsedMs: Long = 10_000L,
    ) : GuardClock {
        override fun currentTimeMillis(): Long = nowMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
    }

    @Test
    fun perPluginIsolationDisablesCrashingPluginWithoutAffectingHost() {
        val storage = InMemoryGuardStorage()
        val clock = FakeClock()
        val guard = Guard(storage, clock, pluginLimit = 2)

        assertTrue(guard.isPluginAllowed("com.example.bad"))
        assertTrue(guard.isPluginAllowed("com.example.good"))

        guard.recordPluginFailure("com.example.bad", IllegalStateException("fail1"))
        assertTrue(guard.isPluginAllowed("com.example.bad"))

        guard.recordPluginFailure("com.example.bad", IllegalStateException("fail2"))
        assertFalse(guard.isPluginAllowed("com.example.bad"))
        assertTrue(guard.isPluginAllowed("com.example.good"))
        assertEquals(listOf("com.example.bad"), guard.disabledPlugins().map { it.pluginId })

        guard.resetPlugin("com.example.bad")
        assertTrue(guard.isPluginAllowed("com.example.bad"))
    }

    @Test
    fun hostSafeModeTriggersAfterThreeCrashesInTenMinuteWindowAndResetsAfterStableUptime() {
        val storage = InMemoryGuardStorage()
        val clock = FakeClock(nowMs = 10_000_000L, elapsedMs = 60_000L)
        val guard = Guard(storage, clock)

        // Simulate 2 recent crashes in storage
        storage.write(Guard.HOST_GUARD_KEY, "2\n${clock.nowMs - 5_000L}\njava.lang.RuntimeException at A.b(A.java:1)")
        var scheduledDelay = -1L
        var scheduledTask: Runnable? = null
        val allowedAfterTwo = guard.enterHost(
            pkg = "com.android.systemui",
            process = "com.android.systemui",
            scheduleStableReset = { delay, task ->
                scheduledDelay = delay
                scheduledTask = task
            },
        )
        assertTrue(allowedAfterTwo)
        assertEquals(Guard.DEFAULT_STABLE_MS, scheduledDelay)

        // After 45s stable uptime, counter resets to 0
        scheduledTask!!.run()
        assertEquals("0", storage.read(Guard.HOST_GUARD_KEY))

        // 3 crashes within 10 min -> SafeMode
        storage.write(Guard.HOST_GUARD_KEY, "3\n${clock.nowMs - 1_000L}\njava.lang.NullPointerException at B.c(B.java:2)")
        var safeModeReported: String? = null
        val allowedAfterThree = guard.enterHost(
            pkg = "com.android.systemui",
            process = "com.android.systemui",
            scheduleStableReset = null,
            onSafeMode = { safeModeReported = it },
        )
        assertFalse(allowedAfterThree)
        assertTrue(safeModeReported!!.startsWith("3 safe"))

        // Crash older than 10 minutes should expire when not yet in safe mode
        storage.write(Guard.HOST_GUARD_KEY, "2\n${clock.nowMs - (11 * 60_000L)}\njava.lang.RuntimeException")
        clock.elapsedMs = 20 * 60_000L // boot was 20 min ago
        assertTrue(guard.enterHost("com.android.systemui", "com.android.systemui", scheduleStableReset = null))
    }

    @Test
    fun androidKillSwitchControlsSystemServer() {
        val storage = InMemoryGuardStorage()
        val guard = Guard(storage, FakeClock())
        assertTrue(guard.isSystemServerAllowed())

        guard.tripSystemServerKillSwitch("SideKey crash")
        assertFalse(guard.isSystemServerAllowed())

        guard.clearSystemServerKillSwitch()
        assertTrue(guard.isSystemServerAllowed())
    }

    @Test
    fun systemServerGuardIsFailSafeAgainstIoAndSecurityExceptions() {
        val throwingStorage = object : GuardStorage {
            override fun read(key: String): String = throw SecurityException("denied")
            override fun write(key: String, value: String): Unit = throw IOException("rofs")
            override fun delete(key: String): Unit = throw SecurityException("denied")
            override fun keysWithPrefix(prefix: String): List<String> = throw IOException("io")
        }
        val guard = Guard(throwingStorage, FakeClock())
        assertTrue(guard.isSystemServerAllowed())
        guard.tripSystemServerKillSwitch("boom")
        guard.clearSystemServerKillSwitch()

        // Unwritable baseDir (a regular file instead of directory) must also never throw
        val tempFile = File.createTempFile("arc-guard-unwritable", ".tmp")
        try {
            val fileStorage = AtomicFileGuardStorage(tempFile)
            val fileGuard = Guard(fileStorage, FakeClock())
            assertTrue(fileGuard.isSystemServerAllowed())
            fileGuard.tripSystemServerKillSwitch("boom")
            fileGuard.clearSystemServerKillSwitch()
            assertEquals(emptyList<String>(), fileStorage.keysWithPrefix("plugin_"))
        } finally {
            tempFile.delete()
        }
    }
}
