package com.novacain.arc.core.patch

import android.content.Context
import android.os.SystemClock
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.succeeded

object Alive {
    val DEFAULT_PKGS = setOf("com.android.systemui", "com.nothing.launcher")

    private fun store(ctx: Context) =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences("alive", Context.MODE_PRIVATE)

    fun mark(ctx: Context, pkg: String, pid: Int, nowMs: Long = System.currentTimeMillis()) {
        store(ctx).edit().putLong(pkg, nowMs).putInt("$pkg.pid", pid).apply()
    }

    fun isPidAliveInOutput(pid: Int, markedAt: Long, requestedAt: Long, processes: RootResult): Boolean {
        if (pid <= 0 || markedAt < requestedAt) return false
        if (!processes.succeeded() || processes !is RootResult.Ok) return false
        return processes.out.trim().split(Regex("\\s+")).any { it.toIntOrNull() == pid }
    }

    fun isCurrent(ctx: Context, pkg: String, processes: RootResult, requestedAt: Long): Boolean {
        val snapshot = store(ctx).all
        val pid = snapshot["$pkg.pid"] as? Int ?: return false
        val markedAt = snapshot[pkg] as? Long ?: return false
        return isPidAliveInOutput(pid, markedAt, requestedAt, processes)
    }

    fun clear(ctx: Context): Boolean = store(ctx).edit().clear().commit()

    fun sinceBoot(ctx: Context, pkg: String): Boolean {
        val boot = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        return store(ctx).getLong(pkg, 0L) > boot
    }
}
