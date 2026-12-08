package com.novacain.arc.core.ipc

data class PluginAccessEntry(
    val pluginId: String,
    val enabled: Boolean,
    val targetPackages: Set<String>,
    val allowSystemServer: Boolean = false,
    val hasSystemServerCapability: Boolean = false,
)

/**
 * Binder UID / `callingPackage` ACL for [PrefsProvider].
 * Every plugin's prefs, blobs, and `.arc` package are strictly scoped to the plugin's declared targets
 * (and the core app itself).
 */
object PrefsAccess {
    const val CORE_PACKAGE = "com.novacain.arc"
    const val MAX_GUARD_CHARS = 4096
    const val MAX_BLOB_BYTES = 4 * 1024 * 1024
    const val MAX_PREFS_JSON_CHARS = 256 * 1024

    const val METHOD_PLUGINS_FOR_HOST = "pluginsForHost"
    const val METHOD_ALIVE = "alive"
    const val METHOD_GUARD_SAFE_MODE = "guardSafeMode"
    const val METHOD_DELETE_BLOB = "deleteBlob"
    const val METHOD_PUT_PREF = "putPref"
    const val METHOD_ARC_OPTIONS = "arcOptions"

    private const val SYSTEM_UI = "com.android.systemui"
    private const val LAUNCHER = "com.nothing.launcher"
    private const val SETTINGS = "com.android.settings"
    private const val SYSTEM_SERVER = "android"
    const val SYSTEM_UID = 1000

    fun resolveCaller(callingPackage: String?, callingUid: Int): String? {
        if (!callingPackage.isNullOrBlank()) return callingPackage
        return if (callingUid == SYSTEM_UID) SYSTEM_SERVER else null
    }

    private val pluginIdPattern = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_-]+)+$")
    private val keyPattern = Regex("^[a-zA-Z0-9._-]{1,64}$")

    private val aliveCallers = setOf(SYSTEM_UI, LAUNCHER, SETTINGS, SYSTEM_SERVER)
    private val guardCallers = setOf(SYSTEM_UI, LAUNCHER, SETTINGS, SYSTEM_SERVER)

    fun isValidPluginId(pluginId: String): Boolean =
        pluginId.length in 3..128 && pluginIdPattern.matches(pluginId)

    fun isValidBlobKey(key: String): Boolean = keyPattern.matches(key)

    fun isValidPrefKey(key: String): Boolean = keyPattern.matches(key)

    fun allowsCall(
        method: String,
        caller: String?,
        registeredHosts: Set<String> = emptySet(),
    ): Boolean {
        if (caller == null) return false
        return when (method) {
            METHOD_PLUGINS_FOR_HOST,
            METHOD_DELETE_BLOB,
            METHOD_PUT_PREF,
            METHOD_ARC_OPTIONS -> caller == CORE_PACKAGE || caller in aliveCallers || caller in registeredHosts
            METHOD_ALIVE -> caller in aliveCallers || caller in registeredHosts
            METHOD_GUARD_SAFE_MODE -> caller in guardCallers || caller in registeredHosts
            else -> false
        }
    }

    fun allowsPluginPrefs(
        pluginId: String,
        caller: String?,
        entry: PluginAccessEntry?,
    ): Boolean {
        if (caller == null || !isValidPluginId(pluginId)) return false
        if (caller == CORE_PACKAGE) return true
        if (entry == null || entry.pluginId != pluginId || !entry.enabled) return false
        if (caller !in entry.targetPackages) return false
        if (caller == SYSTEM_SERVER) {
            return entry.allowSystemServer && entry.hasSystemServerCapability
        }
        return true
    }

    fun allowsPluginBlob(
        pluginId: String,
        key: String,
        caller: String?,
        entry: PluginAccessEntry?,
    ): Boolean = isValidBlobKey(key) && allowsPluginPrefs(pluginId, caller, entry)

    fun allowsPluginBlobWrite(
        pluginId: String,
        key: String,
        caller: String?,
        entry: PluginAccessEntry?,
    ): Boolean = allowsPluginBlob(pluginId, key, caller, entry)

    fun allowsPluginPrefWrite(
        pluginId: String,
        key: String,
        caller: String?,
        entry: PluginAccessEntry?,
    ): Boolean = isValidPrefKey(key) && allowsPluginPrefs(pluginId, caller, entry)

    fun allowsPluginPackage(
        pluginId: String,
        caller: String?,
        entry: PluginAccessEntry?,
    ): Boolean = allowsPluginPrefs(pluginId, caller, entry)
}
