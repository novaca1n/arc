package com.novacain.arc.core.root

/**
 * Root manager-agnostic transport (Magisk `--mount-master` with `nsenter` fallback for KSU/APatch).
 */
class RootTransport(
    private val suBinary: () -> String = { "su" },
    private val run: (List<String>, Long) -> RootResult,
) {
    @Volatile
    private var selected: Boolean? = null // true: --mount-master; false: nsenter
    private val probeLock = Any()

    fun reset() = synchronized(probeLock) {
        selected = null
    }

    fun execute(command: String, timeoutMs: Long): RootResult {
        val su = suBinary()
        val useMountMaster = selected ?: synchronized(probeLock) {
            selected ?: run {
                val direct = run(listOf(su, "--mount-master", "-c", "id -u"), timeoutMs)
                if (isRoot(direct)) {
                    selected = true
                    true
                } else if (direct is RootResult.Fail && direct.cause == RootCause.FLAG_UNSUPPORTED) {
                    val fallback = run(listOf(su, "-c", enter("id -u")), timeoutMs)
                    if (isRoot(fallback)) {
                        selected = false
                        false
                    } else {
                        return fallback.asProbeFailure()
                    }
                } else {
                    return direct.asProbeFailure()
                }
            }
        }
        val args = if (useMountMaster) {
            listOf(su, "--mount-master", "-c", command)
        } else {
            listOf(su, "-c", enter(command))
        }
        return run(args, timeoutMs).also {
            if (it is RootResult.Fail && it.cause != RootCause.COMMAND_FAILED) {
                synchronized(probeLock) { selected = null }
            }
        }
    }

    private fun isRoot(result: RootResult): Boolean =
        result is RootResult.Ok && result.rc == 0 && result.out.trim() == "0"

    private fun RootResult.asProbeFailure(): RootResult =
        if (this is RootResult.Ok) RootResult.Fail(RootCause.DENIED, "su did not return uid 0: $out") else this

    private fun enter(command: String): String = """
        if [ -x /system/bin/nsenter ]; then
          exec /system/bin/nsenter -t 1 -m -- /system/bin/sh -c ${quote(command)}
        elif [ -x /data/adb/ksu/bin/busybox ]; then
          exec /data/adb/ksu/bin/busybox nsenter -t 1 -m -- /system/bin/sh -c ${quote(command)}
        elif [ -x /data/adb/ap/bin/busybox ]; then
          exec /data/adb/ap/bin/busybox nsenter -t 1 -m -- /system/bin/sh -c ${quote(command)}
        else
          echo 'No global mount namespace transport available' >&2
          exit 125
        fi
    """.trimIndent()

    private fun quote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"
}
