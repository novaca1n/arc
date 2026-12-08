package com.novacain.arc.runtime.guard

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

interface GuardStorage {
    fun read(key: String): String
    fun write(key: String, value: String)
    fun delete(key: String)
    fun keysWithPrefix(prefix: String): List<String>
}

class InMemoryGuardStorage : GuardStorage {
    private val map = ConcurrentHashMap<String, String>()

    override fun read(key: String): String = map[key] ?: ""

    override fun write(key: String, value: String) {
        map[key] = value
    }

    override fun delete(key: String) {
        map.remove(key)
    }

    override fun keysWithPrefix(prefix: String): List<String> =
        map.keys.filter { it.startsWith(prefix) }.sorted()
}

class AtomicFileGuardStorage(
    private val baseDir: File,
) : GuardStorage {
    override fun read(key: String): String {
        return try {
            val state = AtomicFile(fileFor(key))
            state.openRead().use { input ->
                String(input.readNBytes(4096), StandardCharsets.UTF_8).trim()
            }
        } catch (_: FileNotFoundException) {
            ""
        } catch (_: Throwable) {
            ""
        }
    }

    override fun write(key: String, value: String) {
        var state: AtomicFile? = null
        var out: FileOutputStream? = null
        try {
            val file = fileFor(key)
            file.parentFile?.mkdirs()
            state = AtomicFile(file)
            out = state.startWrite()
            out.write(value.toByteArray(StandardCharsets.UTF_8))
            state.finishWrite(out)
        } catch (_: Throwable) {
            if (state != null && out != null) {
                try {
                    state.failWrite(out)
                } catch (_: Throwable) {
                }
            }
        }
    }

    override fun delete(key: String) {
        try {
            val f = fileFor(key)
            f.delete()
            File(f.parentFile, "${f.name}.bak").delete()
            File(f.parentFile, "${f.name}.new").delete()
        } catch (_: Throwable) {
        }
    }

    override fun keysWithPrefix(prefix: String): List<String> {
        return try {
            val files = baseDir.listFiles() ?: return emptyList()
            files.asSequence()
                .filter { it.isFile && !it.name.endsWith(".bak") && !it.name.endsWith(".new") }
                .map { it.name }
                .filter { it.startsWith(prefix) }
                .sorted()
                .toList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun fileFor(key: String): File {
        val safe = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        require(safe.isNotEmpty() && safe != "." && safe != ".." && ".." !in safe) {
            "Unsafe guard key: '$key'"
        }
        return File(baseDir, safe)
    }
}
