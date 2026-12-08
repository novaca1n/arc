package com.novacain.arc.core.store

import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.core.ipc.PrefsAccess
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.TrustPolicy
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

interface InstalledPluginBackend {
    fun install(pluginBytes: ByteArray, policy: TrustPolicy): InstalledPluginRecord
    fun getInstalled(pluginId: String): InstalledPluginRecord?
    fun listInstalled(): List<InstalledPluginRecord>
    fun setEnabled(pluginId: String, enabled: Boolean)
    fun uninstall(pluginId: String, clearPrefs: Boolean = false, clearBlobs: Boolean = false): Boolean
}

class PluginStoreBackend(private val store: PluginStore) : InstalledPluginBackend {
    override fun install(pluginBytes: ByteArray, policy: TrustPolicy): InstalledPluginRecord =
        store.install(pluginBytes, policy)

    override fun getInstalled(pluginId: String): InstalledPluginRecord? =
        store.getInstalled(pluginId)

    override fun listInstalled(): List<InstalledPluginRecord> =
        store.listInstalled()

    override fun setEnabled(pluginId: String, enabled: Boolean) {
        store.setEnabled(pluginId, enabled)
    }

    override fun uninstall(pluginId: String, clearPrefs: Boolean, clearBlobs: Boolean): Boolean =
        store.uninstall(pluginId, clearPrefs, clearBlobs)
}

/**
 * Pure-JVM file-backed [InstalledPluginBackend] for unit tests and headless tooling.
 */
class FilePluginBackend(
    private val rootDir: File,
    private val writer: AtomicFileWriter = JvmAtomicFileWriter,
    private val readPolicy: TrustPolicy = TrustPolicy(devMode = true, allowTofu = true),
) : InstalledPluginBackend {
    private val pluginsDir = File(rootDir, "arc-plugins")
    private val blobsDir = File(rootDir, "arc-blobs")
    private val prefsDir = File(rootDir, "arc-prefs")
    private val stateFile = File(rootDir, "arc-plugin-state.json")

    @Synchronized
    override fun install(pluginBytes: ByteArray, policy: TrustPolicy): InstalledPluginRecord {
        val parsed = ArcPackageReader.read(pluginBytes, policy)
        val id = parsed.manifest.id
        require(PrefsAccess.isValidPluginId(id)) { "Invalid pluginId: '$id'" }
        pluginsDir.mkdirs()
        val arcFile = File(pluginsDir, "$id.arc")
        writer.write(arcFile, pluginBytes)
        val states = readStates()
        if (id !in states) {
            states[id] = true
            writeStates(states)
        }
        return InstalledPluginRecord(id, states[id] ?: true, arcFile, parsed)
    }

    @Synchronized
    override fun getInstalled(pluginId: String): InstalledPluginRecord? {
        if (!PrefsAccess.isValidPluginId(pluginId)) return null
        val file = File(pluginsDir, "$pluginId.arc")
        if (!file.isFile) return null
        val states = readStates()
        return runCatching {
            val parsed = ArcPackageReader.readInstalled(file)
            InstalledPluginRecord(parsed.manifest.id, states[parsed.manifest.id] ?: false, file, parsed)
        }.getOrNull()
    }

    @Synchronized
    override fun listInstalled(): List<InstalledPluginRecord> {
        val files = pluginsDir.listFiles { f -> f.isFile && f.name.endsWith(".arc") } ?: return emptyList()
        val states = readStates()
        return files.mapNotNull { file ->
            runCatching {
                val parsed = ArcPackageReader.readInstalled(file)
                val id = parsed.manifest.id
                InstalledPluginRecord(id, states[id] ?: false, file, parsed)
            }.getOrNull()
        }.sortedBy { it.pluginId }
    }

    @Synchronized
    override fun setEnabled(pluginId: String, enabled: Boolean) {
        val states = readStates()
        states[pluginId] = enabled
        writeStates(states)
    }

    @Synchronized
    override fun uninstall(pluginId: String, clearPrefs: Boolean, clearBlobs: Boolean): Boolean {
        require(PrefsAccess.isValidPluginId(pluginId)) { "Invalid pluginId: '$pluginId'" }
        val file = File(pluginsDir, "$pluginId.arc")
        val existed = file.exists()
        if (existed && !file.delete()) return false
        val states = readStates()
        if (states.remove(pluginId) != null) {
            writeStates(states)
        }
        if (clearPrefs) {
            File(prefsDir, "$pluginId.json").delete()
        }
        if (clearBlobs) {
            val dir = File(blobsDir, pluginId)
            if (dir.exists()) dir.deleteRecursively()
        }
        return existed
    }

    private fun readStates(): LinkedHashMap<String, Boolean> {
        val map = LinkedHashMap<String, Boolean>()
        if (!stateFile.isFile) return map
        val raw = stateFile.readText(StandardCharsets.UTF_8)
        if (raw.isBlank()) return map
        val obj = JSONObject(raw)
        for (k in obj.keys()) {
            map[k] = obj.optBoolean(k, false)
        }
        return map
    }

    private fun writeStates(states: Map<String, Boolean>) {
        val obj = JSONObject()
        for ((k, v) in states) obj.put(k, v)
        writer.write(stateFile, obj.toString(2).toByteArray(StandardCharsets.UTF_8))
    }
}
