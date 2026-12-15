package com.novacain.arc.backup

import android.content.Context
import com.novacain.arc.BuildConfig
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.ui.state.AndroidArcServices
import com.novacain.arc.update.SharedPrefsUpdateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

class AndroidBackupGateway(
    services: AndroidArcServices,
) : BackupGateway {

    private val deContext: Context =
        services.appContext.createDeviceProtectedStorageContext()

    private val updateStore = SharedPrefsUpdateStore(
        deContext.getSharedPreferences(SharedPrefsUpdateStore.PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val repository = BackupRepository(
        pluginStorage = PluginStoreBackupStorage(services.pluginStore),
        updateStore = updateStore,
    )

    override suspend fun createSnapshot(): BackupDocument = withContext(Dispatchers.IO) {
        repository.createSnapshot(
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = Instant.now().toString(),
        )
    }

    override suspend fun preview(document: BackupDocument): BackupImportPreview =
        withContext(Dispatchers.IO) {
            repository.previewImport(document)
        }

    override suspend fun apply(document: BackupDocument): BackupRestoreResult =
        withContext(Dispatchers.IO) {
            repository.applyImport(document)
        }

    private class PluginStoreBackupStorage(
        private val pluginStore: PluginStore,
    ) : BackupPluginStorage {

        override fun listInstalled(): List<BackupPluginInfo> =
            pluginStore.listInstalled().map { record ->
                BackupPluginInfo(
                    pluginId = record.pluginId,
                    name = record.arcPackage.manifest.name,
                    enabled = record.enabled,
                )
            }

        override fun setEnabled(pluginId: String, enabled: Boolean) {
            pluginStore.setEnabled(pluginId, enabled)
        }

        override fun getPrefsJson(pluginId: String): String =
            pluginStore.getPrefsJson(pluginId)

        override fun savePrefsJson(pluginId: String, json: String) {
            pluginStore.savePrefsJson(pluginId, json)
        }
    }
}
