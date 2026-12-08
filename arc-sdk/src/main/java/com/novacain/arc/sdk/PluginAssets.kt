package com.novacain.arc.sdk

import java.io.InputStream

/**
 * Read-only access to files bundled inside `assets/` of the `.arc` archive.
 */
interface PluginAssets {
    fun exists(path: String): Boolean
    fun open(path: String): InputStream
    fun readBytes(path: String): ByteArray
    fun readText(path: String): String = readBytes(path).toString(Charsets.UTF_8)
    fun list(dir: String = ""): List<String>
}
