package com.novacain.arc.runtime.guard

import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

fun interface GuardScheduler {
    fun schedule(delayMs: Long, task: Runnable)
}

fun interface SafeModeCallback {
    fun onSafeMode(event: String)
}

/**
 * Two-level Guard for `arc`:
 * 1) Per-plugin failure isolation (`plugin_<id>`): disables a crashing plugin without killing the host or other plugins.
 * 2) Host-level failsafe (`arc_guard`): 3 crashes within 10 minutes disables all hooks for that host;
 *    45s of stable uptime resets the crash counter.
 * 3) Explicit `android` (`system_server`) kill-switch: prevents hooking system_server when tripped.
 */
class Guard(
    private val storage: GuardStorage,
    private val clock: GuardClock = SystemGuardClock,
    private val hostLimit: Int = DEFAULT_HOST_LIMIT,
    private val pluginLimit: Int = DEFAULT_PLUGIN_LIMIT,
    private val stableMs: Long = DEFAULT_STABLE_MS,
    private val crashWindowMs: Long = DEFAULT_CRASH_WINDOW_MS,
) {
    private val hostStateLock = Any()
    private val pluginStateLock = Any()

    // ---- Level 1: Per-plugin isolation ----

    fun isPluginAllowed(pluginId: String): Boolean {
        val record = readPluginRecord(pluginId) ?: return true
        return !record.disabled && record.failures < pluginLimit
    }

    fun recordPluginFailure(
        pluginId: String,
        throwable: Throwable,
        disableImmediately: Boolean = false,
    ): PluginDisableRecord {
        synchronized(pluginStateLock) {
            val prev = readPluginRecord(pluginId)
            val nextFailures = (prev?.failures ?: 0) + 1
            val disabled = disableImmediately || nextFailures >= pluginLimit || (prev?.disabled == true)
            val now = clock.currentTimeMillis()
            val summary = formatException(throwable)
            val payload = buildString {
                append(nextFailures)
                if (disabled) append(" disabled")
                append('\n').append(now).append('\n').append(summary)
            }
            storage.write(pluginKey(pluginId), payload)
            return PluginDisableRecord(pluginId, nextFailures, disabled, now, summary)
        }
    }

    fun disabledPlugins(): List<PluginDisableRecord> =
        storage.keysWithPrefix(PLUGIN_KEY_PREFIX).mapNotNull { key ->
            val pluginId = key.removePrefix(PLUGIN_KEY_PREFIX)
            readPluginRecord(pluginId)?.takeIf { it.disabled }
        }

    fun resetPlugin(pluginId: String) {
        synchronized(pluginStateLock) {
            storage.delete(pluginKey(pluginId))
        }
    }

    private fun readPluginRecord(pluginId: String): PluginDisableRecord? {
        val raw = storage.read(pluginKey(pluginId))
        if (raw.isEmpty()) return null
        val lines = raw.lines()
        val header = lines.firstOrNull()?.trim()?.split(Regex("\\s+")) ?: return null
        val count = header.firstOrNull()?.toIntOrNull()?.coerceAtLeast(0) ?: return null
        val disabled = header.getOrNull(1) == "disabled" || count >= pluginLimit
        val time = lines.getOrNull(1)?.toLongOrNull()
        val ex = lines.getOrNull(2)?.takeIf { it.isNotBlank() }
        return PluginDisableRecord(pluginId, count, disabled, time, ex)
    }

    // ---- Level 2: Host failsafe ----

    fun enterHost(
        pkg: String,
        process: String,
        scheduleStableReset: GuardScheduler? = defaultMainLooperScheduler(),
        onSafeMode: SafeModeCallback = SafeModeCallback {},
    ): Boolean {
        val initial = storage.read(HOST_GUARD_KEY)
        var crashes = 0
        var safe = false
        val newline = initial.indexOf('\n')
        val details = if (newline >= 0) initial.substring(newline) else ""
        try {
            val header = if (newline >= 0) initial.substring(0, newline) else initial
            val fields = header.split(Regex("\\s+"))
            crashes = fields.getOrNull(0)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            safe = fields.getOrNull(1) == "safe"
        } catch (_: Throwable) {
        }

        val primary = pkg == process
        val now = clock.currentTimeMillis()
        val bootWallTime = now - clock.elapsedRealtimeMillis()
        if (!safe && !isRecentCrash(details, now, bootWallTime)) {
            crashes = 0
        }

        if (safe || crashes >= hostLimit) {
            val event = "$crashes safe$details"
            if (primary) {
                if (!safe) storage.write(HOST_GUARD_KEY, event)
                onSafeMode.onSafeMode(event)
            }
            return false
        }

        if (!primary) return true

        val count = AtomicInteger(crashes)
        val crashing = AtomicBoolean(false)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                synchronized(hostStateLock) {
                    if (crashing.compareAndSet(false, true)) {
                        val current = storage.read(HOST_GUARD_KEY)
                        if (current == initial || current.isEmpty() || (count.get() == 0 && current == "0")) {
                            storage.write(
                                HOST_GUARD_KEY,
                                "${count.get() + 1}\n${clock.currentTimeMillis()}\n${formatException(throwable)}",
                            )
                        }
                    }
                }
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }

        if (crashes > 0 && scheduleStableReset != null) {
            runCatching {
                scheduleStableReset.schedule(stableMs, Runnable {
                    synchronized(hostStateLock) {
                        if (crashing.get()) return@Runnable
                        count.set(0)
                        if (storage.read(HOST_GUARD_KEY) == initial) {
                            storage.write(HOST_GUARD_KEY, "0")
                        }
                    }
                })
            }
        }
        return true
    }

    fun isRecentCrash(details: String, now: Long, bootWallTime: Long): Boolean {
        val timestampLine = details.trimStart().lineSequence().firstOrNull() ?: return false
        val crashAt = timestampLine.toLongOrNull() ?: return false
        return crashAt >= bootWallTime && crashAt <= now && (now - crashAt) <= crashWindowMs
    }

    fun resetHost() {
        synchronized(hostStateLock) {
            storage.delete(HOST_GUARD_KEY)
        }
    }

    // ---- Level 3: Explicit `android` (system_server) kill-switch ----

    fun isSystemServerAllowed(): Boolean =
        runCatching { storage.read(SYSTEM_SERVER_KILL_SWITCH_KEY) != "disabled" }
            .getOrDefault(true)

    fun tripSystemServerKillSwitch(reason: String) {
        runCatching {
            storage.write(SYSTEM_SERVER_KILL_SWITCH_KEY, "disabled")
            storage.write("${SYSTEM_SERVER_KILL_SWITCH_KEY}_reason", "${clock.currentTimeMillis()}\n${reason.take(256)}")
        }
    }

    fun clearSystemServerKillSwitch() {
        runCatching {
            storage.delete(SYSTEM_SERVER_KILL_SWITCH_KEY)
            storage.delete("${SYSTEM_SERVER_KILL_SWITCH_KEY}_reason")
        }
    }

    companion object {
        const val DEFAULT_HOST_LIMIT = 3
        const val DEFAULT_PLUGIN_LIMIT = 2
        const val DEFAULT_STABLE_MS = 45_000L
        const val DEFAULT_CRASH_WINDOW_MS = 10 * 60_000L
        const val HOST_GUARD_KEY = "arc_guard"
        const val SYSTEM_SERVER_GUARD_DIR = "/data/system/arc"
        const val SYSTEM_SERVER_KILL_SWITCH_KEY = "arc_system_server_kill_switch"
        const val PLUGIN_KEY_PREFIX = "plugin_"

        fun hostGuardPath(pkg: String, userId: Int = currentUserId()): String =
            "/data/user_de/$userId/$pkg/files/$HOST_GUARD_KEY"

        fun hostGuardDir(pkg: String, userId: Int = currentUserId()): File =
            File("/data/user_de/$userId/$pkg/files")

        private fun currentUserId(): Int = runCatching {
            val uid = android.os.Process.myUid()
            if (uid >= 0) uid / 100_000 else 0
        }.getOrDefault(0)

        fun systemServerKillSwitchPath(): String = "$SYSTEM_SERVER_GUARD_DIR/$SYSTEM_SERVER_KILL_SWITCH_KEY"

        fun systemServerKillSwitchReasonPath(): String = "$SYSTEM_SERVER_GUARD_DIR/${SYSTEM_SERVER_KILL_SWITCH_KEY}_reason"

        fun forHostPackage(pkg: String): Guard =
            Guard(AtomicFileGuardStorage(hostGuardDir(pkg)))

        fun forSystemServer(): Guard =
            Guard(AtomicFileGuardStorage(File(SYSTEM_SERVER_GUARD_DIR)))

        private fun pluginKey(pluginId: String): String = "$PLUGIN_KEY_PREFIX$pluginId"

        internal fun formatException(t: Throwable): String {
            val frame = t.stackTrace.firstOrNull()?.let { " at $it" } ?: ""
            return t.javaClass.name + frame
        }

        private fun defaultMainLooperScheduler(): GuardScheduler = GuardScheduler { delayMs, task ->
            Handler(Looper.getMainLooper()).postDelayed(task, delayMs)
        }
    }
}
