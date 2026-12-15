package com.novacain.arc.ui.state

import com.novacain.arc.core.store.RestartPlan
import com.novacain.arc.runtime.pkg.TrustLevel

data class InstalledModuleItem(
    val pluginId: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val targets: List<String>,
    val trustLevel: TrustLevel,
    val hasUiSchema: Boolean,
    val primaryActivityClass: String?,
    val guardTripped: Boolean = false,
    val guardSummary: String? = null,
)

data class ModulesUiState(
    val modules: List<InstalledModuleItem> = emptyList(),
    val pendingRestartPlan: RestartPlan? = null,
    val pendingScopeConsent: PendingScopeConsent? = null,
    val busy: Boolean = false,
    val statusMessage: String? = null,
)

interface ModulesGateway {
    suspend fun loadModules(): List<InstalledModuleItem>
    suspend fun setEnabled(pluginId: String, enabled: Boolean): RestartPlan
    suspend fun uninstall(pluginId: String, clearPrefs: Boolean, clearBlobs: Boolean): RestartPlan
    suspend fun resetGuardForTargets(targets: List<String>): Boolean
    suspend fun restartHosts(packages: List<String>): Boolean
    suspend fun findMissingScopeTargets(
        targets: List<String>,
        trustLevel: TrustLevel,
    ): List<ScopeTargetDisplay> = emptyList()
    suspend fun enableScopeAndRestart(targets: List<String>): Boolean = false
}
