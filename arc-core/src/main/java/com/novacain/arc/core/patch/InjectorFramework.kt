package com.novacain.arc.core.patch

import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootShell
import com.novacain.arc.core.root.succeeded
import java.text.SimpleDateFormat
import java.util.Locale

interface InjectorFramework {
    val name: String
    suspend fun detect(): Boolean
    suspend fun isEnabled(module: String): Boolean?
    suspend fun enable(module: String): RootResult
    suspend fun disable(module: String): RootResult
    suspend fun setScope(module: String, packages: List<String>): RootResult
    suspend fun scope(module: String): List<String>?
    suspend fun logsSince(bootTime: Long): List<String>
}

enum class InjectorMode {
    VECTOR,
    LSPOSED,
    UNAVAILABLE,
}

object InjectorDetection {
    private const val MODULES = "/data/adb/modules"
    internal const val VECTOR_CLI = "$MODULES/zygisk_vector/cli"

    private val lsposedProbe = listOf("zygisk_lsposed", "riru_lsposed", "lsposed")
        .joinToString(" || ") { id ->
            val dir = "$MODULES/$id"
            "(test -f $dir/module.prop && test ! -e $dir/disable && test ! -e $dir/remove)"
        }

    suspend fun detect(run: suspend (String) -> RootResult = { RootShell.su(it) }): InjectorMode = when {
        run("test -x $VECTOR_CLI").succeeded() -> InjectorMode.VECTOR
        run(lsposedProbe).succeeded() -> InjectorMode.LSPOSED
        else -> InjectorMode.UNAVAILABLE
    }
}

fun parseScopeLines(out: String): List<String> = out.lineSequence()
    .mapNotNull { line ->
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size >= 2 && parts[1].toIntOrNull() != null) parts[0] else null
    }
    .distinct()
    .toList()

object VectorCli : InjectorFramework {
    override val name = "Vector"
    private const val CLI = InjectorDetection.VECTOR_CLI

    override suspend fun detect(): Boolean {
        val r = RootShell.su("test -x $CLI")
        return r is RootResult.Ok && r.rc == 0
    }

    override suspend fun isEnabled(module: String): Boolean? {
        val cleanMod = Patcher.validatePackageName(module)
        val r = RootShell.su("$CLI modules ls")
        if (r !is RootResult.Ok || r.rc != 0) return null
        return r.out.lineSequence()
            .firstOrNull { line ->
                line.trim().split(Regex("\\s+")).firstOrNull() == cleanMod
            }
            ?.let { it.contains("enabled") && !it.contains("disabled") }
    }

    override suspend fun enable(module: String): RootResult =
        RootShell.su("$CLI modules enable ${Patcher.shellQuote(Patcher.validatePackageName(module))}")

    override suspend fun disable(module: String): RootResult =
        RootShell.su("$CLI modules disable ${Patcher.shellQuote(Patcher.validatePackageName(module))}")

    override suspend fun setScope(module: String, packages: List<String>): RootResult {
        val cleanMod = Patcher.validatePackageName(module)
        val scope = packages.joinToString(" ") {
            val cleanPkg = Patcher.validatePackageName(it)
            val mapped = if (cleanPkg == "android") "system" else cleanPkg
            Patcher.shellQuote("$mapped/0")
        }
        return RootShell.su("$CLI scope set ${Patcher.shellQuote(cleanMod)} $scope")
    }

    override suspend fun scope(module: String): List<String>? {
        val cleanMod = Patcher.validatePackageName(module)
        val r = RootShell.su("$CLI scope ls ${Patcher.shellQuote(cleanMod)}")
        if (r !is RootResult.Ok || r.rc != 0) return null
        return parseScopeLines(r.out)
    }

    override suspend fun logsSince(bootTime: Long): List<String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
        val r = RootShell.su("cat /data/adb/lspd/log/modules_*.log 2>/dev/null | grep -F 'arc: '")
        return ((r as? RootResult.Ok)?.out ?: "").lineSequence()
            .filter { it.contains("Exception") || it.contains("Error") || it.contains("not found") }
            .filter { line ->
                runCatching {
                    fmt.parse(line.substringAfter("[ ").take(19))?.time?.let { it >= bootTime } == true
                }.getOrDefault(false)
            }
            .map { it.substringAfter("arc: ").take(90) }
            .distinct()
            .toList()
    }
}
