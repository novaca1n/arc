package com.novacain.arc.sdk

import com.novacain.arc.sdk.services.DefaultArcServices
import com.novacain.arc.sdk.services.LiquidState
import com.novacain.arc.sdk.services.ProcessLiquidState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginPrefsAndLiquidStateTest {
    @Test
    fun mapPluginPrefsSupportsBlobReadWriteDeleteAndListeners() {
        val prefs = MapPluginPrefs()
        val events = mutableListOf<String?>()
        val reg = prefs.registerListener { events += it }

        val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
        assertTrue(prefs.writeBlob("clock_shot", payload))
        val readBack = prefs.readBlob("clock_shot")
        assertNotNull(readBack)
        assertArrayEquals(payload, readBack)

        // Defensive copy check
        readBack!![0] = (readBack[0].toInt() xor 0xFF).toByte()
        assertEquals(payload[0], prefs.readBlob("clock_shot")!![0])

        assertTrue(prefs.putString("cut_done", "tag1:ok"))
        assertEquals("tag1:ok", prefs.getString("cut_done"))

        assertTrue(prefs.deleteBlob("clock_shot"))
        assertNull(prefs.readBlob("clock_shot"))
        assertFalse(prefs.deleteBlob("clock_shot"))

        // Rejects invalid key or oversized blob (> 4 MiB)
        assertFalse(prefs.writeBlob("../bad", byteArrayOf(1)))
        assertFalse(prefs.writeBlob("huge", ByteArray(MapPluginPrefs.MAX_BLOB_BYTES + 1)))

        assertEquals(listOf("clock_shot", "cut_done", "clock_shot"), events)
        reg.close()
    }

    @Test
    fun processLiquidStateIsSharedAcrossArcServicesInstances() {
        val first = DefaultArcServices()
        val second = DefaultArcServices()
        assertSame(first.liquidState, second.liquidState)
        assertSame(ProcessLiquidState.shared(), first.liquidState)

        val scope = "test-liquid-scope"
        val events = mutableListOf<Pair<String, Boolean>>()
        val sub = second.liquidState.addListener { s, active -> events += s to active }
        try {
            first.liquidState.setActive(scope, true)
            assertTrue(second.liquidState.isActive(scope))
            first.liquidState.setActive(scope, false)
            assertFalse(second.liquidState.isActive(scope))
            assertEquals(listOf(scope to true, scope to false), events)
        } finally {
            first.liquidState.setActive(scope, false)
            sub.close()
        }
    }
}
