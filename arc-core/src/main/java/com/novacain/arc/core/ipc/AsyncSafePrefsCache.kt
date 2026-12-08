package com.novacain.arc.core.ipc

import com.novacain.arc.sdk.MapPluginPrefs
import com.novacain.arc.sdk.PluginPrefs
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executor

/**
 * Pure-JVM fail-safe, non-blocking prefs cache.
 * Reads always return from `@Volatile` snapshots (safe empty defaults on early boot/Binder failure),
 * while refreshes run asynchronously on a background executor so callers like `InputDispatcher` never block.
 */
class AsyncSafePrefsCache(
    private val fetchPrefsJson: () -> String?,
    private val fetchArcOptionsJson: () -> String?,
    private val executor: Executor,
    asyncInit: Boolean = false,
) {
    private val isAsyncInit = asyncInit
    private val listeners = CopyOnWriteArraySet<(String?) -> Unit>()

    @Volatile
    private var snapshot: MapPluginPrefs = MapPluginPrefs()

    @Volatile
    private var arcOptionsSnapshot: Map<String, Map<String, String>> = emptyMap()

    @Volatile
    private var hasLoaded: Boolean = false

    init {
        if (asyncInit) {
            refreshAsync(changedKey = null, notifyListeners = true)
        } else {
            refreshNow(changedKey = null, notifyListeners = false)
        }
    }

    fun getBoolean(key: String, defaultValue: Boolean): Boolean = snapshot.getBoolean(key, defaultValue)
    fun getInt(key: String, defaultValue: Int): Int = snapshot.getInt(key, defaultValue)
    fun getFloat(key: String, defaultValue: Float): Float = snapshot.getFloat(key, defaultValue)
    fun getString(key: String, defaultValue: String?): String? = snapshot.getString(key, defaultValue)
    fun getAll(): Map<String, Any?> = snapshot.getAll()

    fun getArcOptions(): Map<String, Map<String, String>> {
        val current = arcOptionsSnapshot
        val copy = LinkedHashMap<String, Map<String, String>>(current.size)
        for ((target, opts) in current) {
            copy[target] = LinkedHashMap(opts)
        }
        return copy
    }

    fun registerListener(listener: (key: String?) -> Unit): AutoCloseable {
        listeners += listener
        if (isAsyncInit && hasLoaded) {
            runCatching {
                executor.execute {
                    if (listener in listeners) {
                        runCatching { listener(null) }
                    }
                }
            }
        }
        return AutoCloseable { listeners -= listener }
    }

    fun refreshAsync(changedKey: String? = null, notifyListeners: Boolean = true) {
        runCatching {
            executor.execute {
                refreshNow(changedKey = changedKey, notifyListeners = notifyListeners)
            }
        }
    }

    fun refreshNow(changedKey: String? = null, notifyListeners: Boolean = true) {
        var updated = false
        val rawPrefs = runCatching { fetchPrefsJson() }.getOrNull()
        if (rawPrefs != null) {
            val parsed = runCatching { MapPluginPrefs.fromJson(rawPrefs) }.getOrNull()
            if (parsed != null) {
                snapshot = parsed
                updated = true
            }
        }
        val rawOptions = runCatching { fetchArcOptionsJson() }.getOrNull()
        if (rawOptions != null) {
            val parsedOptions = runCatching { PluginStore.decodeArcOptionsJson(rawOptions) }.getOrNull()
            if (parsedOptions != null) {
                arcOptionsSnapshot = parsedOptions
                updated = true
            }
        }
        if (updated) {
            hasLoaded = true
        }
        if (notifyListeners && updated) {
            for (listener in listeners) {
                runCatching { listener(changedKey) }
            }
        }
    }

    fun asPluginPrefs(): PluginPrefs = object : PluginPrefs {
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            this@AsyncSafePrefsCache.getBoolean(key, defaultValue)
        override fun getInt(key: String, defaultValue: Int): Int =
            this@AsyncSafePrefsCache.getInt(key, defaultValue)
        override fun getFloat(key: String, defaultValue: Float): Float =
            this@AsyncSafePrefsCache.getFloat(key, defaultValue)
        override fun getString(key: String, defaultValue: String?): String? =
            this@AsyncSafePrefsCache.getString(key, defaultValue)
        override fun getAll(): Map<String, Any?> = this@AsyncSafePrefsCache.getAll()
        override fun readBlob(key: String): ByteArray? = null
        override fun getArcOptions(): Map<String, Map<String, String>> =
            this@AsyncSafePrefsCache.getArcOptions()
        override fun registerListener(listener: (key: String?) -> Unit): AutoCloseable =
            this@AsyncSafePrefsCache.registerListener(listener)
    }
}
