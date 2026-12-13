package com.novacain.arc.ui.state

import android.content.Context
import com.novacain.arc.BuildConfig
import com.novacain.arc.update.ApkDownloader
import com.novacain.arc.update.ApkInstaller
import com.novacain.arc.update.AppRelease
import com.novacain.arc.update.AppUpdateRepository
import com.novacain.arc.update.GitHubReleaseClient
import com.novacain.arc.update.SharedPrefsUpdateStore
import com.novacain.arc.update.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AndroidAppUpdateGateway(
    services: AndroidArcServices,
) : AppUpdateGateway {
    private val appContext: Context = services.appContext
    private val deContext: Context = appContext.createDeviceProtectedStorageContext()
    private val store = SharedPrefsUpdateStore(
        deContext.getSharedPreferences(SharedPrefsUpdateStore.PREFS_NAME, Context.MODE_PRIVATE),
    )
    private val repository = AppUpdateRepository(
        source = GitHubReleaseClient(userAgent = "arc/${BuildConfig.VERSION_NAME}"),
        store = store,
        currentVersion = BuildConfig.VERSION_NAME,
    )
    private val downloader = ApkDownloader(appContext.cacheDir)

    override val currentVersion: String
        get() = BuildConfig.VERSION_NAME

    override fun isAutoCheckEnabled(): Boolean = store.autoCheckEnabled

    override fun setAutoCheckEnabled(enabled: Boolean) {
        store.autoCheckEnabled = enabled
    }

    override fun cachedAvailable(): AppRelease? = repository.cachedAvailable()

    override fun dismissedTag(): String? = store.dismissedTag

    override fun dismiss(tag: String) {
        repository.dismiss(tag)
    }

    override suspend fun check(force: Boolean): UpdateCheckResult = withContext(Dispatchers.IO) {
        repository.check(force)
    }

    override suspend fun download(
        release: AppRelease,
        onProgress: (Long, Long) -> Unit,
    ): File = downloader.download(release, onProgress)

    override fun cleanupDownloads() {
        downloader.cleanup()
    }

    override fun canRequestInstalls(): Boolean = ApkInstaller.canRequestInstalls(appContext)

    override fun launchInstaller(file: File) {
        runCatching {
            appContext.startActivity(ApkInstaller.installIntent(appContext, file))
        }
    }

    override fun openInstallPermissionSettings() {
        runCatching {
            appContext.startActivity(ApkInstaller.unknownSourcesIntent(appContext))
        }
    }
}
