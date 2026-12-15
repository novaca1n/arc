package com.novacain.arc.ui.state

import android.content.Context
import android.util.Log
import com.novacain.arc.BuildConfig
import com.novacain.arc.core.device.DeviceProfiles
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.core.patch.Alive
import com.novacain.arc.core.patch.InjectorDetection
import com.novacain.arc.core.patch.InjectorMode
import com.novacain.arc.core.patch.PatchOutcome
import com.novacain.arc.core.patch.Patcher
import com.novacain.arc.core.patch.VectorCli
import com.novacain.arc.core.patch.WindowBlurModuleManager
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootShell
import com.novacain.arc.core.store.AvailableUpdate
import com.novacain.arc.core.store.BatchUpdateResult
import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.InstallInspection
import com.novacain.arc.core.store.InstallResult
import com.novacain.arc.core.store.PluginInstaller
import com.novacain.arc.core.store.PluginStoreBackend
import com.novacain.arc.core.store.PluginTrustStore
import com.novacain.arc.core.store.RepoIndex
import com.novacain.arc.core.store.RepoSource
import com.novacain.arc.core.store.RepositoryRegistry
import com.novacain.arc.core.store.RestartPlan
import com.novacain.arc.core.store.StoreCatalogService
import com.novacain.arc.core.store.StoreFetcher
import com.novacain.arc.core.store.applyPluginUpdates
import com.novacain.arc.core.store.fetchRepositoryArchive
import com.novacain.arc.proxy.PluginProxyRegistry
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.OfficialSigningKey
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.runtime.pkg.TrustPolicy
import com.novacain.arc.runtime.pkg.VerificationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AndroidArcServices(context: Context) {
    val appContext: Context = context.applicationContext ?: context
    private val deContext: Context = appContext.createDeviceProtectedStorageContext()
    private val uiPrefs = deContext.getSharedPreferences("arc_ui_prefs", Context.MODE_PRIVATE)

    val pluginStore = PluginStore(appContext)
    internal val lockscreenClocks = LockscreenClockState(appContext, pluginStore)
    val trustStore = PluginTrustStore(appContext)
    val registry = RepositoryRegistry(appContext)
    val fetcher = StoreFetcher()
    private val backend = PluginStoreBackend(pluginStore)
    val catalogService = StoreCatalogService(registry, backend, fetcher)
    val installer = PluginInstaller(backend = backend, trustStore = trustStore, fetcher = fetcher)

    fun isDevMode(): Boolean = BuildConfig.DEBUG && uiPrefs.getBoolean("dev_mode", false)
    fun setDevMode(enabled: Boolean) {
        uiPrefs.edit().putBoolean("dev_mode", BuildConfig.DEBUG && enabled).apply()
    }
}

class AndroidHomeGateway(private val services: AndroidArcServices) : HomeGateway {
    override fun loadLocalSnapshot(): HomeSnapshot {
        val ctx = services.appContext
        val deviceLine = DeviceProfiles.currentDeviceLine()
        val versionLine = "v${BuildConfig.VERSION_NAME} · novaca1n"
        val report = DeviceProfiles.evaluate(ctx)
        val compatWarning = if (!report.isCompatible && report.mismatchedItems.isNotEmpty()) {
            report.mismatchedItems.joinToString(", ")
        } else null

        val installed = services.pluginStore.listInstalled()
        val activeCount = installed.count { it.enabled }
        val updatesCount = runCatching { services.catalogService.findAvailableUpdates().size }.getOrDefault(0)
        val hooksAlive = Alive.DEFAULT_PKGS.all { Alive.sinceBoot(ctx, it) }

        return HomeSnapshot(
            deviceLine = deviceLine,
            versionLine = versionLine,
            compatibilityWarning = compatWarning,
            patchEnabled = null,
            hooksAlive = hooksAlive,
            installedCount = installed.size,
            activeCount = activeCount,
            availableUpdatesCount = updatesCount,
            safeModeEvents = emptyList(),
            systemServerKillSwitch = null,
            windowBlurStatus = null,
            installedDiagnostics = installed.map {
                InstalledDiagnosticEntry(
                    pluginId = it.pluginId,
                    version = it.arcPackage.manifest.version,
                    enabled = it.enabled,
                    sha256 = it.arcPackage.archiveSha256,
                )
            },
        )
    }

    override suspend fun loadSnapshot(): HomeSnapshot = withContext(Dispatchers.IO) {
        val local = loadLocalSnapshot()
        val rootProbe = RootShell.su("id -u")
        val rootOk = rootProbe is RootResult.Ok && rootProbe.rc == 0 && rootProbe.out.trim() == "0"
        if (!rootOk) {
            runCatching { Log.w("ArcPatcher", "loadSnapshot root unavailable: $rootProbe") }
            return@withContext local.copy(rootGranted = false)
        }

        val injector = InjectorDetection.detect()
        val patchEnabled = if (injector == InjectorMode.VECTOR) VectorCli.isEnabled(Patcher.CORE_PKG) else null
        val hooksAlive = if (injector == InjectorMode.LSPOSED) {
            val ctx = services.appContext
            Alive.DEFAULT_PKGS.all { Alive.isCurrent(ctx, it, RootShell.su("pidof $it"), 0L) }
        } else local.hooksAlive
        val scopeTargets = Patcher.scopeForPlugins(services.pluginStore)
        val safeEvents = Patcher.safeModeEvents(scopeTargets).orEmpty()
        val killSwitch = Patcher.systemServerKillSwitchStatus()
        val blurStatus = WindowBlurModuleManager.checkStatus()

        local.copy(
            patchEnabled = patchEnabled,
            hooksAlive = hooksAlive,
            rootGranted = true,
            injectorMode = injector,
            safeModeEvents = safeEvents,
            systemServerKillSwitch = killSwitch,
            windowBlurStatus = blurStatus,
        )
    }

    override suspend fun runPatch(onStep: suspend (String) -> Unit): PatchOutcome =
        withContext(Dispatchers.IO) { Patcher.patch(services.appContext, onStep) }

    override suspend fun runUnpatch(onStep: suspend (String) -> Unit): PatchOutcome =
        withContext(Dispatchers.IO) {
            Patcher.unpatch(services.appContext, onStep) { services.lockscreenClocks.retire { } }
        }

    override suspend fun restartSystemUi(): Boolean =
        withContext(Dispatchers.IO) {
            Patcher.restartTarget(services.appContext, "com.android.systemui", clearGuard = false) {}
        }

    override suspend fun restartHosts(packages: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            packages.all { pkg ->
                Patcher.restartTarget(services.appContext, pkg, clearGuard = false) {}
            }
        }

    override suspend fun clearSafeMode(packages: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            packages.all { pkg ->
                Patcher.restartTarget(services.appContext, pkg, clearGuard = true) {}
            }
        }

    override suspend fun clearSystemServerKillSwitch(): Boolean =
        withContext(Dispatchers.IO) { Patcher.clearSystemServerKillSwitch() }

    override suspend fun installOrMigrateWindowBlur(): Result<String> = withContext(Dispatchers.IO) {
        val ctx = services.appContext
        val tempZip = File(ctx.cacheDir, "arc-window-blur.zip")
        val extracted = runCatching {
            ctx.assets.open("modules/arc-window-blur.zip").use { input ->
                tempZip.outputStream().use { out -> input.copyTo(out) }
            }
            tempZip.setReadable(true, false)
        }
        if (extracted.isFailure) {
            return@withContext Result.failure(extracted.exceptionOrNull() ?: IllegalStateException("Missing bundled blur module"))
        }
        try {
            when (val res = WindowBlurModuleManager.install(tempZip.absolutePath, migrateLegacy = true)) {
                is RootResult.Ok -> if (res.rc == 0) {
                    Result.success("arc: Window Blur installed — reboot to activate")
                } else {
                    Result.failure(IllegalStateException(res.out.ifBlank { "Installer exited with code ${res.rc}" }))
                }
                is RootResult.Fail -> Result.failure(IllegalStateException(res.detail.ifBlank { res.cause.name }))
            }
        } finally {
            tempZip.delete()
        }
    }
}

class AndroidStoreGateway(private val services: AndroidArcServices) : StoreGateway {
    override fun listSources(): List<RepoSource> = services.registry.listSources()
    override fun getCachedIndex(repoId: String): RepoIndex? = services.registry.loadCachedIndex(repoId)?.index
    override fun isDevMode(): Boolean = services.isDevMode()
    override fun setDevMode(enabled: Boolean) = services.setDevMode(enabled)

    override suspend fun refreshAllEnabled(): Map<String, Result<RepoIndex>> =
        withContext(Dispatchers.IO) { services.catalogService.refreshAllEnabled() }

    override fun loadCatalogItems(): List<CatalogItem> = services.catalogService.catalogItems()
    override fun findAvailableUpdates(): List<AvailableUpdate> = services.catalogService.findAvailableUpdates()

    override suspend fun fetchRepoPackage(repo: RepoIndex, indexUrl: String, item: CatalogItem): ByteArray =
        withContext(Dispatchers.IO) {
            fetchRepositoryArchive(indexUrl, item.entry, services.fetcher)
        }

    override fun inspectArchive(
        archiveBytes: ByteArray,
        sourcePublicKey: String?,
        devMode: Boolean,
        requireOfficialSignature: Boolean,
    ): InstallInspection = services.installer.inspectBeforeInstall(
        archiveBytes, sourcePublicKey, BuildConfig.DEBUG && devMode, requireOfficialSignature,
    )

    override fun installBytes(
        archiveBytes: ByteArray,
        sourceRepoId: String?,
        sourcePublicKey: String?,
        devMode: Boolean,
        requireOfficialSignature: Boolean,
    ): InstallResult = services.installer.installFromBytes(
        archiveBytes = archiveBytes,
        sourceRepoId = sourceRepoId,
        sourcePublicKey = sourcePublicKey,
        devMode = BuildConfig.DEBUG && devMode,
        requireOfficialSignature = requireOfficialSignature,
    ).also {
        PluginProxyRegistry.evictPlugin(it.record.pluginId)
    }

    override suspend fun updateAll(devMode: Boolean): BatchUpdateResult =
        updateAllWithProgress(devMode) { _, _, _ -> }

    override suspend fun updateAllWithProgress(
        devMode: Boolean,
        onProgress: (current: Int, total: Int, name: String) -> Unit,
    ): BatchUpdateResult = withContext(Dispatchers.IO) {
        val updates = services.catalogService.findAvailableUpdates()
        val total = updates.size
        var index = 0
        applyPluginUpdates(updates) { update ->
            index++
            onProgress(index, total, update.entry.name)
            val source = services.registry.getSource(update.repoId)
                ?: error("Repository '${update.repoId}' was removed")
            val repo = services.registry.loadCachedIndex(update.repoId)?.index
                ?: error("Repository index '${update.repoId}' is unavailable")
            val result = services.installer.installFromRepo(
                repo,
                source.indexUrl,
                update.entry,
                devMode = BuildConfig.DEBUG && devMode,
            )
            PluginProxyRegistry.evictPlugin(result.record.pluginId)
            result.restartPlan
        }
    }

    override fun addRepository(name: String, indexUrl: String): RepoSource =
        services.registry.addSource(name = name, indexUrl = indexUrl)

    override fun removeRepository(id: String): Boolean = services.registry.removeSource(id)
    override fun setRepositoryEnabled(id: String, enabled: Boolean) {
        services.registry.setSourceEnabled(id, enabled)
    }

    override suspend fun restartHosts(packages: List<String>): Boolean = withContext(Dispatchers.IO) {
        packages.all { pkg -> Patcher.restartTarget(services.appContext, pkg, clearGuard = false) {} }
    }

    override suspend fun findMissingScopeTargets(
        targets: List<String>,
        trustLevel: TrustLevel,
    ): List<ScopeTargetDisplay> {
        val missing = findMissingVectorScopeTargets(services, targets, trustLevel)
        if (missing.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            resolveScopeTargetDisplays(services.appContext, missing)
        }
    }

    override suspend fun enableScopeAndRestart(targets: List<String>): Boolean =
        enableVectorScopeAndRestart(services, targets)
}

class AndroidModulesGateway(private val services: AndroidArcServices) : ModulesGateway {
    override suspend fun loadModules(): List<InstalledModuleItem> = withContext(Dispatchers.IO) {
        val records = services.pluginStore.listInstalled()
        val scope = Patcher.scopeForPlugins(services.pluginStore)
        val rootOk = RootShell.su("id -u", 5_000L).let { it is RootResult.Ok && it.out.trim() == "0" }
        val safeEvents = if (rootOk) {
            Patcher.safeModeEvents(scope).orEmpty().associateBy { it.pkg }
        } else {
            emptyMap()
        }
        records.map { rec ->
            val m = rec.arcPackage.manifest
            val targets = m.targets.map { it.packageName }
            val trippedEvent = targets.firstNotNullOfOrNull { pkg -> safeEvents[pkg] }
            val trustLevel = when {
                services.trustStore.getPinnedFingerprint(rec.pluginId) != null -> TrustLevel.TOFU
                isVerifiedOfficial(rec.arcFile) -> TrustLevel.OFFICIAL
                else -> TrustLevel.UNVERIFIED_DEV
            }
            InstalledModuleItem(
                pluginId = rec.pluginId,
                name = m.name,
                version = m.version,
                description = m.description,
                enabled = rec.enabled,
                targets = targets,
                trustLevel = trustLevel,
                hasUiSchema = m.uiSchema.isNotEmpty() ||
                    ClockSelection.isClockPlugin(rec.pluginId) ||
                    rec.pluginId == "dev.novacain.arc.depth",
                primaryActivityClass = m.components.activities.firstOrNull(),
                guardTripped = trippedEvent != null,
                guardSummary = trippedEvent?.exception,
            )
        }
    }

    override suspend fun setEnabled(pluginId: String, enabled: Boolean): RestartPlan =
        withContext(Dispatchers.IO) {
            val change = { services.installer.setPluginEnabled(pluginId, enabled) }
            val plan = if (ClockSelection.isClockPlugin(pluginId) && !enabled) {
                services.lockscreenClocks.retire(pluginId, change)
            } else {
                change()
            }
            PluginProxyRegistry.evictPlugin(pluginId)
            plan
        }

    override suspend fun uninstall(pluginId: String, clearPrefs: Boolean, clearBlobs: Boolean): RestartPlan =
        withContext(Dispatchers.IO) {
            val remove = { services.installer.uninstallPlugin(pluginId, clearPrefs, clearBlobs) }
            val plan = if (ClockSelection.isClockPlugin(pluginId)) {
                services.lockscreenClocks.retire(pluginId, remove)
            } else {
                remove()
            }
            PluginProxyRegistry.evictPlugin(pluginId)
            plan
        }

    override suspend fun resetGuardForTargets(targets: List<String>): Boolean = withContext(Dispatchers.IO) {
        targets.filter { it != "android" }.all { pkg ->
            val cleanPkg = Patcher.validatePackageName(pkg)
            val guard = com.novacain.arc.runtime.guard.Guard.hostGuardPath(cleanPkg)
            val cmd = "rm -f ${Patcher.shellQuote(guard)} ${Patcher.shellQuote("$guard.new")} ${Patcher.shellQuote("$guard.bak")}"
            RootShell.su(cmd).let { it is RootResult.Ok && it.rc == 0 }
        }
    }

    private fun isVerifiedOfficial(arcFile: File): Boolean =
        arcFile.isFile && runCatching {
            val verified = ArcPackageReader.read(
                arcFile,
                TrustPolicy(trustedPublicKeys = listOf(OfficialSigningKey.publicKey)),
            )
            verified.verification is VerificationResult.Verified
        }.getOrDefault(false)

    override suspend fun restartHosts(packages: List<String>): Boolean = withContext(Dispatchers.IO) {
        packages.all { pkg -> Patcher.restartTarget(services.appContext, pkg, clearGuard = false) {} }
    }

    override suspend fun findMissingScopeTargets(
        targets: List<String>,
        trustLevel: TrustLevel,
    ): List<ScopeTargetDisplay> {
        val missing = findMissingVectorScopeTargets(services, targets, trustLevel)
        if (missing.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            resolveScopeTargetDisplays(services.appContext, missing)
        }
    }

    override suspend fun enableScopeAndRestart(targets: List<String>): Boolean =
        enableVectorScopeAndRestart(services, targets)
}

internal suspend fun findMissingVectorScopeTargets(
    services: AndroidArcServices,
    targets: List<String>,
    trustLevel: TrustLevel,
): List<String> = withContext(Dispatchers.IO) {
    if (trustLevel != TrustLevel.OFFICIAL && trustLevel != TrustLevel.TOFU) {
        return@withContext emptyList()
    }
    if (InjectorDetection.detect() != InjectorMode.VECTOR) {
        return@withContext emptyList()
    }
    val activeScope = VectorCli.scope(Patcher.CORE_PKG) ?: return@withContext emptyList()
    targets.filter { it !in Patcher.BASE_TARGETS && it !in activeScope }.distinct()
}

internal suspend fun enableVectorScopeAndRestart(
    services: AndroidArcServices,
    newTargets: List<String>,
): Boolean = withContext(Dispatchers.IO) {
    if (newTargets.isEmpty()) return@withContext true
    val updated = VectorCli.setScope(Patcher.CORE_PKG, Patcher.scopeForPlugins(services.pluginStore))
    if (updated !is RootResult.Ok || updated.rc != 0) return@withContext false
    newTargets.all { pkg ->
        Patcher.restartTarget(services.appContext, pkg, clearGuard = false) {}
    }
}

private fun resolveScopeTargetDisplays(
    context: Context,
    packages: List<String>,
): List<ScopeTargetDisplay> {
    val pm = context.packageManager
    return packages.map { pkg ->
        val label = runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
        }.getOrNull() ?: pkg
        ScopeTargetDisplay(packageName = pkg, appLabel = label)
    }
}
