package com.novacain.arc.core.root

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

object RootShell {
    const val DEFAULT_TIMEOUT_MS = 15_000L
    const val MODULE_INSTALL_TIMEOUT_MS = 30_000L
    private const val TAG = "ArcRoot"
    private val fallbackSuPaths = listOf(
        "/system_ext/bin/su",
        "/sbin/su",
        "/system/bin/su",
        "/vendor/bin/su",
    )

    private val transport = RootTransport(suBinary = ::resolveSuBinary, run = ::runProcess)

    suspend fun su(cmd: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): RootResult =
        withContext(Dispatchers.IO) { transport.execute(cmd, timeoutMs) }

    internal fun resolveSuBinary(
        pathEnv: String? = System.getenv("PATH"),
        isExecutable: (String) -> Boolean = { File(it).canExecute() },
    ): String {
        if (!pathEnv.isNullOrBlank()) {
            for (dir in pathEnv.split(':')) {
                val trimmed = dir.trim()
                if (trimmed.isEmpty()) continue
                val candidate = if (trimmed.endsWith('/')) "${trimmed}su" else "$trimmed/su"
                if (isExecutable(candidate)) return candidate
            }
        }
        for (candidate in fallbackSuPaths) {
            if (isExecutable(candidate)) return candidate
        }
        return "su"
    }

    internal fun runProcess(args: List<String>, timeoutMs: Long): RootResult {
        val startedAt = System.currentTimeMillis()
        val cmdSummary = args.lastOrNull()?.lineSequence()?.firstOrNull()?.take(80).orEmpty()
        safeLogD(TAG, "start bin=${args.firstOrNull()} timeout=${timeoutMs}ms cmd=$cmdSummary")

        val process = try {
            ProcessBuilder(args).redirectErrorStream(true).start()
        } catch (t: Throwable) {
            val msg = t.message ?: t.toString()
            safeLogW(TAG, "spawn failed bin=${args.firstOrNull()} err=$msg")
            return RootResult.Fail(RootCause.NO_SU, msg)
        }

        // Close stdin immediately so su/subshells never hang waiting for interactive input or EOF.
        runCatching { process.outputStream.close() }

        val out = StringBuilder()
        val maxOutputChars = 2 * 1024 * 1024
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(out) {
                        if (out.length < maxOutputChars) {
                            out.append(line).append('\n')
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        reader.isDaemon = true
        reader.start()

        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            kill(process)
            runCatching { reader.join(300) }
            return RootResult.Fail(RootCause.COMMAND_FAILED, "Interrupted")
        } catch (_: Throwable) {
            false
        }

        if (!finished) {
            kill(process)
            runCatching { reader.join(300) }
            val elapsed = System.currentTimeMillis() - startedAt
            val text = synchronized(out) { out.toString().trim() }
            val cause = if (text.isEmpty()) RootCause.NO_ANSWER else RootCause.TIMEOUT
            safeLogW(TAG, "timeout cause=$cause elapsed=${elapsed}ms out=${text.take(160)}")
            return RootResult.Fail(cause, text)
        }

        runCatching { reader.join(1000) }
        val elapsed = System.currentTimeMillis() - startedAt
        val text = synchronized(out) { out.toString().trim() }
        val rc = try {
            process.exitValue()
        } catch (t: Throwable) {
            val msg = t.message ?: t.toString()
            safeLogW(TAG, "exitValue failed elapsed=${elapsed}ms err=$msg")
            return RootResult.Fail(RootCause.COMMAND_FAILED, msg)
        }

        return if (rc == 0) {
            safeLogD(TAG, "ok rc=0 elapsed=${elapsed}ms bytes=${text.length}")
            RootResult.Ok(rc, text)
        } else {
            val failure = classify(rc, text)
            safeLogW(TAG, "fail rc=$rc cause=${(failure as RootResult.Fail).cause} elapsed=${elapsed}ms out=${text.take(160)}")
            failure
        }
    }

    private fun classify(rc: Int, out: String): RootResult {
        val lower = out.lowercase()
        return when {
            "invalid option" in lower ||
                "unknown option" in lower ||
                "unrecognized option" in lower ||
                "unexpected argument" in lower ||
                "invalid switch" in lower ||
                "illegal option" in lower -> RootResult.Fail(RootCause.FLAG_UNSUPPORTED, out)
            "denied" in lower || "not authorized" in lower -> RootResult.Fail(RootCause.DENIED, out)
            else -> RootResult.Fail(RootCause.COMMAND_FAILED, "rc=$rc $out")
        }
    }

    private fun kill(process: Process) {
        runCatching { process.inputStream.close() }
        runCatching { process.outputStream.close() }
        runCatching { process.destroyForcibly() }
        runCatching { process.waitFor(500, TimeUnit.MILLISECONDS) }
    }

    private fun safeLogD(tag: String, msg: String) {
        runCatching { Log.d(tag, msg) }
    }

    private fun safeLogW(tag: String, msg: String) {
        runCatching { Log.w(tag, msg) }
    }
}
