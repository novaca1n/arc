package com.novacain.arc.core.patch

import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatchAndDeviceTest {
    @Test
    fun parsesVectorScopeOutput() {
        val output = """
            Package                 User
            --------------------------------
            com.android.systemui    0
            com.nothing.launcher    0
            com.android.settings    0
            com.android.systemui    0
            invalid_line
        """.trimIndent()
        assertEquals(
            listOf("com.android.systemui", "com.nothing.launcher", "com.android.settings"),
            parseScopeLines(output),
        )
    }

    @Test
    fun aliveChecksPidAndTimestamp() {
        val running = RootResult.Ok(0, "1234 5678\n")
        assertTrue(Alive.isPidAliveInOutput(5678, markedAt = 2000L, requestedAt = 1000L, running))
        assertFalse(Alive.isPidAliveInOutput(9999, markedAt = 2000L, requestedAt = 1000L, running))
        assertFalse(Alive.isPidAliveInOutput(5678, markedAt = 500L, requestedAt = 1000L, running))
        assertFalse(Alive.isPidAliveInOutput(5678, markedAt = 2000L, requestedAt = 1000L, RootResult.Fail(RootCause.DENIED, "")))
    }

    @Test
    fun stopCommandKillsPersistentSystemUiAndForceStopsRegularPackages() {
        val sysuiCmd = Patcher.stopCommandForTarget("com.android.systemui")
        assertFalse(sysuiCmd.contains("am force-stop"))
        assertTrue(sysuiCmd.contains("pidof com.android.systemui"))
        assertTrue(sysuiCmd.contains("kill"))

        assertEquals("am force-stop com.android.settings", Patcher.stopCommandForTarget("com.android.settings"))
    }
}
