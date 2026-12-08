package com.novacain.arc.core.ipc

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.novacain.arc.core.patch.Alive
import com.novacain.arc.runtime.guard.parseSafeModeEvent
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.util.concurrent.Executors

/**
 * Unified plugin-scoped ContentProvider:
 * - `query(prefs/<pluginId>)` -> single-row JSON cursor
 * - `call(pluginsForHost | alive | guardSafeMode | deleteBlob | putPref)`
 * - `openFile(arc-plugin/<pluginId> | blob/<pluginId>/<key>, "r" | "w" | "wt")`
 */
class PrefsProvider : ContentProvider() {
    private val store by lazy { PluginStore(context!!) }
    private val blobWriteExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "arc-blob-write").apply { isDaemon = true }
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val cursor = MatrixCursor(arrayOf("json"))
        val caller = PrefsAccess.resolveCaller(callingPackage, Binder.getCallingUid()) ?: return cursor
        val parts = uri.pathSegments
        if (parts.size != 2 || parts[0] != "prefs") return cursor
        val pluginId = parts[1]
        val entry = store.accessEntry(pluginId)
        if (!PrefsAccess.allowsPluginPrefs(pluginId, caller, entry)) return cursor
        cursor.addRow(arrayOf(store.getPrefsJson(pluginId)))
        return cursor
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val caller = PrefsAccess.resolveCaller(callingPackage, Binder.getCallingUid()) ?: return null
        val ctx = context ?: return null
        val hosts = if (caller == PrefsAccess.CORE_PACKAGE) emptySet() else store.registeredHosts()
        if (!PrefsAccess.allowsCall(method, caller, hosts)) return null
        val effectiveHost = if (caller == PrefsAccess.CORE_PACKAGE && !arg.isNullOrBlank()) arg else caller
        return when (method) {
            PrefsAccess.METHOD_PLUGINS_FOR_HOST -> store.pluginsBundleForHost(effectiveHost)
            PrefsAccess.METHOD_ALIVE -> {
                Alive.mark(ctx, caller, Binder.getCallingPid())
                null
            }
            PrefsAccess.METHOD_GUARD_SAFE_MODE -> {
                if (arg != null && arg.length <= PrefsAccess.MAX_GUARD_CHARS) {
                    val event = parseSafeModeEvent(caller, arg)
                    if (event != null) {
                        ctx.createDeviceProtectedStorageContext()
                            .getSharedPreferences("arc_safe_mode_events", android.content.Context.MODE_PRIVATE)
                            .edit()
                            .putString(caller, arg)
                            .apply()
                    }
                }
                null
            }
            PrefsAccess.METHOD_DELETE_BLOB -> {
                val raw = arg ?: return null
                val slash = raw.indexOf('/')
                if (slash <= 0 || slash >= raw.length - 1) return null
                val pluginId = raw.substring(0, slash)
                val key = raw.substring(slash + 1)
                val entry = store.accessEntry(pluginId)
                if (!PrefsAccess.allowsPluginBlobWrite(pluginId, key, caller, entry)) {
                    throw SecurityException("Access denied to delete blob '$pluginId/$key' for '$caller'")
                }
                Bundle().apply { putBoolean("ok", store.deleteBlob(pluginId, key)) }
            }
            PrefsAccess.METHOD_PUT_PREF -> {
                val pluginId = arg ?: return null
                val key = extras?.getString("key") ?: return null
                val value = extras.getString("value")
                val entry = store.accessEntry(pluginId)
                if (!PrefsAccess.allowsPluginPrefWrite(pluginId, key, caller, entry)) {
                    throw SecurityException("Access denied to write pref '$pluginId/$key' for '$caller'")
                }
                store.updatePrefString(pluginId, key, value)
                Bundle().apply { putBoolean("ok", true) }
            }
            PrefsAccess.METHOD_ARC_OPTIONS -> store.arcOptionsBundleForHost(effectiveHost)
            else -> null
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val isRead = mode == "r"
        val isWrite = mode == "w" || mode == "wt"
        if (!isRead && !isWrite) throw SecurityException("Unsupported mode: $mode")
        val caller = PrefsAccess.resolveCaller(callingPackage, Binder.getCallingUid())
            ?: throw SecurityException("Missing callingPackage")
        val parts = uri.pathSegments
        return when {
            isRead && parts.size == 2 && parts[0] == "arc-plugin" -> {
                val pluginId = parts[1]
                val entry = store.accessEntry(pluginId)
                if (!PrefsAccess.allowsPluginPackage(pluginId, caller, entry)) {
                    throw SecurityException("Access denied to plugin '$pluginId' for '$caller'")
                }
                val file = store.packageFile(pluginId)
                if (!file.isFile) throw FileNotFoundException(pluginId)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            isRead && parts.size == 3 && parts[0] == "blob" -> {
                val pluginId = parts[1]
                val key = parts[2]
                val entry = store.accessEntry(pluginId)
                if (!PrefsAccess.allowsPluginBlob(pluginId, key, caller, entry)) {
                    throw SecurityException("Access denied to blob '$pluginId/$key' for '$caller'")
                }
                val file = store.blobFile(pluginId, key)
                if (!file.isFile) throw FileNotFoundException("$pluginId/$key")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            isWrite && parts.size == 3 && parts[0] == "blob" -> {
                val pluginId = parts[1]
                val key = parts[2]
                val entry = store.accessEntry(pluginId)
                if (!PrefsAccess.allowsPluginBlobWrite(pluginId, key, caller, entry)) {
                    throw SecurityException("Access denied to write blob '$pluginId/$key' for '$caller'")
                }
                val pipe = ParcelFileDescriptor.createPipe()
                val readFd = pipe[0]
                val writeFd = pipe[1]
                blobWriteExecutor.execute {
                    try {
                        ParcelFileDescriptor.AutoCloseInputStream(readFd).use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(16 * 1024)
                            var total = 0
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                total += read
                                if (total > PrefsAccess.MAX_BLOB_BYTES) {
                                    throw IllegalArgumentException("Blob exceeds ${PrefsAccess.MAX_BLOB_BYTES} bytes")
                                }
                                out.write(buf, 0, read)
                            }
                            store.saveBlob(pluginId, key, out.toByteArray())
                        }
                    } catch (_: Throwable) {
                        runCatching { readFd.close() }
                    }
                }
                writeFd
            }
            else -> throw SecurityException("Unknown URI or mode '$mode': $uri")
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.arc.prefs"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
