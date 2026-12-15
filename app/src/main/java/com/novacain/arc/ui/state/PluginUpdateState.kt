package com.novacain.arc.ui.state

import android.content.Context
import com.novacain.arc.update.AndroidPluginUpdateSource
import com.novacain.arc.update.AvailablePluginUpdate
import com.novacain.arc.update.PluginUpdateCheckResult
import com.novacain.arc.update.PluginUpdateRepository
import com.novacain.arc.update.SharedPrefsPluginUpdateStore
import com.novacain.arc.update.SharedPrefsUpdateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PluginUpdateUiState(
    val availableUpdates: List<AvailablePluginUpdate> = emptyList(),
    val isChecking: Boolean = false,
    val lastError: String? = null,
)

interface PluginUpdateGateway {
    fun getCachedUpdates(): List<AvailablePluginUpdate>
    fun isAutoCheckEnabled(): Boolean
    suspend fun checkInBackgroundIfDue(): PluginUpdateCheckResult
    suspend fun checkNow(): PluginUpdateCheckResult
    suspend fun reconcileInstalled(): List<AvailablePluginUpdate>
}

class AndroidPluginUpdateGateway(
    services: AndroidArcServices,
) : PluginUpdateGateway {

    private val deContext: Context =
        services.appContext.createDeviceProtectedStorageContext()

    private val updateStore = SharedPrefsUpdateStore(
        deContext.getSharedPreferences(SharedPrefsUpdateStore.PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val pluginUpdateStore = SharedPrefsPluginUpdateStore(
        deContext.getSharedPreferences(SharedPrefsPluginUpdateStore.PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val source = AndroidPluginUpdateSource(services)

    private val repository = PluginUpdateRepository(
        source = source,
        store = pluginUpdateStore,
    )

    override fun getCachedUpdates(): List<AvailablePluginUpdate> =
        repository.getCachedUpdates()

    override fun isAutoCheckEnabled(): Boolean =
        updateStore.autoCheckEnabled

    override suspend fun checkInBackgroundIfDue(): PluginUpdateCheckResult =
        withContext(Dispatchers.IO) {
            repository.checkInBackgroundIfDue(autoCheckEnabled = updateStore.autoCheckEnabled)
        }

    override suspend fun checkNow(): PluginUpdateCheckResult =
        withContext(Dispatchers.IO) {
            repository.checkNow()
        }

    override suspend fun reconcileInstalled(): List<AvailablePluginUpdate> =
        withContext(Dispatchers.IO) {
            repository.reconcileInstalled(source.installedVersionCodes())
        }
}
