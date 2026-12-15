package com.novacain.arc.backup

sealed interface TypedPrefValue {
    data class BoolVal(val value: Boolean) : TypedPrefValue
    data class IntVal(val value: Int) : TypedPrefValue
    data class LongVal(val value: Long) : TypedPrefValue
    data class FloatVal(val value: Float) : TypedPrefValue
    data class StringVal(val value: String) : TypedPrefValue
    data class StringSetVal(val value: Set<String>) : TypedPrefValue
}

data class PluginBackupEntry(
    val enabled: Boolean,
    val prefs: Map<String, TypedPrefValue>,
)

data class AppSettingsBackup(
    val autoCheckEnabled: Boolean,
)

data class BackupDocument(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAt: String,
    val appVersion: String,
    val appSettings: AppSettingsBackup,
    val plugins: Map<String, PluginBackupEntry>,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class PluginSummary(
    val pluginId: String,
    val name: String,
)

data class BackupImportPreview(
    val exportedAt: String,
    val appVersion: String,
    val matchedPlugins: List<PluginSummary>,
    val skippedPlugins: List<String>,
    val document: BackupDocument,
)

data class BackupRestoreResult(
    val restoredPluginCount: Int,
    val skippedPluginCount: Int,
)

interface BackupGateway {
    suspend fun createSnapshot(): BackupDocument
    suspend fun preview(document: BackupDocument): BackupImportPreview
    suspend fun apply(document: BackupDocument): BackupRestoreResult
}
