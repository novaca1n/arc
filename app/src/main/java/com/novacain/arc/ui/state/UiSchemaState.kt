package com.novacain.arc.ui.state

import com.novacain.arc.sdk.UiSchemaItem
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-JVM state mapper between [UiSchemaItem] definitions and plugin JSON prefs.
 */
object UiSchemaState {
    fun readValues(schema: List<UiSchemaItem>, rawJson: String): Map<String, Any> {
        val obj = parseObject(rawJson)
        val values = LinkedHashMap<String, Any>(schema.size)
        for (item in schema) {
            values[item.key] = when (item) {
                is UiSchemaItem.Section -> continue
                is UiSchemaItem.Toggle -> readBoolean(obj, item.key, item.defaultValue)
                is UiSchemaItem.Slider -> readFloat(obj, item.key, item.defaultValue)
                    .coerceIn(item.min, item.max)
                is UiSchemaItem.Select -> readString(obj, item.key, item.defaultValue)
                is UiSchemaItem.Action -> item.actionId
            }
        }
        return values
    }

    fun writeToggle(rawJson: String, key: String, value: Boolean): String {
        val obj = parseObject(rawJson)
        obj.put(key, value)
        return obj.toString()
    }

    fun writeSlider(rawJson: String, item: UiSchemaItem.Slider, value: Float): String {
        val snapped = snapAndClamp(value, item.min, item.max, item.step)
        val obj = parseObject(rawJson)
        if (isIntegral(item.step) && isIntegral(item.min)) {
            obj.put(keyOr(item.key), snapped.roundToInt())
        } else {
            obj.put(keyOr(item.key), snapped.toDouble())
        }
        return obj.toString()
    }

    fun writeSelect(
        rawJson: String,
        item: UiSchemaItem.Select,
        value: String,
        allowUnlisted: Boolean = false,
    ): String {
        require(allowUnlisted || item.options.any { it.value == value }) {
            "Invalid option '$value' for '${item.key}'"
        }
        val obj = parseObject(rawJson)
        val numeric = value.toIntOrNull()
        if (numeric != null && item.options.all { it.value.toIntOrNull() != null }) {
            obj.put(item.key, numeric)
        } else {
            obj.put(item.key, value)
        }
        return obj.toString()
    }

    fun writeStringPref(rawJson: String, key: String, value: String): String {
        val obj = parseObject(rawJson)
        obj.put(key, value)
        return obj.toString()
    }

    fun writeIntPref(rawJson: String, key: String, value: Int): String {
        val obj = parseObject(rawJson)
        obj.put(key, value)
        return obj.toString()
    }

    fun snapAndClamp(value: Float, min: Float, max: Float, step: Float): Float {
        val clamped = value.coerceIn(min, max)
        if (step <= 0f) return clamped
        val steps = ((clamped - min) / step).roundToInt()
        val snapped = (min + steps * step).coerceIn(min, max)
        // Avoid floating point drift like 0.65000004 or -0.0
        val rounded = (snapped * 1000f).roundToInt() / 1000f
        return if (abs(rounded) < 1e-4f) 0f else rounded
    }

    fun formatSliderValue(item: UiSchemaItem.Slider, value: Float): String {
        val snapped = snapAndClamp(value, item.min, item.max, item.step)
        val clean = if (abs(snapped) < 1e-4f) 0f else snapped
        return if (isIntegral(item.step) && isIntegral(clean)) {
            clean.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
        }
    }

    private fun isIntegral(v: Float): Boolean = abs(v - v.roundToInt()) < 1e-4f

    private fun keyOr(key: String): String = key

    private fun parseObject(rawJson: String): JSONObject =
        runCatching {
            if (rawJson.isBlank()) JSONObject() else JSONObject(rawJson)
        }.getOrElse { JSONObject() }

    private fun readBoolean(obj: JSONObject, key: String, defaultValue: Boolean): Boolean {
        if (!obj.has(key) || obj.isNull(key)) return defaultValue
        return when (val v = obj.opt(key)) {
            is Boolean -> v
            is String -> v.equals("true", ignoreCase = true)
            is Number -> v.toInt() != 0
            else -> defaultValue
        }
    }

    private fun readFloat(obj: JSONObject, key: String, defaultValue: Float): Float {
        if (!obj.has(key) || obj.isNull(key)) return defaultValue
        return when (val v = obj.opt(key)) {
            is Number -> v.toFloat()
            is String -> v.toFloatOrNull() ?: defaultValue
            else -> defaultValue
        }
    }

    private fun readString(obj: JSONObject, key: String, defaultValue: String): String {
        if (!obj.has(key) || obj.isNull(key)) return defaultValue
        return obj.opt(key)?.toString()?.takeIf { it.isNotEmpty() } ?: defaultValue
    }
}
