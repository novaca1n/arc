package com.novacain.arc.update

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

interface PluginUpdateStore {
    var lastCheckMs: Long
    var cachedUpdates: List<AvailablePluginUpdate>
}

class SharedPrefsPluginUpdateStore(
    private val prefs: SharedPreferences,
) : PluginUpdateStore {

    override var lastCheckMs: Long
        get() = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_MS, value).apply()
        }

    override var cachedUpdates: List<AvailablePluginUpdate>
        get() {
            val raw = prefs.getString(KEY_CACHED_UPDATES_JSON, null) ?: return emptyList()
            if (raw.isBlank()) return emptyList()
            return decodeUpdates(raw)
        }
        set(value) {
            prefs.edit().putString(KEY_CACHED_UPDATES_JSON, encodeUpdates(value)).apply()
        }

    private fun encodeUpdates(updates: List<AvailablePluginUpdate>): String {
        val array = JSONArray()
        for (update in updates) {
            val obj = JSONObject().apply {
                put(KEY_PLUGIN_ID, update.pluginId)
                put(KEY_NAME, update.name)
                put(KEY_INSTALLED_VERSION_CODE, update.installedVersionCode)
                put(KEY_REMOTE_VERSION_CODE, update.remoteVersionCode)
                put(KEY_REMOTE_VERSION_NAME, update.remoteVersionName)
                if (update.changelog != null) {
                    put(KEY_CHANGELOG, update.changelog)
                } else {
                    put(KEY_CHANGELOG, JSONObject.NULL)
                }
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodeUpdates(raw: String): List<AvailablePluginUpdate> = try {
        val array = JSONArray(raw)
        val result = ArrayList<AvailablePluginUpdate>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val pluginId = obj.optString(KEY_PLUGIN_ID, "")
            val name = obj.optString(KEY_NAME, "")
            val remoteVersionName = obj.optString(KEY_REMOTE_VERSION_NAME, "")
            if (pluginId.isBlank() ||
                !obj.has(KEY_INSTALLED_VERSION_CODE) ||
                !obj.has(KEY_REMOTE_VERSION_CODE)
            ) {
                continue
            }
            val changelog = if (!obj.has(KEY_CHANGELOG) || obj.isNull(KEY_CHANGELOG)) {
                null
            } else {
                obj.getString(KEY_CHANGELOG)
            }
            result += AvailablePluginUpdate(
                pluginId = pluginId,
                name = name,
                installedVersionCode = obj.getInt(KEY_INSTALLED_VERSION_CODE),
                remoteVersionCode = obj.getInt(KEY_REMOTE_VERSION_CODE),
                remoteVersionName = remoteVersionName,
                changelog = changelog,
            )
        }
        result
    } catch (_: JSONException) {
        emptyList()
    }

    companion object {
        const val PREFS_NAME = "arc_plugin_updater"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val KEY_CACHED_UPDATES_JSON = "cached_updates_json"

        private const val KEY_PLUGIN_ID = "pluginId"
        private const val KEY_NAME = "name"
        private const val KEY_INSTALLED_VERSION_CODE = "installedVersionCode"
        private const val KEY_REMOTE_VERSION_CODE = "remoteVersionCode"
        private const val KEY_REMOTE_VERSION_NAME = "remoteVersionName"
        private const val KEY_CHANGELOG = "changelog"
    }
}
