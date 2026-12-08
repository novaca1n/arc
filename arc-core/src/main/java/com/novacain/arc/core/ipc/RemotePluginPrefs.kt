package com.novacain.arc.core.ipc

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.novacain.arc.sdk.PluginPrefs
import java.util.concurrent.Executors

/**
 * Host-side [PluginPrefs] backed by [PrefsProvider] + [ContentObserver] for live hot-reload.
 * Uses [AsyncSafePrefsCache] so `android` (`system_server`) never blocks on Binder IPC
 * during early boot or key-intercept paths.
 */
class RemotePluginPrefs(
    context: Context,
    private val pluginId: String,
    private val hostPackage: String = context.packageName,
) : PluginPrefs {
    private val resolver = context.contentResolver
    private val prefsUri = ArcUris.prefsUri(pluginId)
    private val arcOptionsUri = ArcUris.arcOptionsUri()
    private val isSystemServer = hostPackage == "android"

    private val cache = AsyncSafePrefsCache(
        fetchPrefsJson = ::fetchPrefsJsonRaw,
        fetchArcOptionsJson = ::fetchArcOptionsJsonRaw,
        executor = sharedExecutor,
        asyncInit = isSystemServer,
    )

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            val segments = uri?.pathSegments.orEmpty()
            if (segments.firstOrNull() == "arc-options") {
                cache.refreshAsync(changedKey = null, notifyListeners = true)
                return
            }
            val changedKey = if (segments.size == 3 && (segments[0] == "blob" || segments[0] == "prefs")) {
                segments[2]
            } else {
                null
            }
            cache.refreshAsync(changedKey = changedKey, notifyListeners = true)
        }
    }

    init {
        runCatching {
            resolver.registerContentObserver(prefsUri, true, observer)
            resolver.registerContentObserver(
                ArcUris.BASE_URI.buildUpon().appendPath("blob").appendPath(pluginId).build(),
                true,
                observer,
            )
            resolver.registerContentObserver(arcOptionsUri, true, observer)
        }
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = cache.getBoolean(key, defaultValue)
    override fun getInt(key: String, defaultValue: Int): Int = cache.getInt(key, defaultValue)
    override fun getFloat(key: String, defaultValue: Float): Float = cache.getFloat(key, defaultValue)
    override fun getString(key: String, defaultValue: String?): String? = cache.getString(key, defaultValue)
    override fun getAll(): Map<String, Any?> = cache.getAll()
    override fun getArcOptions(): Map<String, Map<String, String>> = cache.getArcOptions()

    override fun readBlob(key: String): ByteArray? = runCatching {
        resolver.openInputStream(ArcUris.blobUri(pluginId, key))?.use { stream ->
            val data = stream.readNBytes(PrefsAccess.MAX_BLOB_BYTES + 1)
            if (data.size <= PrefsAccess.MAX_BLOB_BYTES) data else null
        }
    }.getOrNull()

    override fun putString(key: String, value: String?): Boolean = runCatching {
        if (!PrefsAccess.isValidPrefKey(key)) return false
        val extras = Bundle().apply {
            putString("key", key)
            if (value != null) putString("value", value)
        }
        val res = resolver.call(ArcUris.BASE_URI, PrefsAccess.METHOD_PUT_PREF, pluginId, extras)
        val ok = res?.getBoolean("ok", false) ?: false
        if (ok) {
            if (isSystemServer) {
                cache.refreshAsync(changedKey = key, notifyListeners = false)
            } else {
                cache.refreshNow(changedKey = key, notifyListeners = false)
            }
        }
        ok
    }.getOrDefault(false)

    override fun writeBlob(key: String, bytes: ByteArray): Boolean = runCatching {
        if (!PrefsAccess.isValidBlobKey(key) || bytes.size > PrefsAccess.MAX_BLOB_BYTES) return false
        resolver.openOutputStream(ArcUris.blobUri(pluginId, key), "wt")?.use { out ->
            out.write(bytes)
            out.flush()
            true
        } ?: false
    }.getOrDefault(false)

    override fun deleteBlob(key: String): Boolean = runCatching {
        if (!PrefsAccess.isValidBlobKey(key)) return false
        val res = resolver.call(ArcUris.BASE_URI, PrefsAccess.METHOD_DELETE_BLOB, "$pluginId/$key", null)
        res?.getBoolean("ok", false) ?: false
    }.getOrDefault(false)

    override fun registerListener(listener: (key: String?) -> Unit): AutoCloseable =
        cache.registerListener(listener)

    fun refreshAsync() {
        cache.refreshAsync(changedKey = null, notifyListeners = true)
    }

    fun close() {
        runCatching { resolver.unregisterContentObserver(observer) }
    }

    private fun fetchPrefsJsonRaw(): String? = runCatching {
        resolver.query(prefsUri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun fetchArcOptionsJsonRaw(): String? = runCatching {
        resolver.call(ArcUris.BASE_URI, PrefsAccess.METHOD_ARC_OPTIONS, hostPackage, null)
            ?.getString("json")
    }.getOrNull()

    companion object {
        private val sharedExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "arc-prefs-bg").apply { isDaemon = true }
        }
    }
}
