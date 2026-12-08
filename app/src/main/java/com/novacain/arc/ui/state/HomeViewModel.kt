package com.novacain.arc.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(
    private val gateway: HomeGateway,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private fun applySnapshot(snapshot: HomeSnapshot, preserveRemoteIfNull: Boolean = false) {
        _state.update { current ->
            current.copy(
                deviceLine = snapshot.deviceLine,
                versionLine = snapshot.versionLine,
                compatibilityWarning = snapshot.compatibilityWarning,
                patchEnabled = if (preserveRemoteIfNull && snapshot.patchEnabled == null) current.patchEnabled else snapshot.patchEnabled,
                hooksAlive = snapshot.hooksAlive,
                installedCount = snapshot.installedCount,
                activeCount = snapshot.activeCount,
                availableUpdatesCount = snapshot.availableUpdatesCount,
                safeModeEvents = if (preserveRemoteIfNull && snapshot.safeModeEvents.isEmpty()) current.safeModeEvents else snapshot.safeModeEvents,
                systemServerKillSwitch = if (preserveRemoteIfNull && snapshot.systemServerKillSwitch == null) current.systemServerKillSwitch else snapshot.systemServerKillSwitch,
                windowBlurStatus = if (preserveRemoteIfNull && snapshot.windowBlurStatus == null) current.windowBlurStatus else snapshot.windowBlurStatus,
                installedDiagnostics = snapshot.installedDiagnostics,
            )
        }
    }

    fun refresh() {
        gateway.loadLocalSnapshot()?.let { local ->
            applySnapshot(local, preserveRemoteIfNull = true)
        }
        scope.launch {
            val snapshot = runCatching { gateway.loadSnapshot() }.getOrNull() ?: return@launch
            applySnapshot(snapshot, preserveRemoteIfNull = false)
        }
    }

    fun patch() {
        if (_state.value.busy) return
        scope.launch {
            _state.update {
                it.copy(
                    busy = true,
                    patchDialogTitle = "Patching",
                    patchLog = emptyList(),
                    patchDialogDone = false,
                    patchSucceeded = null,
                )
            }
            var ok = false
            var errorMsg: String? = null
            try {
                ok = gateway.runPatch { line ->
                    _state.update { s -> s.copy(patchLog = s.patchLog + line) }
                }
            } catch (t: Throwable) {
                errorMsg = t.message ?: t.toString()
            } finally {
                _state.update { s ->
                    s.copy(
                        busy = false,
                        patchDialogTitle = if (ok) "Patch active" else "Patch incomplete",
                        patchLog = if (errorMsg != null) s.patchLog + errorMsg else s.patchLog,
                        patchDialogDone = true,
                        patchSucceeded = ok,
                        snackbarMessage = if (!ok && errorMsg != null) errorMsg else s.snackbarMessage,
                    )
                }
            }
            refresh()
        }
    }

    fun unpatch() {
        if (_state.value.busy) return
        scope.launch {
            _state.update {
                it.copy(
                    busy = true,
                    patchDialogTitle = "Unpatching",
                    patchLog = emptyList(),
                    patchDialogDone = false,
                    patchSucceeded = null,
                )
            }
            var ok = false
            var errorMsg: String? = null
            try {
                ok = gateway.runUnpatch { line ->
                    _state.update { s -> s.copy(patchLog = s.patchLog + line) }
                }
            } catch (t: Throwable) {
                errorMsg = t.message ?: t.toString()
            } finally {
                _state.update { s ->
                    s.copy(
                        busy = false,
                        patchDialogTitle = if (ok) "Unpatched" else "Unpatch incomplete",
                        patchLog = if (errorMsg != null) s.patchLog + errorMsg else s.patchLog,
                        patchDialogDone = true,
                        patchSucceeded = ok,
                        snackbarMessage = if (!ok && errorMsg != null) errorMsg else s.snackbarMessage,
                    )
                }
            }
            refresh()
        }
    }

    fun dismissPatchDialog() {
        if (!_state.value.patchDialogDone) return
        _state.update {
            it.copy(
                patchDialogTitle = null,
                patchLog = emptyList(),
                patchDialogDone = false,
                patchSucceeded = null,
            )
        }
    }

    fun restartSystemUi() {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            var msg = "Failed to restart SystemUI"
            try {
                val ok = gateway.restartSystemUi()
                msg = if (ok) "SystemUI restarted" else "Failed to restart SystemUI"
            } catch (t: Throwable) {
                msg = t.message ?: "Failed to restart SystemUI"
            } finally {
                _state.update { it.copy(busy = false, snackbarMessage = msg) }
            }
            refresh()
        }
    }

    fun clearSafeMode() {
        val packages = _state.value.safeModeEvents.map { it.pkg }.distinct()
        if (packages.isEmpty() || _state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            var msg = "Failed to clear Guard safe mode"
            try {
                val ok = gateway.clearSafeMode(packages)
                msg = if (ok) "Guard safe mode cleared" else "Failed to clear Guard safe mode"
            } catch (t: Throwable) {
                msg = t.message ?: "Failed to clear Guard safe mode"
            } finally {
                _state.update { it.copy(busy = false, snackbarMessage = msg) }
            }
            refresh()
        }
    }

    fun clearSystemServerKillSwitch() {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            var msg = "Failed to clear kill-switch"
            try {
                val ok = gateway.clearSystemServerKillSwitch()
                msg = if (ok) "system_server kill-switch cleared (reboot to apply)" else "Failed to clear kill-switch"
            } catch (t: Throwable) {
                msg = t.message ?: "Failed to clear kill-switch"
            } finally {
                _state.update { it.copy(busy = false, snackbarMessage = msg) }
            }
            refresh()
        }
    }

    fun installOrMigrateWindowBlur() {
        if (_state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true) }
            var msg = "Window Blur install failed"
            try {
                val res = gateway.installOrMigrateWindowBlur()
                msg = res.fold(
                    onSuccess = { it },
                    onFailure = { err -> err.message ?: "Window Blur install failed" },
                )
            } catch (t: Throwable) {
                msg = t.message ?: "Window Blur install failed"
            } finally {
                _state.update { it.copy(busy = false, snackbarMessage = msg) }
            }
            refresh()
        }
    }

    fun clearSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun buildDiagnosticsReport(): String {
        val s = _state.value
        return buildString {
            appendLine("=== arc Diagnostics ===")
            appendLine("Device: ${s.deviceLine}")
            appendLine("Version: ${s.versionLine}")
            if (!s.compatibilityWarning.isNullOrBlank()) {
                appendLine("Compatibility: ${s.compatibilityWarning}")
            }
            appendLine("Patch enabled: ${s.patchEnabled ?: "unknown"}")
            appendLine("Hooks Alive: ${s.hooksAlive}")
            appendLine("Modules: ${s.activeCount} active / ${s.installedCount} installed")
            appendLine("Available updates: ${s.availableUpdatesCount}")
            appendLine()
            appendLine("--- Guard / SafeMode ---")
            if (s.safeModeEvents.isEmpty()) {
                appendLine("No host safe mode events.")
            } else {
                for (ev in s.safeModeEvents) {
                    appendLine("${ev.pkg}: crashes=${ev.crashes}, exception=${ev.exception.orEmpty()}")
                }
            }
            val ks = s.systemServerKillSwitch
            appendLine("system_server kill-switch: active=${ks?.active ?: "unknown"}, reason=${ks?.reason ?: "none"}")
            appendLine()
            appendLine("--- Window Blur ---")
            val wb = s.windowBlurStatus
            if (wb == null) {
                appendLine("Status: unavailable (no root)")
            } else {
                appendLine("blurPropEnabled=${wb.blurPropEnabled}, arcModuleInstalled=${wb.arcModuleInstalled} (${wb.arcModuleVersion ?: "-"}), legacy=${wb.legacyModuleIds}, installer=${wb.availableInstaller}")
            }
            appendLine()
            appendLine("--- Installed .arc Packages ---")
            if (s.installedDiagnostics.isEmpty()) {
                appendLine("None")
            } else {
                for (p in s.installedDiagnostics) {
                    appendLine("${p.pluginId} (${p.version}) enabled=${p.enabled} sha256=${p.sha256}")
                }
            }
        }
    }
}
