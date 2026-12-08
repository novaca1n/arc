package com.novacain.arc.ui

import com.novacain.arc.sdk.SelectOption
import com.novacain.arc.sdk.UiSchemaItem
import com.novacain.arc.ui.state.UiSchemaState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class UiSchemaStateTest {
    private val schema = listOf(
        UiSchemaItem.Toggle("enabled", "Enable", defaultValue = true),
        UiSchemaItem.Slider("scale", "Scale", min = 0.5f, max = 2.0f, step = 0.25f, defaultValue = 1.0f),
        UiSchemaItem.Slider("offset", "Offset", min = -40f, max = 40f, step = 1f, defaultValue = 0f),
        UiSchemaItem.Select(
            key = "mode",
            title = "Mode",
            options = listOf(SelectOption("0", "Auto"), SelectOption("1", "Custom")),
            defaultValue = "0",
        ),
    )

    @Test
    fun readsDefaultsAndWritesValuesWithClamping() {
        val defaults = UiSchemaState.readValues(schema, "{}")
        assertEquals(true, defaults["enabled"])
        assertEquals(1.0f, defaults["scale"])
        assertEquals(0f, defaults["offset"])
        assertEquals("0", defaults["mode"])

        var json = UiSchemaState.writeToggle("{}", "enabled", false)
        json = UiSchemaState.writeSlider(json, schema[1] as UiSchemaItem.Slider, 1.38f)
        json = UiSchemaState.writeSlider(json, schema[2] as UiSchemaItem.Slider, 100f)
        json = UiSchemaState.writeSelect(json, schema[3] as UiSchemaItem.Select, "1")

        val obj = JSONObject(json)
        assertEquals(false, obj.getBoolean("enabled"))
        assertEquals(1.5, obj.getDouble("scale"), 0.001)
        assertEquals(40, obj.getInt("offset"))
        assertEquals(1, obj.getInt("mode"))

        val readBack = UiSchemaState.readValues(schema, json)
        assertEquals(false, readBack["enabled"])
        assertEquals(1.5f, readBack["scale"])
        assertEquals(40f, readBack["offset"])
        assertEquals("1", readBack["mode"])
    }
}
