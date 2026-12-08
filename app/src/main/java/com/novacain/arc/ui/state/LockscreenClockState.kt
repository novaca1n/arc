package com.novacain.arc.ui.state

import android.content.Context
import android.provider.Settings
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.core.patch.Patcher
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootShell
import com.novacain.arc.faces.Clocks
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val CLOCKS_PLUGIN_ID = "dev.novacain.arc.clocks"
internal const val ANITIME_PLUGIN_ID = "dev.novacain.arc.anitime"
internal const val ANITIME_CLOCK_ID = "ARC_ANITIME"

internal object ClockSelection {
    const val KEY = "lock_screen_custom_clock_face"
    const val SYSTEM_DEFAULT = "DEFAULT"

    fun id(raw: String?): String? = raw?.let {
        runCatching { JSONObject(it).optString("clockId").takeIf(String::isNotBlank) }.getOrNull()
    }

    fun encode(id: String, timestamp: Long): String = JSONObject()
        .put("clockId", id)
        .put("metadata", JSONObject().put("appliedTimestamp", timestamp))
        .put("axes", JSONArray())
        .toString()

    fun owner(id: String?): String? = when {
        id == ANITIME_CLOCK_ID || id == "NC_ANITIME" -> ANITIME_PLUGIN_ID
        id?.startsWith(Clocks.CRD) == true || id?.startsWith("NC_") == true -> CLOCKS_PLUGIN_ID
        else -> null
    }

    fun isClockPlugin(pluginId: String): Boolean =
        pluginId == CLOCKS_PLUGIN_ID || pluginId == ANITIME_PLUGIN_ID

    fun canSelect(pluginId: String, id: String): Boolean = when (pluginId) {
        CLOCKS_PLUGIN_ID -> Clocks.isOurs(id)
        ANITIME_PLUGIN_ID -> id == ANITIME_CLOCK_ID
        else -> false
    }

    fun reconcile(id: String?, savedStyle: String?, crdEnabled: Boolean, aniEnabled: Boolean): String? =
        when (owner(id)) {
            ANITIME_PLUGIN_ID -> when {
                !aniEnabled -> SYSTEM_DEFAULT
                id == "NC_ANITIME" -> ANITIME_CLOCK_ID
                else -> null
            }
            CLOCKS_PLUGIN_ID -> when {
                !crdEnabled -> SYSTEM_DEFAULT
                Clocks.isOurs(id) -> null
                id?.startsWith("NC_") == true ->
                    ("ARC_" + id.removePrefix("NC_")).takeIf(Clocks::isOurs)
                        ?: savedStyle?.takeIf(Clocks::isOurs)
                        ?: Clocks.DEFAULT
                else -> SYSTEM_DEFAULT
            }
            else -> null
        }

    fun retirementTarget(id: String?, pluginId: String?): String? {
        if (id?.startsWith("ARC_") != true) return null
        val owner = owner(id) ?: return null
        return SYSTEM_DEFAULT.takeIf { pluginId == null || pluginId == owner }
    }

    // Compare with the observed value so a concurrent stock picker change wins.
    fun command(expected: String?, next: String): String {
        val key = "secure $KEY"
        return "current=\$(settings --user current get $key) || exit 1; " +
            "[ \"\$current\" = ${Patcher.shellQuote(expected ?: "null")} ] || exit 1; " +
            "settings --user current put $key ${Patcher.shellQuote(next)}"
    }
}

internal class LockscreenClockState(
    private val context: Context,
    private val store: PluginStore,
) {
    private val mutex = Mutex()

    fun activeId(): String? = ClockSelection.id(read())

    private fun selectionEnabled(pluginId: String): Boolean = store.getInstalled(pluginId)?.enabled == true &&
        JSONObject(store.getPrefsJson(pluginId)).optBoolean("enabled", true)

    suspend fun reconcile() = mutate {
        val raw = read()
        val saved = JSONObject(store.getPrefsJson(CLOCKS_PLUGIN_ID)).optString("style")
        val next = ClockSelection.reconcile(
            ClockSelection.id(raw), saved, selectionEnabled(CLOCKS_PLUGIN_ID), selectionEnabled(ANITIME_PLUGIN_ID),
        )
        if (next != null) apply(raw, next)
    }

    suspend fun select(pluginId: String, id: String) = mutate {
        require(ClockSelection.canSelect(pluginId, id)) { "Unknown clock for this plugin" }
        check(selectionEnabled(pluginId)) { "Enable the clock plugin before choosing a face" }
        apply(read(), id)
    }

    suspend fun updatePrefs(pluginId: String, json: String) = mutate {
        if (!JSONObject(json).optBoolean("enabled", true)) resetIfOwned(pluginId)
        store.savePrefsJson(pluginId, json)
    }

    suspend fun <T> retire(pluginId: String? = null, action: () -> T): T = mutate {
        resetIfOwned(pluginId)
        action()
    }

    private suspend fun apply(raw: String?, id: String) {
        val next = ClockSelection.encode(id, System.currentTimeMillis())
        val result = RootShell.su(ClockSelection.command(raw, next))
        check(result is RootResult.Ok && read() == next) {
            "Could not update the lock screen clock. Check root access and try again."
        }
        ClockSelection.owner(id)?.let { store.updatePrefString(it, "style", id) }
    }

    private suspend fun resetIfOwned(pluginId: String?) {
        val raw = read()
        val target = ClockSelection.retirementTarget(ClockSelection.id(raw), pluginId) ?: return
        val next = ClockSelection.encode(target, System.currentTimeMillis())
        RootShell.su(ClockSelection.command(raw, next))
        check(ClockSelection.retirementTarget(activeId(), pluginId) == null) {
            "Could not restore the system clock. Check root access and try again."
        }
    }

    private fun read(): String? = Settings.Secure.getString(context.contentResolver, ClockSelection.KEY)

    private suspend fun <T> mutate(block: suspend () -> T): T = mutex.withLock {
        // Finish the setting/prefs update together if the user leaves the screen mid-write.
        withContext(NonCancellable) { block() }
    }
}
