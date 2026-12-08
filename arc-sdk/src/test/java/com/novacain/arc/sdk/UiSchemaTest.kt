package com.novacain.arc.sdk

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiSchemaTest {
    @Test
    fun parsesPresentationOnlySection() {
        val section = UiSchemaParser.parse(
            org.json.JSONArray("""[{"type":"section","key":"visual","title":"Visual","summary":"Appearance"}]"""),
        ).single()
        assertEquals(UiSchemaItem.Section("visual", "Visual", "Appearance"), section)
    }

    @Test
    fun parsesAllSupportedTypes() {
        val raw = """
            [
              {"type": "toggle", "key": "enabled", "title": "Enable", "default": true},
              {"type": "slider", "key": "radius", "title": "Radius", "min": 0, "max": 32, "step": 2, "default": 12},
              {"type": "select", "key": "mode", "title": "Mode", "default": "calm", "options": [{"value": "calm", "label": "Calm"}]},
              {"type": "action", "key": "reset", "title": "Reset", "actionId": "do_reset"}
            ]
        """.trimIndent()
        val items = UiSchemaParser.parse(JSONArray(raw))
        assertEquals(4, items.size)
        assertTrue(items[0] is UiSchemaItem.Toggle)
        assertEquals(12f, (items[1] as UiSchemaItem.Slider).defaultValue)
        assertEquals("calm", (items[2] as UiSchemaItem.Select).defaultValue)
        assertEquals("do_reset", (items[3] as UiSchemaItem.Action).actionId)
    }

    @Test
    fun rejectsDuplicateKeysAndOutOfRangeDefault() {
        val dup = """
            [
              {"type": "toggle", "key": "k1", "title": "A"},
              {"type": "toggle", "key": "k1", "title": "B"}
            ]
        """.trimIndent()
        assertTrue(runCatching { UiSchemaParser.parse(JSONArray(dup)) }.isFailure)

        val badRange = """
            [{"type": "slider", "key": "r", "title": "R", "min": 10, "max": 20, "default": 25}]
        """.trimIndent()
        assertTrue(runCatching { UiSchemaParser.parse(JSONArray(badRange)) }.isFailure)
    }
}
