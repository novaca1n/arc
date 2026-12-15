package com.novacain.arc.backup

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

sealed class BackupCodecException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class InvalidJson(message: String, cause: Throwable? = null) :
        BackupCodecException(message, cause)

    class UnsupportedSchemaVersion(val version: Int) :
        BackupCodecException("Unsupported backup schema version: $version")

    class FileTooLarge(val maxBytes: Int) :
        BackupCodecException("Backup exceeds maximum allowed size of $maxBytes bytes")

    class InvalidEntry(message: String) :
        BackupCodecException(message)
}

interface BackupCodec {
    fun serialize(document: BackupDocument): String
    fun deserialize(json: String): BackupDocument
    fun deserialize(input: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): BackupDocument

    companion object {
        const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
    }
}

class JsonBackupCodec : BackupCodec {

    override fun serialize(document: BackupDocument): String {
        val root = JSONObject().apply {
            put(KEY_SCHEMA_VERSION, document.schemaVersion)
            put(KEY_EXPORTED_AT, document.exportedAt)
            put(KEY_APP_VERSION, document.appVersion)
            put(
                KEY_APP_SETTINGS,
                JSONObject().put(KEY_AUTO_CHECK_ENABLED, document.appSettings.autoCheckEnabled),
            )
            put(KEY_PLUGINS, serializePlugins(document.plugins))
        }
        return root.toString(PRETTY_INDENT_SPACES)
    }

    override fun deserialize(json: String): BackupDocument {
        val byteSize = json.toByteArray(Charsets.UTF_8).size
        if (byteSize > BackupCodec.MAX_BACKUP_BYTES) {
            throw BackupCodecException.FileTooLarge(BackupCodec.MAX_BACKUP_BYTES)
        }
        return parseDocument(json)
    }

    override fun deserialize(input: InputStream, maxBytes: Int): BackupDocument {
        require(maxBytes >= 0) { "maxBytes must be non-negative" }
        val buffer = ByteArray(STREAM_CHUNK_SIZE)
        val output = ByteArrayOutputStream()
        var totalRead = 0
        while (true) {
            val bytesRead = input.read(buffer)
            if (bytesRead == -1) break
            totalRead += bytesRead
            if (totalRead > maxBytes) {
                throw BackupCodecException.FileTooLarge(maxBytes)
            }
            output.write(buffer, 0, bytesRead)
        }
        val json = output.toByteArray().toString(Charsets.UTF_8)
        return parseDocument(json)
    }

    private fun serializePlugins(plugins: Map<String, PluginBackupEntry>): JSONObject {
        val pluginsObj = JSONObject()
        for ((pluginId, entry) in plugins) {
            val prefsObj = JSONObject()
            for ((prefKey, prefValue) in entry.prefs) {
                prefsObj.put(prefKey, serializePrefValue(prefKey, prefValue))
            }
            val entryObj = JSONObject().apply {
                put(KEY_ENABLED, entry.enabled)
                put(KEY_PREFS, prefsObj)
            }
            pluginsObj.put(pluginId, entryObj)
        }
        return pluginsObj
    }

    private fun serializePrefValue(prefKey: String, prefValue: TypedPrefValue): JSONObject {
        val obj = JSONObject()
        when (prefValue) {
            is TypedPrefValue.BoolVal -> {
                obj.put(KEY_TYPE, TYPE_BOOLEAN)
                obj.put(KEY_VALUE, prefValue.value)
            }
            is TypedPrefValue.IntVal -> {
                obj.put(KEY_TYPE, TYPE_INT)
                obj.put(KEY_VALUE, prefValue.value)
            }
            is TypedPrefValue.LongVal -> {
                obj.put(KEY_TYPE, TYPE_LONG)
                obj.put(KEY_VALUE, prefValue.value)
            }
            is TypedPrefValue.FloatVal -> {
                if (!prefValue.value.isFinite()) {
                    throw BackupCodecException.InvalidEntry(
                        "Preference '$prefKey' has non-finite float value: ${prefValue.value}",
                    )
                }
                obj.put(KEY_TYPE, TYPE_FLOAT)
                obj.put(KEY_VALUE, prefValue.value.toDouble())
            }
            is TypedPrefValue.StringVal -> {
                obj.put(KEY_TYPE, TYPE_STRING)
                obj.put(KEY_VALUE, prefValue.value)
            }
            is TypedPrefValue.StringSetVal -> {
                val array = JSONArray()
                for (item in prefValue.value) {
                    array.put(item)
                }
                obj.put(KEY_TYPE, TYPE_STRING_SET)
                obj.put(KEY_VALUE, array)
            }
        }
        return obj
    }

    private fun parseDocument(json: String): BackupDocument {
        if (json.isBlank()) {
            throw BackupCodecException.InvalidJson("Backup JSON is empty")
        }
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw BackupCodecException.InvalidJson("Malformed backup JSON: ${e.message}", e)
        }

        val schemaVersion = requireInt(root, KEY_SCHEMA_VERSION, "root")
        if (schemaVersion != BackupDocument.CURRENT_SCHEMA_VERSION) {
            throw BackupCodecException.UnsupportedSchemaVersion(schemaVersion)
        }

        val exportedAt = requireNonBlankString(root, KEY_EXPORTED_AT, "root")
        val appVersion = requireString(root, KEY_APP_VERSION, "root")
        val appSettingsObj = requireObject(root, KEY_APP_SETTINGS, "root")
        val autoCheckEnabled = requireBoolean(appSettingsObj, KEY_AUTO_CHECK_ENABLED, KEY_APP_SETTINGS)
        val pluginsObj = requireObject(root, KEY_PLUGINS, "root")

        val plugins = parsePlugins(pluginsObj)

        return BackupDocument(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            appVersion = appVersion,
            appSettings = AppSettingsBackup(autoCheckEnabled = autoCheckEnabled),
            plugins = plugins,
        )
    }

    private fun parsePlugins(pluginsObj: JSONObject): Map<String, PluginBackupEntry> {
        val result = LinkedHashMap<String, PluginBackupEntry>()
        val pluginKeys = pluginsObj.keys()
        while (pluginKeys.hasNext()) {
            val pluginId = pluginKeys.next()
            if (pluginId.isBlank()) {
                throw BackupCodecException.InvalidEntry("Plugin ID must not be blank")
            }
            val entryObj = requireObject(pluginsObj, pluginId, KEY_PLUGINS)
            val context = "plugin '$pluginId'"
            val enabled = requireBoolean(entryObj, KEY_ENABLED, context)
            val prefsObj = requireObject(entryObj, KEY_PREFS, context)
            val prefs = parsePrefs(pluginId, prefsObj)
            result[pluginId] = PluginBackupEntry(enabled = enabled, prefs = prefs)
        }
        return result
    }

    private fun parsePrefs(pluginId: String, prefsObj: JSONObject): Map<String, TypedPrefValue> {
        val result = LinkedHashMap<String, TypedPrefValue>()
        val prefKeys = prefsObj.keys()
        while (prefKeys.hasNext()) {
            val prefKey = prefKeys.next()
            val context = "pref '$prefKey' in plugin '$pluginId'"
            val prefObj = requireObject(prefsObj, prefKey, "prefs of plugin '$pluginId'")
            val type = requireString(prefObj, KEY_TYPE, context)
            val rawValue = requireNonNullValue(prefObj, KEY_VALUE, context)
            result[prefKey] = parseTypedPrefValue(type, rawValue, context)
        }
        return result
    }

    private fun parseTypedPrefValue(
        type: String,
        rawValue: Any,
        context: String,
    ): TypedPrefValue = when (type) {
        TYPE_BOOLEAN -> {
            val v = rawValue as? Boolean
                ?: throw BackupCodecException.InvalidEntry("Expected boolean value for $context")
            TypedPrefValue.BoolVal(v)
        }
        TYPE_INT -> {
            val v = rawValue as? Int
                ?: throw BackupCodecException.InvalidEntry("Expected int value for $context")
            TypedPrefValue.IntVal(v)
        }
        TYPE_LONG -> {
            val v = when (rawValue) {
                is Long -> rawValue
                is Int -> rawValue.toLong()
                else -> throw BackupCodecException.InvalidEntry("Expected long value for $context")
            }
            TypedPrefValue.LongVal(v)
        }
        TYPE_FLOAT -> {
            val num = rawValue as? Number
                ?: throw BackupCodecException.InvalidEntry("Expected float value for $context")
            val asDouble = num.toDouble()
            val asFloat = asDouble.toFloat()
            if (!asDouble.isFinite() || !asFloat.isFinite()) {
                throw BackupCodecException.InvalidEntry("Non-finite float value for $context")
            }
            TypedPrefValue.FloatVal(asFloat)
        }
        TYPE_STRING -> {
            val v = rawValue as? String
                ?: throw BackupCodecException.InvalidEntry("Expected string value for $context")
            TypedPrefValue.StringVal(v)
        }
        TYPE_STRING_SET -> {
            val array = rawValue as? JSONArray
                ?: throw BackupCodecException.InvalidEntry("Expected string array for $context")
            val set = LinkedHashSet<String>(array.length())
            for (i in 0 until array.length()) {
                if (array.isNull(i)) {
                    throw BackupCodecException.InvalidEntry(
                        "Null element at index $i in string_set for $context",
                    )
                }
                val item = array.get(i) as? String
                    ?: throw BackupCodecException.InvalidEntry(
                        "Expected string element at index $i in string_set for $context",
                    )
                set.add(item)
            }
            TypedPrefValue.StringSetVal(set)
        }
        else -> throw BackupCodecException.InvalidEntry("Unsupported preference type '$type' for $context")
    }

    private fun requireNonNullValue(obj: JSONObject, key: String, context: String): Any {
        if (!obj.has(key) || obj.isNull(key)) {
            throw BackupCodecException.InvalidEntry("Missing required field '$key' in $context")
        }
        return obj.get(key)
    }

    private fun requireInt(obj: JSONObject, key: String, context: String): Int {
        val raw = requireNonNullValue(obj, key, context)
        return raw as? Int
            ?: throw BackupCodecException.InvalidEntry("Field '$key' in $context must be an integer")
    }

    private fun requireBoolean(obj: JSONObject, key: String, context: String): Boolean {
        val raw = requireNonNullValue(obj, key, context)
        return raw as? Boolean
            ?: throw BackupCodecException.InvalidEntry("Field '$key' in $context must be a boolean")
    }

    private fun requireString(obj: JSONObject, key: String, context: String): String {
        val raw = requireNonNullValue(obj, key, context)
        return raw as? String
            ?: throw BackupCodecException.InvalidEntry("Field '$key' in $context must be a string")
    }

    private fun requireNonBlankString(obj: JSONObject, key: String, context: String): String {
        val value = requireString(obj, key, context)
        if (value.isBlank()) {
            throw BackupCodecException.InvalidEntry("Field '$key' in $context must not be blank")
        }
        return value
    }

    private fun requireObject(obj: JSONObject, key: String, context: String): JSONObject {
        val raw = requireNonNullValue(obj, key, context)
        return raw as? JSONObject
            ?: throw BackupCodecException.InvalidEntry("Field '$key' in $context must be a JSON object")
    }

    private companion object {
        const val PRETTY_INDENT_SPACES = 2
        const val STREAM_CHUNK_SIZE = 8192

        const val KEY_SCHEMA_VERSION = "schemaVersion"
        const val KEY_EXPORTED_AT = "exportedAt"
        const val KEY_APP_VERSION = "appVersion"
        const val KEY_APP_SETTINGS = "appSettings"
        const val KEY_AUTO_CHECK_ENABLED = "autoCheckEnabled"
        const val KEY_PLUGINS = "plugins"
        const val KEY_ENABLED = "enabled"
        const val KEY_PREFS = "prefs"
        const val KEY_TYPE = "type"
        const val KEY_VALUE = "value"

        const val TYPE_BOOLEAN = "boolean"
        const val TYPE_INT = "int"
        const val TYPE_LONG = "long"
        const val TYPE_FLOAT = "float"
        const val TYPE_STRING = "string"
        const val TYPE_STRING_SET = "string_set"
    }
}
