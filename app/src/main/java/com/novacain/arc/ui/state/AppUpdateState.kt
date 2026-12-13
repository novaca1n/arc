package com.novacain.arc.ui.state

import com.novacain.arc.update.AppRelease
import com.novacain.arc.update.UpdateCheckResult
import java.io.File

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val downloaded: Long, val total: Long) : UpdateDownloadState
    data class Ready(val file: File) : UpdateDownloadState
    data class Failed(val message: String) : UpdateDownloadState
}

sealed interface UpdateCheckStatus {
    data object Idle : UpdateCheckStatus
    data object Checking : UpdateCheckStatus
    data object UpToDate : UpdateCheckStatus
    data class Failed(val message: String) : UpdateCheckStatus
}

data class AppUpdateUiState(
    val currentVersion: String = "",
    val autoCheckEnabled: Boolean = true,
    val available: AppRelease? = null,
    val dismissedTag: String? = null,
    val sheetVisible: Boolean = false,
    val checkStatus: UpdateCheckStatus = UpdateCheckStatus.Idle,
    val download: UpdateDownloadState = UpdateDownloadState.Idle,
    val awaitingInstallPermission: Boolean = false,
    val statusMessage: String? = null,
) {
    val bannerRelease: AppRelease?
        get() = available?.takeIf { it.tag != dismissedTag }
}

interface AppUpdateGateway {
    val currentVersion: String
    fun isAutoCheckEnabled(): Boolean
    fun setAutoCheckEnabled(enabled: Boolean)
    fun cachedAvailable(): AppRelease?
    fun dismissedTag(): String?
    fun dismiss(tag: String)
    suspend fun check(force: Boolean): UpdateCheckResult
    suspend fun download(release: AppRelease, onProgress: (Long, Long) -> Unit): File
    fun cleanupDownloads()
    fun canRequestInstalls(): Boolean
    fun launchInstaller(file: File)
    fun openInstallPermissionSettings()
}
