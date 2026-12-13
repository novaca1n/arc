package com.novacain.arc.core.store

enum class PluginCategory(val wire: String) {
    MOTION("motion"),
    VISUAL("visual"),
    SYSTEM("system"),
    CLOCKS("clocks"),
    TOOLS("tools"),
    THEMES("themes");

    companion object {
        fun parse(raw: String): PluginCategory =
            entries.firstOrNull { it.wire == raw.trim().lowercase() }
                ?: throw IllegalArgumentException(
                    "Unsupported plugin category '$raw' (expected one of ${entries.joinToString { it.wire }})",
                )
    }
}

data class RepoPluginEntry(
    val id: String,
    val name: String,
    val description: String,
    val author: String,
    val category: PluginCategory,
    val version: String,
    val versionCode: Int,
    val apiVersion: Int,
    val targets: List<String>,
    val allowSystemServer: Boolean,
    val hasScript: Boolean,
    val hasDex: Boolean,
    val sha256: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val signingPublicKey: String? = null,
    val changelog: String? = null,
)

data class RepoIndex(
    val schemaVersion: Int,
    val repoId: String,
    val name: String,
    val description: String,
    val signingPublicKey: String? = null,
    val plugins: List<RepoPluginEntry>,
)

data class RepoSource(
    val id: String,
    val name: String,
    val indexUrl: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val isOfficialVerified: Boolean = false,
)

data class CachedRepoIndex(
    val sourceId: String,
    val fetchedAtMs: Long,
    val index: RepoIndex,
)

data class RestartPlan(
    val hostPackagesToRestart: List<String>,
    val requiresDeviceReboot: Boolean,
)
