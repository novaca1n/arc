package com.novacain.arc.sdk

import org.json.JSONArray
import org.json.JSONObject

data class SelectOption(
    val value: String,
    val label: String,
)

sealed interface UiSchemaItem {
    val key: String
    val title: String
    val summary: String?

    data class Section(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
    ) : UiSchemaItem

    data class Toggle(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val defaultValue: Boolean = false,
    ) : UiSchemaItem

    data class Slider(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val min: Float,
        val max: Float,
        val step: Float = 1f,
        val defaultValue: Float,
    ) : UiSchemaItem

    data class Select(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val options: List<SelectOption>,
        val defaultValue: String,
    ) : UiSchemaItem

    data class Action(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val actionId: String,
    ) : UiSchemaItem
}

object UiSchemaParser {
    private val keyPattern = Regex("^[a-zA-Z0-9._-]{1,64}$")

    fun parse(array: JSONArray?): List<UiSchemaItem> {
        if (array == null) return emptyList()
        val seenKeys = HashSet<String>()
        val result = ArrayList<UiSchemaItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
                ?: throw IllegalArgumentException("uiSchema[$i] must be a JSON object")
            val item = parseItem(obj, i)
            require(seenKeys.add(item.key)) { "Duplicate uiSchema key: ${item.key}" }
            result += item
        }
        return result
    }

    private fun parseItem(obj: JSONObject, index: Int): UiSchemaItem {
        val type = obj.optString("type", "").trim()
        val key = obj.optString("key", "").trim()
        val title = obj.optString("title", "").trim()
        val summary = if (obj.has("summary") && !obj.isNull("summary")) obj.optString("summary") else null
        require(keyPattern.matches(key)) { "uiSchema[$index] invalid key: '$key'" }
        require(title.isNotEmpty()) { "uiSchema[$index] title must not be blank" }

        return when (type) {
            "section" -> UiSchemaItem.Section(key, title, summary)
            "toggle" -> UiSchemaItem.Toggle(
                key = key,
                title = title,
                summary = summary,
                defaultValue = obj.optBoolean("default", false),
            )
            "slider" -> {
                require(obj.has("min") && obj.has("max")) { "uiSchema[$index] slider requires min and max" }
                val min = obj.getDouble("min").toFloat()
                val max = obj.getDouble("max").toFloat()
                require(min.isFinite() && max.isFinite() && min < max) {
                    "uiSchema[$index] slider min ($min) must be < max ($max)"
                }
                val step = if (obj.has("step")) obj.getDouble("step").toFloat() else 1f
                require(step.isFinite() && step > 0f) { "uiSchema[$index] slider step must be > 0" }
                val def = if (obj.has("default")) obj.getDouble("default").toFloat() else min
                require(def in min..max) { "uiSchema[$index] slider default ($def) out of [$min, $max]" }
                UiSchemaItem.Slider(key, title, summary, min, max, step, def)
            }
            "select" -> {
                val optsArray = obj.optJSONArray("options")
                    ?: throw IllegalArgumentException("uiSchema[$index] select requires options")
                require(optsArray.length() > 0) { "uiSchema[$index] select options must not be empty" }
                val options = ArrayList<SelectOption>(optsArray.length())
                val values = HashSet<String>()
                for (j in 0 until optsArray.length()) {
                    val opt = optsArray.optJSONObject(j)
                        ?: throw IllegalArgumentException("uiSchema[$index].options[$j] must be an object")
                    val value = opt.optString("value", "").trim()
                    val label = opt.optString("label", "").trim()
                    require(value.isNotEmpty() && label.isNotEmpty()) {
                        "uiSchema[$index].options[$j] requires non-empty value and label"
                    }
                    require(values.add(value)) { "Duplicate option value '$value' in uiSchema[$index]" }
                    options += SelectOption(value, label)
                }
                val def = obj.optString("default", options.first().value)
                require(def in values) { "uiSchema[$index] select default '$def' not in options" }
                UiSchemaItem.Select(key, title, summary, options, def)
            }
            "action" -> {
                val actionId = obj.optString("actionId", key).trim()
                require(actionId.isNotEmpty()) { "uiSchema[$index] action requires actionId" }
                UiSchemaItem.Action(key, title, summary, actionId)
            }
            else -> throw IllegalArgumentException("uiSchema[$index] unsupported type '$type'")
        }
    }
}
