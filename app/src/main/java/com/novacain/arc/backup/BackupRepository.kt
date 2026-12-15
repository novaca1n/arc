package com.novacain.arc.backup

import com.novacain.arc.update.UpdateStore
import org.json.JSONArray
import org.json.JSONObject

data class BackupPluginInfo(
    val pluginId: String,
    val name: String,
    val enabled: Boolean,
)

interface BackupPluginStorage {
    fun listInstalled(): List<BackupPluginInfo>
    fun setEnabled(pluginId: String, enabled: Boolean)
    fun getPrefsJson(pluginId: String): String
    fun savePrefsJson(pluginId: String, json: String)
}

class BackupRepository(
    private val pluginStorage: BackupPluginStorage,
    private val updateStore: UpdateStore,
) {

    fun createSnapshot(appVersion: String, exportedAt: String): BackupDocument {
        val plugins = linkedMapOf<String, PluginBackupEntry>()
        for (plugin in pluginStorage.listInstalled()) {
            val prefs = parsePrefsJson(pluginStorage.getPrefsJson(plugin.pluginId))
            plugins[plugin.pluginId] = PluginBackupEntry(
                enabled = plugin.enabled,
                prefs = prefs,
            )
        }
        return BackupDocument(
            schemaVersion = BackupDocument.CURRENT_SCHEMA_VERSION,
            exportedAt = exportedAt,
            appVersion = appVersion,
            appSettings = AppSettingsBackup(
                autoCheckEnabled = updateStore.autoCheckEnabled,
            ),
            plugins = plugins,
        )
    }

    fun previewImport(document: BackupDocument): BackupImportPreview {
        val installedById = pluginStorage.listInstalled().associateBy { it.pluginId }
        val matched = mutableListOf<PluginSummary>()
        val skipped = mutableListOf<String>()

        for (pluginId in document.plugins.keys) {
            val installed = installedById[pluginId]
            if (installed != null) {
                matched.add(PluginSummary(pluginId = pluginId, name = installed.name))
            } else {
                skipped.add(pluginId)
            }
        }

        return BackupImportPreview(
            exportedAt = document.exportedAt,
            appVersion = document.appVersion,
            matchedPlugins = matched,
            skippedPlugins = skipped,
            document = document,
        )
    }

    fun applyImport(document: BackupDocument): BackupRestoreResult {
        updateStore.autoCheckEnabled = document.appSettings.autoCheckEnabled

        val installedIds = pluginStorage.listInstalled().map { it.pluginId }.toSet()
        var restoredCount = 0
        var skippedCount = 0

        for ((pluginId, entry) in document.plugins) {
            if (pluginId !in installedIds) {
                skippedCount++
                continue
            }
            pluginStorage.setEnabled(pluginId, entry.enabled)
            pluginStorage.savePrefsJson(pluginId, encodePrefsJson(entry.prefs))
            restoredCount++
        }

        return BackupRestoreResult(
            restoredPluginCount = restoredCount,
            skippedPluginCount = skippedCount,
        )
    }

    private fun parsePrefsJson(rawJson: String): Map<String, TypedPrefValue> {
        if (rawJson.isBlank()) return emptyMap()
        val obj = JSONObject(rawJson)
        val result = linkedMapOf<String, TypedPrefValue>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val rawValue = obj.opt(key) ?: continue
            if (rawValue === JSONObject.NULL) continue
            toTypedPrefValue(rawValue)?.let { result[key] = it }
        }
        return result
    }

    private fun toTypedPrefValue(rawValue: Any): TypedPrefValue? = when (rawValue) {
        is Boolean -> TypedPrefValue.BoolVal(rawValue)
        is Int -> TypedPrefValue.IntVal(rawValue)
        is Long -> TypedPrefValue.LongVal(rawValue)
        is Float -> if (rawValue.isFinite()) TypedPrefValue.FloatVal(rawValue) else null
        is Double -> {
            val asFloat = rawValue.toFloat()
            if (asFloat.isFinite()) TypedPrefValue.FloatVal(asFloat) else null
        }
        is String -> TypedPrefValue.StringVal(rawValue)
        is JSONArray -> parseStringSet(rawValue)
        else -> null
    }

    private fun parseStringSet(array: JSONArray): TypedPrefValue.StringSetVal? {
        val values = linkedSetOf<String>()
        for (i in 0 until array.length()) {
            val item = array.opt(i)
            if (item !is String) return null
            values.add(item)
        }
        return TypedPrefValue.StringSetVal(values)
    }

    private fun encodePrefsJson(prefs: Map<String, TypedPrefValue>): String {
        val obj = JSONObject()
        for ((key, pref) in prefs) {
            when (pref) {
                is TypedPrefValue.BoolVal -> obj.put(key, pref.value)
                is TypedPrefValue.IntVal -> obj.put(key, pref.value)
                is TypedPrefValue.LongVal -> obj.put(key, pref.value)
                is TypedPrefValue.FloatVal -> {
                    require(pref.value.isFinite()) { "Non-finite float value for '$key'" }
                    obj.put(key, pref.value.toDouble())
                }
                is TypedPrefValue.StringVal -> obj.put(key, pref.value)
                is TypedPrefValue.StringSetVal -> {
                    val array = JSONArray()
                    for (item in pref.value) {
                        array.put(item)
                    }
                    obj.put(key, array)
                }
            }
        }
        return obj.toString()
    }
}
