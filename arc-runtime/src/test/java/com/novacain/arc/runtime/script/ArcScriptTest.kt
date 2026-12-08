package com.novacain.arc.runtime.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcScriptTest {
    private val header = "arc-script 1\ntarget settings.arc-entry\n"

    @Test
    fun readsLegacyAndV2ScriptsAndDetectsConflicts() {
        val style = ArcScript.parse(header + "palette primary\nradius 12")
        assertEquals(mapOf("palette" to "primary", "radius" to "12"), style.bindings["settings.arc-entry"])
        assertEquals(style.bindings, ArcScript.parse(style.encode()).bindings)

        val ripple = ArcScript.parse("arc-script 2\ntarget settings.arc-entry-ripple\nopacity 40")
        assertFalse(style.conflictsWith(ripple))

        val composed = ArcScript.parse(style.encode() + "target settings.arc-entry-ripple\nopacity 40\n")
        assertTrue(composed.conflictsWith(style))
        assertTrue(composed.conflictsWith(ripple))
        assertEquals(1, ripple.optionsForHost("com.android.settings").size)
    }

    @Test
    fun rejectsMalformedTargetsAndOutOfRangeValues() {
        listOf(
            "arc-script 1\ntarget com.android.systemui\nradius 12",
            header + "load plugin.dex",
            header + "radius 40",
            header + "radius 10\nradius 12",
            header + "palette #120000",
            header + "radius 12\ntarget settings.arc-entry-ripple\nopacity 75",
            "arc-script 2\ntarget settings.arc-entry-ripple\nopacity 101",
            "arc-script 2\ntarget settings.arc-entry-ripple\nopacity 20\ntarget settings.arc-entry",
            "arc-script 3\ntarget settings.arc-entry\nradius 12",
        ).forEach { src ->
            assertTrue("Should fail: $src", runCatching { ArcScript.parse(src) }.isFailure)
        }
    }
}
