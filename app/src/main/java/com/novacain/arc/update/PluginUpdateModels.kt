package com.novacain.arc.update

data class AvailablePluginUpdate(
    val pluginId: String,
    val name: String,
    val installedVersionCode: Int,
    val remoteVersionCode: Int,
    val remoteVersionName: String,
    val changelog: String?,
)

sealed interface PluginUpdateCheckResult {
    data class Success(
        val updates: List<AvailablePluginUpdate>,
        val checkedAtMs: Long,
    ) : PluginUpdateCheckResult

    data object Skipped : PluginUpdateCheckResult

    data class Error(
        val message: String,
    ) : PluginUpdateCheckResult
}
