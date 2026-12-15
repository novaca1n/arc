package com.novacain.arc.ui.state

import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.OfficialRepository
import com.novacain.arc.core.store.PluginCategory
import com.novacain.arc.core.store.PluginInstaller
import com.novacain.arc.core.store.RestartPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StoreViewModel(
    private val gateway: StoreGateway,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(StoreUiState())
    val state: StateFlow<StoreUiState> = _state.asStateFlow()

    fun loadInitial(refreshRemote: Boolean = true) {
        reloadLocalCatalog()
        if (refreshRemote) {
            refreshCatalog()
        }
    }

    fun reloadLocalCatalog() {
        val sources = gateway.listSources()
        val items = gateway.loadCatalogItems()
        val updates = gateway.findAvailableUpdates()
        val devMode = gateway.isDevMode()
        _state.update { cur ->
            cur.copy(
                sources = sources,
                catalogItems = items,
                filteredItems = filterItems(items, cur.selectedCategory, cur.searchQuery),
                updates = updates,
                devMode = devMode,
            )
        }
    }

    fun refreshCatalog() {
        if (_state.value.isRefreshing) return
        scope.launch {
            _state.update { it.copy(isRefreshing = true) }
            val refresh = runCatching { gateway.refreshAllEnabled() }
            val firstError = refresh.exceptionOrNull()?.message
                ?: refresh.getOrNull()?.values?.firstOrNull { it.isFailure }?.exceptionOrNull()?.message
            val failed = refresh.isFailure || refresh.getOrNull()?.values?.any { it.isFailure } == true
            val sources = gateway.listSources()
            val items = gateway.loadCatalogItems()
            val updates = gateway.findAvailableUpdates()
            _state.update { cur ->
                cur.copy(
                    isRefreshing = false,
                    sources = sources,
                    catalogItems = items,
                    filteredItems = filterItems(items, cur.selectedCategory, cur.searchQuery),
                    updates = updates,
                    catalogRefreshFailed = failed,
                    catalogError = if (failed) firstError ?: "Could not reach repository" else null,
                )
            }
        }
    }

    fun selectCategory(category: PluginCategory?) {
        _state.update { cur ->
            cur.copy(
                selectedCategory = category,
                filteredItems = filterItems(cur.catalogItems, category, cur.searchQuery),
            )
        }
    }

    fun setSearchQuery(query: String) {
        _state.update { cur ->
            cur.copy(
                searchQuery = query,
                filteredItems = filterItems(cur.catalogItems, cur.selectedCategory, query),
            )
        }
    }

    fun setDevMode(enabled: Boolean) {
        gateway.setDevMode(enabled)
        _state.update { it.copy(devMode = gateway.isDevMode()) }
    }

    fun inspectRepoItem(item: CatalogItem) {
        if (_state.value.installingPluginId != null || _state.value.isUpdatingAll) return
        scope.launch {
            _state.update { it.copy(installingPluginId = item.entry.id, pendingInstall = null) }
            val repo = gateway.getCachedIndex(item.repoId)
            if (repo == null) {
                _state.update {
                    it.copy(installingPluginId = null, statusMessage = "Repository index '${item.repoId}' not cached")
                }
                return@launch
            }
            val result = runCatching {
                val sourceKey = OfficialRepository.sourceKey(item.indexUrl, repo, item.entry)
                val isOfficialVerified = OfficialRepository.isOfficialVerified(item.indexUrl, repo)
                val bytes = gateway.fetchRepoPackage(repo, item.indexUrl, item)
                val inspection = gateway.inspectArchive(bytes, sourceKey, _state.value.devMode, isOfficialVerified)
                PluginInstaller.validateCatalogMatch(inspection.pluginId, inspection.versionCode, item.entry)
                PendingInstall(
                    inspection = inspection,
                    archiveBytes = bytes,
                    sourceRepoId = item.repoId,
                    sourcePublicKey = sourceKey,
                    isOfficialVerified = isOfficialVerified,
                    changelog = item.entry.changelog,
                )
            }
            _state.update { cur ->
                result.fold(
                    onSuccess = { pending ->
                        cur.copy(installingPluginId = null, pendingInstall = pending)
                    },
                    onFailure = { err ->
                        cur.copy(
                            installingPluginId = null,
                            statusMessage = err.message ?: "Failed to inspect ${item.entry.name}",
                        )
                    },
                )
            }
        }
    }

    fun inspectLocalArchive(archiveBytes: ByteArray, label: String = "local.arc") {
        if (_state.value.installingPluginId != null || _state.value.isUpdatingAll) return
        scope.launch {
            val result = runCatching {
                val inspection = gateway.inspectArchive(archiveBytes, null, _state.value.devMode)
                PendingInstall(
                    inspection = inspection,
                    archiveBytes = archiveBytes,
                    sourceRepoId = null,
                    sourcePublicKey = null,
                )
            }
            _state.update { cur ->
                result.fold(
                    onSuccess = { pending -> cur.copy(pendingInstall = pending) },
                    onFailure = { err ->
                        cur.copy(statusMessage = "Cannot open $label: ${err.message ?: "invalid .arc"}")
                    },
                )
            }
        }
    }

    fun confirmInstall(onInstalled: () -> Unit = {}) {
        if (_state.value.installingPluginId != null || _state.value.isUpdatingAll) return
        val pending = _state.value.pendingInstall ?: return
        if (pending.inspection.keyMismatch != null) return
        scope.launch {
            _state.update { it.copy(installingPluginId = pending.inspection.pluginId) }
            val result = runCatching {
                gateway.installBytes(
                    archiveBytes = pending.archiveBytes,
                    sourceRepoId = pending.sourceRepoId,
                    sourcePublicKey = pending.sourcePublicKey,
                    devMode = _state.value.devMode,
                    requireOfficialSignature = pending.isOfficialVerified,
                )
            }
            result.fold(
                onSuccess = { installed ->
                    val missingTargets = runCatching {
                        gateway.findMissingScopeTargets(
                            targets = installed.record.arcPackage.manifest.targets.map { it.packageName },
                            trustLevel = installed.trustLevel,
                        )
                    }.getOrDefault(emptyList())
                    val consent = if (missingTargets.isNotEmpty()) {
                        PendingScopeConsent(
                            pluginName = installed.record.arcPackage.manifest.name,
                            targets = missingTargets,
                        )
                    } else null
                    _state.update {
                        it.copy(
                            installingPluginId = null,
                            pendingInstall = null,
                            pendingRestartPlan = mergeRestartPlan(it.pendingRestartPlan, installed.restartPlan),
                            pendingScopeConsent = consent ?: it.pendingScopeConsent,
                            statusMessage = "Installed ${installed.record.arcPackage.manifest.name}",
                        )
                    }
                    reloadLocalCatalog()
                    onInstalled()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            installingPluginId = null,
                            statusMessage = err.message ?: "Installation failed",
                        )
                    }
                },
            )
        }
    }

    fun dismissInstallSheet() {
        if (_state.value.installingPluginId != null || _state.value.isUpdatingAll) return
        _state.update { it.copy(pendingInstall = null) }
    }

    fun updateAll(onUpdated: () -> Unit = {}) {
        updateAllAvailable(onUpdated)
    }

    fun updateAllAvailable(onUpdated: () -> Unit = {}) {
        val cur = _state.value
        if (cur.isRefreshing || cur.installingPluginId != null || cur.isUpdatingAll || cur.updates.isEmpty()) return
        scope.launch {
            _state.update {
                it.copy(
                    isRefreshing = true,
                    isUpdatingAll = true,
                    updateAllCurrent = 0,
                    updateAllTotal = cur.updates.size,
                    updateAllCurrentName = null,
                    updateReport = null,
                )
            }
            val result = runCatching {
                gateway.updateAllWithProgress(_state.value.devMode) { current, total, name ->
                    _state.update {
                        it.copy(
                            updateAllCurrent = current,
                            updateAllTotal = total,
                            updateAllCurrentName = name,
                        )
                    }
                }
            }
            result.fold(
                onSuccess = { batch ->
                    val summary = when {
                        batch.hasFailures && batch.updatedCount > 0 ->
                            "Updated ${batch.updatedCount} of ${batch.packages.size} plugins (some failed)"
                        batch.hasFailures ->
                            if (batch.packages.size == 1) "Plugin update failed" else "All ${batch.packages.size} plugin updates failed"
                        batch.updatedCount == 1 -> "Updated 1 plugin"
                        batch.updatedCount > 1 -> "Updated ${batch.updatedCount} plugins"
                        else -> "No updates applied"
                    }
                    _state.update {
                        it.copy(
                            isRefreshing = false,
                            isUpdatingAll = false,
                            updateAllCurrent = 0,
                            updateAllTotal = 0,
                            updateAllCurrentName = null,
                            pendingRestartPlan = mergeRestartPlan(it.pendingRestartPlan, batch.restartPlan),
                            updateReport = batch.takeIf { b -> b.hasFailures },
                            statusMessage = summary,
                        )
                    }
                    reloadLocalCatalog()
                    if (batch.updatedCount > 0) onUpdated()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isRefreshing = false,
                            isUpdatingAll = false,
                            updateAllCurrent = 0,
                            updateAllTotal = 0,
                            updateAllCurrentName = null,
                            statusMessage = err.message ?: "Update failed",
                        )
                    }
                },
            )
        }
    }

    fun dismissUpdateReport() {
        _state.update { it.copy(updateReport = null) }
    }

    fun setShowReposSheet(show: Boolean) {
        _state.update { it.copy(showReposSheet = show) }
    }

    fun addRepository(name: String, indexUrl: String): String? =
        runCatching { gateway.addRepository(name, indexUrl) }.fold(
            onSuccess = {
                reloadLocalCatalog()
                refreshCatalog()
                null
            },
            onFailure = { err -> err.message ?: "Invalid repository" },
        )

    fun removeRepository(id: String) {
        runCatching { gateway.removeRepository(id) }.onSuccess {
            reloadLocalCatalog()
        }.onFailure { err ->
            _state.update { it.copy(statusMessage = err.message ?: "Cannot remove repository") }
        }
    }

    fun toggleRepository(id: String, enabled: Boolean) {
        runCatching { gateway.setRepositoryEnabled(id, enabled) }.onSuccess {
            reloadLocalCatalog()
            if (enabled) refreshCatalog()
        }
    }

    fun restartPendingHosts() {
        val hosts = _state.value.pendingRestartPlan?.hostPackagesToRestart.orEmpty()
        if (hosts.isEmpty()) return
        scope.launch {
            val ok = runCatching { gateway.restartHosts(hosts) }.getOrDefault(false)
            _state.update {
                it.copy(
                    pendingRestartPlan = if (ok) null else it.pendingRestartPlan,
                    statusMessage = if (ok) "Hosts restarted" else "Failed to restart hosts",
                )
            }
        }
    }

    fun dismissRestartBanner() {
        _state.update { it.copy(pendingRestartPlan = null) }
    }

    fun confirmScopeConsent() {
        val consent = _state.value.pendingScopeConsent ?: return
        _state.update { it.copy(pendingScopeConsent = null) }
        scope.launch {
            val packages = consent.targets.map { it.packageName }
            val ok = runCatching { gateway.enableScopeAndRestart(packages) }.getOrDefault(false)
            _state.update {
                it.copy(
                    statusMessage = if (ok) {
                        "Enabled hook scope and restarted ${consent.targets.joinToString { t -> t.appLabel }}"
                    } else {
                        "Failed to update Vector hook scope"
                    },
                )
            }
        }
    }

    fun dismissScopeConsent() {
        _state.update { it.copy(pendingScopeConsent = null) }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    companion object {
        internal fun filterItems(
            items: List<CatalogItem>,
            category: PluginCategory?,
            query: String,
        ): List<CatalogItem> {
            val cleanQuery = query.trim().lowercase()
            return items.filter { item ->
                val catOk = category == null || item.entry.category == category
                val queryOk = cleanQuery.isEmpty() ||
                    item.entry.name.lowercase().contains(cleanQuery) ||
                    item.entry.description.lowercase().contains(cleanQuery) ||
                    item.entry.id.lowercase().contains(cleanQuery) ||
                    item.entry.author.lowercase().contains(cleanQuery)
                catOk && queryOk
            }
        }

        private fun mergeRestartPlan(a: RestartPlan?, b: RestartPlan): RestartPlan? {
            val hosts = ((a?.hostPackagesToRestart ?: emptyList()) + b.hostPackagesToRestart).distinct().sorted()
            val reboot = (a?.requiresDeviceReboot == true) || b.requiresDeviceReboot
            return if (hosts.isEmpty() && !reboot) null else RestartPlan(hosts, reboot)
        }
    }
}
