package com.novacain.arc.runtime.loader

import com.novacain.arc.sdk.PluginAssets
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

class ZipPluginAssets(
    private val entries: Map<String, ByteArray>,
) : PluginAssets {

    override fun exists(path: String): Boolean = normalize(path) in entries

    override fun open(path: String): InputStream = ByteArrayInputStream(readBytes(path))

    override fun readBytes(path: String): ByteArray {
        val key = normalize(path)
        return entries[key]?.copyOf()
            ?: throw FileNotFoundException("Plugin asset not found: '$path'")
    }

    override fun list(dir: String): List<String> {
        val cleaned = normalize(dir).trimEnd('/')
        val prefix = if (cleaned.isEmpty()) "" else "$cleaned/"
        return entries.keys
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .sorted()
    }

    private fun normalize(path: String): String =
        path.trim().trimStart('/')
}
