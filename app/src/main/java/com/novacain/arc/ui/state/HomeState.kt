package com.novacain.arc.ui.state

import com.novacain.arc.core.patch.InjectorMode
import com.novacain.arc.core.patch.PatchOutcome
import com.novacain.arc.core.patch.SystemServerKillSwitchStatus
import com.novacain.arc.core.patch.WindowBlurModuleStatus
import com.novacain.arc.runtime.guard.SafeModeEvent

data class InstalledDiagnosticEntry(
    val pluginId: String,
    val version: String,
    val enabled: Boolean,
    val sha256: String,
)

data class HomeSnapshot(
    val deviceLine: String,
    val versionLine: String,
    val compatibilityWarning: String?,
    val patchEnabled: Boolean?,
    val hooksAlive: Boolean,
    val installedCount: Int,
    val activeCount: Int,
    val availableUpdatesCount: Int,
    val safeModeEvents: List<SafeModeEvent>,
    val systemServerKillSwitch: SystemServerKillSwitchStatus?,
    val windowBlurStatus: WindowBlurModuleStatus?,
    val installedDiagnostics: List<InstalledDiagnosticEntry>,
    val rootGranted: Boolean? = null,
    val injectorMode: InjectorMode? = null,
)

data class HomeUiState(
    val deviceLine: String = "",
    val versionLine: String = "",
    val compatibilityWarning: String? = null,
    val patchEnabled: Boolean? = null,
    val hooksAlive: Boolean = false,
    val installedCount: Int = 0,
    val activeCount: Int = 0,
    val availableUpdatesCount: Int = 0,
    val safeModeEvents: List<SafeModeEvent> = emptyList(),
    val systemServerKillSwitch: SystemServerKillSwitchStatus? = null,
    val windowBlurStatus: WindowBlurModuleStatus? = null,
    val installedDiagnostics: List<InstalledDiagnosticEntry> = emptyList(),
    val rootGranted: Boolean = false,
    val injectorMode: InjectorMode? = null,
    val busy: Boolean = false,
    val patchDialogTitle: String? = null,
    val patchLog: List<String> = emptyList(),
    val patchDialogDone: Boolean = false,
    val patchSucceeded: Boolean? = null,
    val snackbarMessage: String? = null,
)

interface HomeGateway {
    fun loadLocalSnapshot(): HomeSnapshot? = null
    suspend fun loadSnapshot(): HomeSnapshot
    suspend fun runPatch(onStep: suspend (String) -> Unit): PatchOutcome
    suspend fun runUnpatch(onStep: suspend (String) -> Unit): PatchOutcome
    suspend fun restartSystemUi(): Boolean
    suspend fun restartHosts(packages: List<String>): Boolean
    suspend fun clearSafeMode(packages: List<String>): Boolean
    suspend fun clearSystemServerKillSwitch(): Boolean
    suspend fun installOrMigrateWindowBlur(): Result<String>
}
