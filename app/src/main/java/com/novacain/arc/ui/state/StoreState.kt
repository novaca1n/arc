package com.novacain.arc.ui.state

import com.novacain.arc.core.store.AvailableUpdate
import com.novacain.arc.core.store.BatchUpdateResult
import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.InstallInspection
import com.novacain.arc.core.store.InstallResult
import com.novacain.arc.core.store.PluginCategory
import com.novacain.arc.core.store.RepoIndex
import com.novacain.arc.core.store.RepoSource
import com.novacain.arc.core.store.RestartPlan
import com.novacain.arc.runtime.pkg.TrustLevel

data class ScopeTargetDisplay(
    val packageName: String,
    val appLabel: String,
)

data class PendingScopeConsent(
    val pluginName: String,
    val targets: List<ScopeTargetDisplay>,
)

data class PendingInstall(
    val inspection: InstallInspection,
    val archiveBytes: ByteArray,
    val sourceRepoId: String?,
    val sourcePublicKey: String?,
    val isOfficialVerified: Boolean = false,
    val changelog: String? = null,
)

data class StoreUiState(
    val sources: List<RepoSource> = emptyList(),
    val catalogItems: List<CatalogItem> = emptyList(),
    val filteredItems: List<CatalogItem> = emptyList(),
    val updates: List<AvailableUpdate> = emptyList(),
    val selectedCategory: PluginCategory? = null,
    val searchQuery: String = "",
    val devMode: Boolean = false,
    val isRefreshing: Boolean = false,
    val isUpdatingAll: Boolean = false,
    val updateAllCurrent: Int = 0,
    val updateAllTotal: Int = 0,
    val updateAllCurrentName: String? = null,
    val catalogRefreshFailed: Boolean = false,
    val catalogError: String? = null,
    val installingPluginId: String? = null,
    val pendingInstall: PendingInstall? = null,
    val updateReport: BatchUpdateResult? = null,
    val showReposSheet: Boolean = false,
    val pendingRestartPlan: RestartPlan? = null,
    val pendingScopeConsent: PendingScopeConsent? = null,
    val statusMessage: String? = null,
)

interface StoreGateway {
    fun listSources(): List<RepoSource>
    fun getCachedIndex(repoId: String): RepoIndex?
    fun isDevMode(): Boolean
    fun setDevMode(enabled: Boolean)
    suspend fun refreshAllEnabled(): Map<String, Result<RepoIndex>>
    fun loadCatalogItems(): List<CatalogItem>
    fun findAvailableUpdates(): List<AvailableUpdate>
    suspend fun fetchRepoPackage(repo: RepoIndex, indexUrl: String, item: CatalogItem): ByteArray
    fun inspectArchive(
        archiveBytes: ByteArray,
        sourcePublicKey: String?,
        devMode: Boolean,
        requireOfficialSignature: Boolean = false,
    ): InstallInspection
    fun installBytes(
        archiveBytes: ByteArray,
        sourceRepoId: String?,
        sourcePublicKey: String?,
        devMode: Boolean,
        requireOfficialSignature: Boolean = false,
    ): InstallResult
    suspend fun updateAll(devMode: Boolean): BatchUpdateResult
    suspend fun updateAllWithProgress(
        devMode: Boolean,
        onProgress: (current: Int, total: Int, name: String) -> Unit,
    ): BatchUpdateResult = updateAll(devMode)
    fun addRepository(name: String, indexUrl: String): RepoSource
    fun removeRepository(id: String): Boolean
    fun setRepositoryEnabled(id: String, enabled: Boolean)
    suspend fun restartHosts(packages: List<String>): Boolean
    suspend fun findMissingScopeTargets(
        targets: List<String>,
        trustLevel: TrustLevel,
    ): List<ScopeTargetDisplay> = emptyList()
    suspend fun enableScopeAndRestart(targets: List<String>): Boolean = false
}
