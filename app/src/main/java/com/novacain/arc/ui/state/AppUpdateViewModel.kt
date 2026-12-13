package com.novacain.arc.ui.state

import com.novacain.arc.update.UpdateCheckResult
import com.novacain.arc.update.UpdateErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class AppUpdateViewModel(
    private val gateway: AppUpdateGateway,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(
        AppUpdateUiState(
            currentVersion = gateway.currentVersion,
            autoCheckEnabled = gateway.isAutoCheckEnabled(),
            available = gateway.cachedAvailable(),
            dismissedTag = gateway.dismissedTag(),
        ),
    )
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    fun onAppStart() {
        scope.launch {
            if (cleanedUpInProcess.compareAndSet(false, true)) {
                withContext(Dispatchers.IO) {
                    runCatching { gateway.cleanupDownloads() }
                }
            }
            val cached = gateway.cachedAvailable()
            val autoEnabled = gateway.isAutoCheckEnabled()
            _state.update {
                it.copy(
                    currentVersion = gateway.currentVersion,
                    autoCheckEnabled = autoEnabled,
                    available = cached,
                    dismissedTag = gateway.dismissedTag(),
                )
            }
            if (autoEnabled) {
                when (val result = gateway.check(force = false)) {
                    is UpdateCheckResult.Available -> {
                        _state.update { it.copy(available = result.release) }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        _state.update { it.copy(available = null) }
                    }
                    is UpdateCheckResult.Skipped -> {
                        _state.update { it.copy(available = result.cached) }
                    }
                    is UpdateCheckResult.Failed -> Unit
                }
            }
        }
    }

    fun checkNow() {
        if (_state.value.checkStatus == UpdateCheckStatus.Checking) return
        scope.launch {
            _state.update { it.copy(checkStatus = UpdateCheckStatus.Checking) }
            when (val result = gateway.check(force = true)) {
                is UpdateCheckResult.Available -> {
                    _state.update {
                        it.copy(
                            available = result.release,
                            sheetVisible = true,
                            checkStatus = UpdateCheckStatus.Idle,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _state.update {
                        it.copy(
                            available = null,
                            checkStatus = UpdateCheckStatus.UpToDate,
                        )
                    }
                }
                is UpdateCheckResult.Skipped -> {
                    _state.update { it.copy(checkStatus = UpdateCheckStatus.Idle) }
                }
                is UpdateCheckResult.Failed -> {
                    val friendly = when (result.kind) {
                        UpdateErrorKind.NETWORK -> "No connection"
                        UpdateErrorKind.RATE_LIMITED -> "GitHub rate limit reached, try again later"
                        UpdateErrorKind.HTTP, UpdateErrorKind.PARSE -> "Couldn't check for updates"
                    }
                    _state.update { it.copy(checkStatus = UpdateCheckStatus.Failed(friendly)) }
                }
            }
        }
    }

    fun setAutoCheck(enabled: Boolean) {
        gateway.setAutoCheckEnabled(enabled)
        _state.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun dismissBanner() {
        val tag = _state.value.available?.tag ?: return
        gateway.dismiss(tag)
        _state.update { it.copy(dismissedTag = tag) }
    }

    fun openSheet() {
        if (_state.value.available == null) return
        _state.update { it.copy(sheetVisible = true) }
    }

    fun closeSheet() {
        cancelDownloadInternal()
        _state.update { cur ->
            cur.copy(
                sheetVisible = false,
                download = if (cur.download is UpdateDownloadState.Ready) cur.download else UpdateDownloadState.Idle,
                awaitingInstallPermission = false,
            )
        }
    }

    fun startDownload() {
        val release = _state.value.available ?: return
        if (_state.value.download is UpdateDownloadState.Downloading) return
        downloadJob = scope.launch {
            _state.update {
                it.copy(
                    download = UpdateDownloadState.Downloading(0L, release.apkSizeBytes),
                    awaitingInstallPermission = false,
                )
            }
            try {
                val file = gateway.download(release) { downloaded, total ->
                    _state.update {
                        if (it.download is UpdateDownloadState.Downloading) {
                            it.copy(download = UpdateDownloadState.Downloading(downloaded, total))
                        } else {
                            it
                        }
                    }
                }
                _state.update { it.copy(download = UpdateDownloadState.Ready(file)) }
                installDownloaded()
            } catch (_: CancellationException) {
                _state.update { it.copy(download = UpdateDownloadState.Idle) }
            } catch (_: Exception) {
                _state.update { it.copy(download = UpdateDownloadState.Failed("Download failed")) }
            }
        }
    }

    fun cancelDownload() {
        cancelDownloadInternal()
        _state.update { it.copy(download = UpdateDownloadState.Idle) }
    }

    fun installDownloaded() {
        val ready = _state.value.download as? UpdateDownloadState.Ready ?: return
        if (gateway.canRequestInstalls()) {
            _state.update { it.copy(awaitingInstallPermission = false) }
            gateway.launchInstaller(ready.file)
        } else {
            _state.update { it.copy(awaitingInstallPermission = true) }
            gateway.openInstallPermissionSettings()
        }
    }

    fun openInstallPermissionSettings() {
        gateway.openInstallPermissionSettings()
    }

    fun onResume() {
        if (_state.value.awaitingInstallPermission && gateway.canRequestInstalls()) {
            val ready = _state.value.download as? UpdateDownloadState.Ready
            _state.update { it.copy(awaitingInstallPermission = false) }
            if (ready != null) {
                gateway.launchInstaller(ready.file)
            }
        }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    private fun cancelDownloadInternal() {
        downloadJob?.cancel()
        downloadJob = null
    }

    companion object {
        private val cleanedUpInProcess = AtomicBoolean(false)
    }
}
