package com.novacain.arc.sdk

import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Plugin-scoped typed preferences and binary blob reader.
 */
interface PluginPrefs {
    fun getBoolean(key: String, defaultValue: Boolean = false): Boolean
    fun getInt(key: String, defaultValue: Int = 0): Int
    fun getFloat(key: String, defaultValue: Float = 0f): Float
    fun getString(key: String, defaultValue: String? = null): String?
    fun getAll(): Map<String, Any?>
    fun readBlob(key: String): ByteArray?
    fun putString(key: String, value: String?): Boolean = false
    fun writeBlob(key: String, bytes: ByteArray): Boolean = false
    fun deleteBlob(key: String): Boolean = false
    fun getArcOptions(): Map<String, Map<String, String>> = emptyMap()
    fun registerListener(listener: (key: String?) -> Unit): AutoCloseable
}

/**
 * Lightweight in-memory / JSON-backed [PluginPrefs] for tests and offline initialization.
 */
class MapPluginPrefs @JvmOverloads constructor(
    initial: Map<String, Any?> = emptyMap(),
    blobs: Map<String, ByteArray> = emptyMap(),
    arcOptions: Map<String, Map<String, String>> = emptyMap(),
) : PluginPrefs {
    private val values = LinkedHashMap<String, Any?>(initial)
    private val blobStore = LinkedHashMap<String, ByteArray>().apply {
        for ((k, v) in blobs) put(k, v.copyOf())
    }
    private val arcOptionsStore = LinkedHashMap<String, Map<String, String>>().apply {
        for ((target, opts) in arcOptions) put(target, LinkedHashMap(opts))
    }
    private val listeners = CopyOnWriteArraySet<(String?) -> Unit>()

    @Synchronized
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        when (val v = values[key]) {
            is Boolean -> v
            is String -> v.toBooleanStrictOrNull() ?: defaultValue
            else -> defaultValue
        }

    @Synchronized
    override fun getInt(key: String, defaultValue: Int): Int =
        when (val v = values[key]) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull() ?: defaultValue
            else -> defaultValue
        }

    @Synchronized
    override fun getFloat(key: String, defaultValue: Float): Float =
        when (val v = values[key]) {
            is Number -> v.toFloat()
            is String -> v.toFloatOrNull() ?: defaultValue
            else -> defaultValue
        }

    @Synchronized
    override fun getString(key: String, defaultValue: String?): String? =
        values[key]?.toString() ?: defaultValue

    @Synchronized
    override fun getAll(): Map<String, Any?> = LinkedHashMap(values)

    @Synchronized
    override fun readBlob(key: String): ByteArray? = blobStore[key]?.copyOf()

    override fun putString(key: String, value: String?): Boolean {
        if (!isValidKey(key)) return false
        synchronized(this) {
            if (value == null) values.remove(key) else values[key] = value
        }
        notifyListeners(key)
        return true
    }

    override fun writeBlob(key: String, bytes: ByteArray): Boolean {
        if (!isValidKey(key) || bytes.size > MAX_BLOB_BYTES) return false
        synchronized(this) {
            blobStore[key] = bytes.copyOf()
        }
        notifyListeners(key)
        return true
    }

    override fun deleteBlob(key: String): Boolean {
        if (!isValidKey(key)) return false
        val removed = synchronized(this) { blobStore.remove(key) != null }
        if (removed) notifyListeners(key)
        return removed
    }

    override fun registerListener(listener: (key: String?) -> Unit): AutoCloseable {
        listeners += listener
        return AutoCloseable { listeners -= listener }
    }

    @Synchronized
    override fun getArcOptions(): Map<String, Map<String, String>> {
        val copy = LinkedHashMap<String, Map<String, String>>(arcOptionsStore.size)
        for ((target, opts) in arcOptionsStore) {
            copy[target] = LinkedHashMap(opts)
        }
        return copy
    }

    fun updateArcOptions(newOptions: Map<String, Map<String, String>>) {
        synchronized(this) {
            arcOptionsStore.clear()
            for ((target, opts) in newOptions) {
                arcOptionsStore[target] = LinkedHashMap(opts)
            }
        }
        notifyListeners(null)
    }

    fun update(newValues: Map<String, Any?>, changedKey: String? = null) {
        synchronized(this) {
            values.clear()
            values.putAll(newValues)
        }
        notifyListeners(changedKey)
    }

    private fun notifyListeners(changedKey: String?) {
        for (listener in listeners) listener(changedKey)
    }

    companion object {
        const val MAX_BLOB_BYTES = 4 * 1024 * 1024
        private val KEY_PATTERN = Regex("^[a-zA-Z0-9._-]{1,64}$")

        private fun isValidKey(key: String): Boolean = KEY_PATTERN.matches(key)
        fun fromJson(raw: String?, blobs: Map<String, ByteArray> = emptyMap()): MapPluginPrefs {
            if (raw.isNullOrBlank()) return MapPluginPrefs(emptyMap(), blobs)
            val json = JSONObject(raw)
            val map = LinkedHashMap<String, Any?>()
            for (k in json.keys()) {
                val v = json.get(k)
                if (v != JSONObject.NULL) map[k] = v
            }
            return MapPluginPrefs(map, blobs)
        }
    }
}
