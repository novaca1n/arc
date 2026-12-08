package com.novacain.arc.core.patch

import android.content.Context
import android.util.Log
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootShell
import com.novacain.arc.core.root.RootTransport
import com.novacain.arc.core.root.succeeded
import com.novacain.arc.runtime.guard.Guard
import com.novacain.arc.runtime.guard.SafeModeEvent
import com.novacain.arc.runtime.guard.parseSafeModeBatch
import kotlinx.coroutines.delay

data class SystemServerKillSwitchStatus(
    val active: Boolean,
    val reason: String? = null,
)

object Patcher {
    const val CORE_PKG = "com.novacain.arc"
    val BASE_TARGETS = listOf("com.android.systemui", "com.nothing.launcher", "com.android.settings")

    private const val TAG = "ArcPatcher"
    private val framework: InjectorFramework = VectorCli
    private val pkgPattern = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)*$")

    fun validatePackageName(pkg: String): String {
        require(pkgPattern.matches(pkg)) { "Invalid package name: '$pkg'" }
        return pkg
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    fun scopeForPlugins(store: PluginStore): List<String> {
        val pluginTargets = store.registeredHosts()
        return (BASE_TARGETS + pluginTargets).distinct()
    }

    suspend fun safeModeEvents(targets: List<String> = BASE_TARGETS): List<SafeModeEvent>? {
        val safeTargets = targets.filter { pkgPattern.matches(it) }
        if (safeTargets.isEmpty()) return emptyList()
        val command = safeTargets.joinToString("; ") { pkg ->
            val path = Guard.hostGuardPath(pkg)
            val qPath = shellQuote(path)
            val qBak = shellQuote("$path.bak")
            val qPkg = shellQuote(pkg)
            "printf '\n===guard:%s\n' $qPkg; if [ -e $qBak ]; then head -c 4096 $qBak || exit 1; " +
                "elif [ -e $qPath ]; then head -c 4096 $qPath || exit 1; fi"
        }
        val result = RootShell.su(command) as? RootResult.Ok ?: return null
        if (result.rc != 0) return null
        return parseSafeModeBatch(result.out, safeTargets)
    }

    suspend fun systemServerKillSwitchStatus(transport: RootTransport? = null): SystemServerKillSwitchStatus? {
        val path = Guard.systemServerKillSwitchPath()
        val reasonPath = Guard.systemServerKillSwitchReasonPath()
        val command = "printf '===status\n'; " +
            "if [ -e $path.bak ]; then head -c 256 $path.bak || exit 1; " +
            "elif [ -e $path ]; then head -c 256 $path || exit 1; fi; " +
            "printf '\n===reason\n'; " +
            "if [ -e $reasonPath.bak ]; then head -c 512 $reasonPath.bak || exit 1; " +
            "elif [ -e $reasonPath ]; then head -c 512 $reasonPath || exit 1; fi"
        val result = runRoot(command, transport) as? RootResult.Ok ?: return null
        if (result.rc != 0) return null
        return parseSystemServerKillSwitchStatus(result.out)
    }

    suspend fun clearSystemServerKillSwitch(transport: RootTransport? = null): Boolean {
        val path = Guard.systemServerKillSwitchPath()
        val reasonPath = Guard.systemServerKillSwitchReasonPath()
        val command = "rm -f $path $path.new $path.bak $reasonPath $reasonPath.new $reasonPath.bak"
        return runRoot(command, transport).succeeded()
    }

    internal fun parseSystemServerKillSwitchStatus(raw: String): SystemServerKillSwitchStatus {
        val statusMarker = "===status"
        val reasonMarker = "===reason"
        val statusIdx = raw.indexOf(statusMarker)
        val reasonIdx = raw.indexOf(reasonMarker)
        val statusText = when {
            statusIdx >= 0 && reasonIdx > statusIdx ->
                raw.substring(statusIdx + statusMarker.length, reasonIdx).trim()
            statusIdx >= 0 ->
                raw.substring(statusIdx + statusMarker.length).trim()
            else -> ""
        }
        val reasonText = if (reasonIdx >= 0) {
            raw.substring(reasonIdx + reasonMarker.length).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return SystemServerKillSwitchStatus(
            active = statusText == "disabled",
            reason = reasonText,
        )
    }

    private suspend fun runRoot(cmd: String, transport: RootTransport?): RootResult =
        if (transport != null) transport.execute(cmd, RootShell.DEFAULT_TIMEOUT_MS) else RootShell.su(cmd)

    suspend fun preflight(step: suspend (String) -> Unit): String? {
        safeLogD("preflight start")
        when (val r = RootShell.su("id -u")) {
            is RootResult.Ok -> if (r.rc != 0 || r.out.trim() != "0") return "Root access denied"
            is RootResult.Fail -> return failText(r)
        }
        step("Root granted")
        if (!framework.detect()) return "Vector CLI not found"
        step("Vector is in place")
        return null
    }

    suspend fun patch(ctx: Context, step: suspend (String) -> Unit): Boolean {
        safeLogD("patch start")
        preflight(step)?.let {
            safeLogW("patch preflight failed: $it")
            step(it)
            return false
        }
        val r = framework.enable(CORE_PKG)
        if (!r.succeeded()) {
            step("Enable failed: ${failText(r)}")
            return false
        }
        step("Module enabled in Vector")

        val scope = scopeForPlugins(PluginStore(ctx))
        val r2 = framework.setScope(CORE_PKG, scope)
        if (!r2.succeeded()) {
            step("Set scope failed: ${failText(r2)}")
            return false
        }
        step("Scope set: ${scope.joinToString(", ")}")

        if (!Alive.clear(ctx)) {
            step("Failed to clear Alive markers")
            return false
        }
        return restartTarget(ctx, "com.android.settings", clearGuard = true, step = step)
    }

    suspend fun unpatch(ctx: Context, step: suspend (String) -> Unit): Boolean {
        safeLogD("unpatch start")
        preflight(step)?.let {
            safeLogW("unpatch preflight failed: $it")
            step(it)
            return false
        }
        val r = framework.disable(CORE_PKG)
        if (!r.succeeded()) {
            step("Disable failed: ${failText(r)}")
            return false
        }
        step("Module disabled in Vector")
        if (!Alive.clear(ctx)) return false
        var complete = true
        for (pkg in listOf("com.android.settings", "com.nothing.launcher")) {
            if (!restartTarget(ctx, pkg, clearGuard = false, step = step)) complete = false
        }
        return complete
    }

    internal fun stopCommandForTarget(pkg: String): String {
        val cleanPkg = validatePackageName(pkg)
        return if (cleanPkg == "com.android.systemui") {
            "pid=$(pidof com.android.systemui); if [ -n \"\$pid\" ]; then kill \$pid; else killall com.android.systemui 2>/dev/null || true; fi"
        } else {
            "am force-stop $cleanPkg"
        }
    }

    suspend fun restartTarget(
        ctx: Context,
        pkg: String,
        clearGuard: Boolean,
        step: suspend (String) -> Unit,
    ): Boolean {
        val cleanPkg = validatePackageName(pkg)
        val stopped = RootShell.su(stopCommandForTarget(cleanPkg))
        if (!stopped.succeeded()) {
            step("Failed to stop $cleanPkg: ${failText(stopped)}")
            return false
        }
        if (clearGuard) {
            val path = Guard.hostGuardPath(cleanPkg)
            val cleared = RootShell.su(
                "rm -f ${shellQuote(path)} ${shellQuote("$path.new")} ${shellQuote("$path.bak")}",
            )
            if (!cleared.succeeded()) {
                step("Failed to clear Guard for $cleanPkg: ${failText(cleared)}")
                return false
            }
        }
        step("Restarted $cleanPkg")
        return true
    }

    suspend fun awaitProcess(
        ctx: Context,
        pkg: String,
        requestedAt: Long,
        allowStopped: Boolean = false,
    ): Boolean {
        val cleanPkg = validatePackageName(pkg)
        val qPkg = shellQuote(cleanPkg)
        val command = if (allowStopped) "pidof $qPkg || true" else "pidof $qPkg"
        repeat(25) {
            val running = RootShell.su(command)
            if (Alive.isCurrent(ctx, cleanPkg, running, requestedAt)) return true
            if (allowStopped && running is RootResult.Ok && running.out.isBlank()) return true
            delay(400)
        }
        return false
    }

    private fun failText(r: RootResult): String = when (r) {
        is RootResult.Ok -> r.out
        is RootResult.Fail -> when (r.cause) {
            RootCause.NO_SU -> "su unavailable"
            RootCause.NO_ANSWER -> "root manager did not respond"
            RootCause.TIMEOUT -> "su timed out"
            RootCause.FLAG_UNSUPPORTED -> "su flag unsupported"
            RootCause.DENIED -> "root denied"
            RootCause.COMMAND_FAILED -> r.detail.take(80)
        }
    }

    private fun safeLogD(msg: String) {
        runCatching { Log.d(TAG, msg) }
    }

    private fun safeLogW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }
}
