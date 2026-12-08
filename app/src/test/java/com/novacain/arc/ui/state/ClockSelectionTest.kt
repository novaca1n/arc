package com.novacain.arc.ui.state

import com.novacain.arc.faces.Clocks
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClockSelectionTest {
    @Test
    fun encodesEveryRegisteredFaceWithNothingMetadata() {
        val timestamp = 1_795_617_267_635L
        assertEquals(67, Clocks.IDS.size)
        for (id in Clocks.IDS + ANITIME_CLOCK_ID) {
            val raw = ClockSelection.encode(id, timestamp)
            val json = JSONObject(raw)
            assertEquals(id, ClockSelection.id(raw))
            assertEquals(timestamp, json.getJSONObject("metadata").getLong("appliedTimestamp"))
            assertEquals(0, json.getJSONArray("axes").length())
        }
    }

    @Test
    fun migratesLegacyCrdFacesWithoutUsingThePrivateIdAsFallback() {
        for (id in Clocks.IDS) {
            assertEquals(id, ClockSelection.reconcile(id.replaceFirst("ARC_", "NC_"), null, true, false))
        }
        assertEquals(Clocks.DEFAULT, ClockSelection.reconcile("NC_REMOVED", ANITIME_CLOCK_ID, true, true))
        assertEquals("DEFAULT", ClockSelection.reconcile("NC_CRD_1", null, false, true))
        assertNull(ClockSelection.reconcile("NTYPE_16B", Clocks.DEFAULT, true, true))
    }

    @Test
    fun legacyAniTimeNeedsThePrivatePluginEvenWhenPublicClocksIsEnabled() {
        assertEquals("DEFAULT", ClockSelection.reconcile("NC_ANITIME", Clocks.DEFAULT, true, false))
        assertEquals(ANITIME_CLOCK_ID, ClockSelection.reconcile("NC_ANITIME", null, false, true))
        assertEquals("DEFAULT", ClockSelection.reconcile(ANITIME_CLOCK_ID, null, true, false))
        assertNull(ClockSelection.reconcile(ANITIME_CLOCK_ID, null, false, true))
        assertFalse(ClockSelection.canSelect(CLOCKS_PLUGIN_ID, ANITIME_CLOCK_ID))
        assertFalse(ClockSelection.canSelect(ANITIME_PLUGIN_ID, Clocks.DEFAULT))
    }

    @Test
    fun retirementResetsOnlyTheSelectedPluginAndChecksForAConcurrentStockChange() {
        assertNull(ClockSelection.retirementTarget(ANITIME_CLOCK_ID, CLOCKS_PLUGIN_ID))
        assertNull(ClockSelection.retirementTarget(Clocks.DEFAULT, ANITIME_PLUGIN_ID))
        assertNull(ClockSelection.retirementTarget("ARC_OTHER_PLUGIN", CLOCKS_PLUGIN_ID))
        assertNull(ClockSelection.retirementTarget("NTYPE_16B", ANITIME_PLUGIN_ID))
        assertNull(ClockSelection.retirementTarget("NC_CRD_1", CLOCKS_PLUGIN_ID))
        assertNull(ClockSelection.retirementTarget("NC_ANITIME", ANITIME_PLUGIN_ID))
        assertEquals("DEFAULT", ClockSelection.retirementTarget(Clocks.DEFAULT, CLOCKS_PLUGIN_ID))
        assertEquals("DEFAULT", ClockSelection.retirementTarget(ANITIME_CLOCK_ID, ANITIME_PLUGIN_ID))

        val arc = ClockSelection.encode(Clocks.DEFAULT, 1)
        val stock = ClockSelection.encode("NTYPE_16B", 2)
        val reset = ClockSelection.encode("DEFAULT", 3)
        assertEquals(0 to "put|$reset", runCommand(arc, stock = arc, next = reset))
        assertEquals(1 to "", runCommand(arc, stock = stock, next = reset))
    }

    @Test
    fun shellPassesExactJsonAsOneArgumentWithoutExpandingIt() {
        val id = "test'\"\n\$" + "(printf BAD)`printf BAD`"
        val json = ClockSelection.encode(id, 12)
        assertEquals(id, ClockSelection.id(json))
        assertEquals(0 to "put|$json", runCommand(null, stock = "null", next = json))
    }

    private fun runCommand(expected: String?, stock: String, next: String): Pair<Int, String> {
        val script = """
            settings() {
                [ "${'$'}1" = --user ] && [ "${'$'}2" = current ] || return 2
                [ "${'$'}4" = secure ] && [ "${'$'}5" = lock_screen_custom_clock_face ] || return 2
                if [ "${'$'}3" = get ]; then printf '%s\n' "${'$'}OBSERVED"
                elif [ "${'$'}3" = put ] && [ "${'$'}#" = 6 ]; then printf 'put|%s' "${'$'}6"
                else return 2
                fi
            }
        """.trimIndent() + "\n" + ClockSelection.command(expected, next)
        val process = ProcessBuilder("sh", "-c", script)
            .apply { environment()["OBSERVED"] = stock }
            .start()
        val out = process.inputStream.bufferedReader().use { it.readText() }
        return process.waitFor() to out
    }
}
