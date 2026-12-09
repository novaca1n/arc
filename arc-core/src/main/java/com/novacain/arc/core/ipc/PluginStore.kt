package com.novacain.arc.core.ipc

import android.content.Context
import android.os.Bundle
import android.util.AtomicFile
import com.novacain.arc.runtime.pkg.ArcManifestParser
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.OfficialSigningKey
import com.novacain.arc.runtime.pkg.TrustPolicy
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class InstalledPluginRecord(
    val pluginId: String,
    val enabled: Boolean,
    val arcFile: File,
    val arcPackage: ArcPackage,
)

/**
 * Direct-Boot compatible (DE storage) store for `.arc` packages, enabled states,
 * plugin-scoped JSON prefs, and binary blobs.
 */
class PluginStore(
    context: Context,
    private val trustPolicy: TrustPolicy = TrustPolicy(trustedPublicKeys = listOf(OfficialSigningKey.publicKey)),
) {
    private val appContext = context.applicationContext ?: context
    private val deContext = appContext.createDeviceProtectedStorageContext()
    private val pluginsDir = File(deContext.filesDir, "arc-plugins")
    private val blobsDir = File(deContext.filesDir, "arc-blobs")
    private val statePrefs = deContext.getSharedPreferences("arc_plugin_state", Context.MODE_PRIVATE)
    private val prefsStore = deContext.getSharedPreferences("arc_plugin_prefs", Context.MODE_PRIVATE)

    fun install(pluginBytes: ByteArray): InstalledPluginRecord =
        install(pluginBytes, trustPolicy)

    fun install(pluginBytes: ByteArray, policy: TrustPolicy): InstalledPluginRecord = synchronized(storeLock) {
        val parsed = ArcPackageReader.read(pluginBytes, policy)
        val id = parsed.manifest.id
        require(PrefsAccess.isValidPluginId(id)) { "Invalid pluginId: '$id'" }
        pluginsDir.mkdirs()
        val target = packageFile(id)
        writeAtomic(target, pluginBytes)
        packageCache.remove(target.absolutePath)
        if (!statePrefs.contains(enabledKey(id))) {
            statePrefs.edit().putBoolean(enabledKey(id), true).apply()
        }
        appContext.contentResolver.notifyChange(ArcUris.arcOptionsUri(), null)
        InstalledPluginRecord(id, isEnabled(id), target, parsed)
    }

    fun uninstall(
        pluginId: String,
        clearPrefs: Boolean = false,
        clearBlobs: Boolean = false,
    ): Boolean = synchronized(storeLock) {
        require(PrefsAccess.isValidPluginId(pluginId)) { "Invalid pluginId: '$pluginId'" }
        val file = packageFile(pluginId)
        val existed = file.exists()
        if (existed && !file.delete()) {
            return@synchronized false
        }
        packageCache.remove(file.absolutePath)
        statePrefs.edit().remove(enabledKey(pluginId)).apply()
        if (clearPrefs) {
            prefsStore.edit().remove(pluginId).apply()
            appContext.contentResolver.notifyChange(ArcUris.prefsUri(pluginId), null)
        }
        if (clearBlobs) {
            val pluginBlobsDir = File(blobsDir, pluginId)
            if (pluginBlobsDir.exists()) {
                pluginBlobsDir.deleteRecursively()
            }
        }
        appContext.contentResolver.notifyChange(ArcUris.arcOptionsUri(), null)
        existed
    }

    fun isEnabled(pluginId: String): Boolean =
        statePrefs.getBoolean(enabledKey(pluginId), false)

    fun setEnabled(pluginId: String, enabled: Boolean) = synchronized(storeLock) {
        statePrefs.edit().putBoolean(enabledKey(pluginId), enabled).apply()
        appContext.contentResolver.notifyChange(ArcUris.arcOptionsUri(), null)
    }

    fun packageFile(pluginId: String): File = File(pluginsDir, "$pluginId.arc")

    fun getInstalled(pluginId: String): InstalledPluginRecord? {
        if (!PrefsAccess.isValidPluginId(pluginId)) return null
        val file = packageFile(pluginId)
        if (!file.isFile) return null
        return runCatching {
            val parsed = readCachedPackage(file)
            val id = parsed.manifest.id
            InstalledPluginRecord(id, isEnabled(id), file, parsed)
        }.getOrNull()
    }

    fun listInstalled(): List<InstalledPluginRecord> {
        val files = pluginsDir.listFiles { f -> f.isFile && f.name.endsWith(".arc") } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                val parsed = readCachedPackage(file)
                val id = parsed.manifest.id
                InstalledPluginRecord(id, isEnabled(id), file, parsed)
            }.getOrNull()
        }.sortedBy { it.pluginId }
    }

    fun accessEntry(pluginId: String): PluginAccessEntry? {
        val file = packageFile(pluginId)
        if (!file.isFile) return null
        val parsed = runCatching { readCachedPackage(file) }.getOrNull() ?: return null
        val sysTarget = parsed.manifest.targetFor(ArcManifestParser.SYSTEM_SERVER_PACKAGE)
        return PluginAccessEntry(
            pluginId = parsed.manifest.id,
            enabled = isEnabled(parsed.manifest.id),
            targetPackages = parsed.manifest.targets.map { it.packageName }.toSet(),
            allowSystemServer = sysTarget?.allowSystemServer == true,
            hasSystemServerCapability = ArcManifestParser.CAPABILITY_SYSTEM_SERVER in parsed.manifest.capabilities,
        )
    }

    fun registeredHosts(): Set<String> =
        listInstalled()
            .filter { it.enabled }
            .flatMap { it.arcPackage.manifest.targets.map { t -> t.packageName } }
            .toSet()

    fun pluginsBundleForHost(hostPackage: String): Bundle? {
        val matches = listInstalled().filter { rec ->
            if (!rec.enabled) return@filter false
            val target = rec.arcPackage.manifest.targetFor(hostPackage) ?: return@filter false
            if (hostPackage == ArcManifestParser.SYSTEM_SERVER_PACKAGE) {
                target.allowSystemServer &&
                    ArcManifestParser.CAPABILITY_SYSTEM_SERVER in rec.arcPackage.manifest.capabilities
            } else {
                true
            }
        }
        if (matches.isEmpty()) return null
        return Bundle().apply {
            putStringArrayList("pluginIds", ArrayList(matches.map { it.pluginId }))
            for (rec in matches) {
                putString("sha256:${rec.pluginId}", rec.arcPackage.archiveSha256)
            }
        }
    }

    fun arcOptionsBundleForHost(hostPackage: String): Bundle {
        val enabledPackages = listInstalled()
            .filter { it.enabled }
            .map { it.arcPackage }
        val merged = mergeArcOptionsForHost(enabledPackages, hostPackage)
        return Bundle().apply {
            putString("json", encodeArcOptionsJson(merged))
            for ((target, opts) in merged) {
                val targetBundle = Bundle()
                for ((k, v) in opts) {
                    targetBundle.putString(k, v)
                }
                putBundle(target, targetBundle)
            }
        }
    }

    fun getPrefsJson(pluginId: String): String =
        prefsStore.getString(pluginId, null) ?: "{}"

    fun savePrefsJson(pluginId: String, json: String) = synchronized(storeLock) {
        require(PrefsAccess.isValidPluginId(pluginId)) { "Invalid pluginId: '$pluginId'" }
        require(json.length <= PrefsAccess.MAX_PREFS_JSON_CHARS) { "Prefs JSON too large" }
        JSONObject(json) // validate JSON syntax
        prefsStore.edit().putString(pluginId, json).apply()
        appContext.contentResolver.notifyChange(ArcUris.prefsUri(pluginId), null)
    }

    fun editPrefsJson(pluginId: String, edit: (JSONObject) -> Unit): String = synchronized(storeLock) {
        val prefs = JSONObject(getPrefsJson(pluginId))
        edit(prefs)
        prefs.toString().also { savePrefsJson(pluginId, it) }
    }

    fun updatePrefString(pluginId: String, key: String, value: String?) = synchronized(storeLock) {
        require(PrefsAccess.isValidPluginId(pluginId) && PrefsAccess.isValidPrefKey(key)) {
            "Invalid pref target '$pluginId/$key'"
        }
        val obj = JSONObject(getPrefsJson(pluginId))
        if (value == null) obj.remove(key) else obj.put(key, value)
        val encoded = obj.toString()
        require(encoded.length <= PrefsAccess.MAX_PREFS_JSON_CHARS) { "Prefs JSON too large" }
        prefsStore.edit().putString(pluginId, encoded).apply()
        appContext.contentResolver.notifyChange(
            ArcUris.prefsUri(pluginId).buildUpon().appendPath(key).build(),
            null,
        )
    }

    fun blobFile(pluginId: String, key: String): File {
        require(PrefsAccess.isValidPluginId(pluginId) && PrefsAccess.isValidBlobKey(key))
        return File(File(blobsDir, pluginId), key)
    }

    fun saveBlob(pluginId: String, key: String, bytes: ByteArray) = synchronized(storeLock) {
        require(bytes.size <= PrefsAccess.MAX_BLOB_BYTES) { "Blob exceeds ${PrefsAccess.MAX_BLOB_BYTES} bytes" }
        val file = blobFile(pluginId, key)
        file.parentFile?.mkdirs()
        writeAtomic(file, bytes)
        appContext.contentResolver.notifyChange(ArcUris.blobUri(pluginId, key), null)
    }

    fun deleteBlob(pluginId: String, key: String): Boolean = synchronized(storeLock) {
        val file = blobFile(pluginId, key)
        val deleted = if (file.exists()) file.delete() else false
        if (deleted) {
            appContext.contentResolver.notifyChange(ArcUris.blobUri(pluginId, key), null)
        }
        deleted
    }

    private fun readCachedPackage(file: File): ArcPackage {
        val key = file.absolutePath
        val lastMod = file.lastModified()
        val len = file.length()
        val cached = packageCache[key]
        if (cached != null && cached.lastModified == lastMod && cached.length == len) {
            return cached.pkg
        }
        val parsed = ArcPackageReader.readInstalled(file)
        packageCache[key] = CachedInstalledPackage(lastMod, len, parsed)
        return parsed
    }

    private fun enabledKey(pluginId: String): String = "enabled:$pluginId"

    private fun writeAtomic(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        var out: FileOutputStream? = null
        try {
            out = atomic.startWrite()
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (t: Throwable) {
            if (out != null) atomic.failWrite(out)
            throw t
        }
    }

    private data class CachedInstalledPackage(
        val lastModified: Long,
        val length: Long,
        val pkg: ArcPackage,
    )

    companion object {
        private val storeLock = Any()
        private val packageCache = ConcurrentHashMap<String, CachedInstalledPackage>()
        fun mergeArcOptionsForHost(
            packages: List<ArcPackage>,
            hostPackage: String,
        ): Map<String, Map<String, String>> {
            val merged = LinkedHashMap<String, LinkedHashMap<String, String>>()
            for (pkg in packages.sortedBy { it.manifest.id }) {
                val script = pkg.script ?: continue
                for ((target, opts) in script.optionsForHost(hostPackage)) {
                    val bucket = merged.getOrPut(target) { LinkedHashMap() }
                    bucket.putAll(opts)
                }
            }
            return merged
        }

        fun encodeArcOptionsJson(options: Map<String, Map<String, String>>): String {
            val root = JSONObject()
            for ((target, opts) in options) {
                val inner = JSONObject()
                for ((k, v) in opts) {
                    inner.put(k, v)
                }
                root.put(target, inner)
            }
            return root.toString()
        }

        fun decodeArcOptionsJson(raw: String?): Map<String, Map<String, String>> {
            if (raw.isNullOrBlank()) return emptyMap()
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, Map<String, String>>()
            for (target in root.keys()) {
                val inner = root.optJSONObject(target) ?: continue
                val opts = LinkedHashMap<String, String>()
                for (k in inner.keys()) {
                    val v = inner.opt(k)
                    if (v != null && v != JSONObject.NULL) {
                        opts[k] = v.toString()
                    }
                }
                result[target] = opts
            }
            return result
        }
    }
}
