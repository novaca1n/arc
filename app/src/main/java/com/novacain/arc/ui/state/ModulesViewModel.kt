package com.novacain.arc.ui.state

import com.novacain.arc.core.store.RestartPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ModulesViewModel(
    private val gateway: ModulesGateway,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(ModulesUiState())
    val state: StateFlow<ModulesUiState> = _state.asStateFlow()

    fun refresh() {
        scope.launch {
            val list = runCatching { gateway.loadModules() }.getOrElse { emptyList() }
            _state.update { it.copy(modules = list) }
        }
    }

    fun setEnabled(pluginId: String, enabled: Boolean, onChanged: () -> Unit = {}) {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            val res = runCatching { gateway.setEnabled(pluginId, enabled) }
            val updatedList = runCatching { gateway.loadModules() }.getOrElse { _state.value.modules }
            res.fold(
                onSuccess = { plan ->
                    val mod = updatedList.firstOrNull { it.pluginId == pluginId }
                    val missingTargets = if (enabled && mod != null) {
                        runCatching {
                            gateway.findMissingScopeTargets(mod.targets, mod.trustLevel)
                        }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    val consent = if (missingTargets.isNotEmpty() && mod != null) {
                        PendingScopeConsent(
                            pluginName = mod.name,
                            targets = missingTargets,
                        )
                    } else null
                    _state.update { cur ->
                        cur.copy(
                            busy = false,
                            modules = updatedList,
                            pendingRestartPlan = mergePlan(cur.pendingRestartPlan, plan),
                            pendingScopeConsent = consent ?: cur.pendingScopeConsent,
                        )
                    }
                    onChanged()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            busy = false,
                            modules = updatedList,
                            statusMessage = err.message ?: "Failed to update plugin state",
                        )
                    }
                },
            )
        }
    }

    fun uninstall(pluginId: String, clearData: Boolean, onUninstalled: () -> Unit = {}) {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            val res = runCatching {
                gateway.uninstall(pluginId, clearPrefs = clearData, clearBlobs = clearData)
            }
            val updatedList = runCatching { gateway.loadModules() }.getOrElse { _state.value.modules }
            res.fold(
                onSuccess = { plan ->
                    _state.update { cur ->
                        cur.copy(
                            busy = false,
                            modules = updatedList,
                            pendingRestartPlan = mergePlan(cur.pendingRestartPlan, plan),
                            statusMessage = "Uninstalled $pluginId",
                        )
                    }
                    onUninstalled()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            busy = false,
                            modules = updatedList,
                            statusMessage = err.message ?: "Failed to uninstall $pluginId",
                        )
                    }
                },
            )
        }
    }

    fun resetGuard(item: InstalledModuleItem) {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            val ok = runCatching { gateway.resetGuardForTargets(item.targets) }.getOrDefault(false)
            val updatedList = runCatching { gateway.loadModules() }.getOrElse { _state.value.modules }
            _state.update {
                it.copy(
                    busy = false,
                    modules = updatedList,
                    statusMessage = if (ok) "Guard reset for ${item.name}" else "Failed to reset Guard",
                )
            }
        }
    }

    fun restartPendingHosts() {
        val hosts = _state.value.pendingRestartPlan?.hostPackagesToRestart.orEmpty()
        if (hosts.isEmpty() || _state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            val ok = runCatching { gateway.restartHosts(hosts) }.getOrDefault(false)
            _state.update {
                it.copy(
                    busy = false,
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

    private fun mergePlan(a: RestartPlan?, b: RestartPlan): RestartPlan? {
        val hosts = ((a?.hostPackagesToRestart ?: emptyList()) + b.hostPackagesToRestart).distinct().sorted()
        val reboot = (a?.requiresDeviceReboot == true) || b.requiresDeviceReboot
        return if (hosts.isEmpty() && !reboot) null else RestartPlan(hosts, reboot)
    }
}
