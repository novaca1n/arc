package com.novacain.arc.ui

import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.core.store.AvailableUpdate
import com.novacain.arc.core.store.BatchUpdateResult
import com.novacain.arc.core.store.PackageUpdateResult
import com.novacain.arc.core.store.applyPluginUpdates
import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.InstallInspection
import com.novacain.arc.core.store.InstallResult
import com.novacain.arc.core.store.OfficialRepository
import com.novacain.arc.core.store.PluginCategory
import com.novacain.arc.core.store.RepoIndex
import com.novacain.arc.core.store.RepoPluginEntry
import com.novacain.arc.core.store.RepoSource
import com.novacain.arc.core.store.RestartPlan
import com.novacain.arc.core.store.TrustEvaluation
import com.novacain.arc.runtime.pkg.ArcManifest
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcTargetSpec
import com.novacain.arc.runtime.pkg.ClassLoaderMode
import com.novacain.arc.runtime.pkg.OfficialSigningKey
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.runtime.pkg.VerificationResult
import com.novacain.arc.ui.state.StoreGateway
import com.novacain.arc.ui.state.StoreViewModel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StoreViewModelTest {

    private class FakeStoreGateway : StoreGateway {
        private var devModeFlag = false
        var installedCount = 0
        var inspectMode: String = "normal"

        private val glassEntry = RepoPluginEntry(
            id = "dev.novacain.arc.glass",
            name = "Glass Shade",
            description = "Frosted glass shade",
            author = "NovaCain",
            category = PluginCategory.VISUAL,
            version = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            targets = listOf("com.android.systemui"),
            allowSystemServer = false,
            hasScript = false,
            hasDex = true,
            sha256 = "00".repeat(32),
            sizeBytes = 100L,
            downloadUrl = "plugins/glass.arc",
        )
        private val sidekeyEntry = RepoPluginEntry(
            id = "dev.novacain.arc.sidekey",
            name = "Sidekey",
            description = "Custom sidekey actions",
            author = "NovaCain",
            category = PluginCategory.SYSTEM,
            version = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            targets = listOf("android"),
            allowSystemServer = true,
            hasScript = false,
            hasDex = true,
            sha256 = "11".repeat(32),
            sizeBytes = 200L,
            downloadUrl = "plugins/sidekey.arc",
        )

        var indexUrl = OfficialRepository.INDEX_URL
        var offline = false
        var signatureRequired = false
        var lastFetchedEntry: RepoPluginEntry = sidekeyEntry
        var repo = RepoIndex(
            schemaVersion = 1,
            repoId = "official",
            name = OfficialRepository.NAME,
            description = "",
            signingPublicKey = OfficialSigningKey.SPKI_BASE64,
            plugins = listOf(glassEntry, sidekeyEntry),
        )

        override fun listSources(): List<RepoSource> = listOf(
            RepoSource(
                "official", OfficialRepository.NAME, indexUrl,
                builtIn = true, isOfficialVerified = OfficialRepository.isOfficialVerified(indexUrl, getCachedIndex("official")),
            ),
        )

        override fun getCachedIndex(repoId: String): RepoIndex? = if (repoId == "official" && !offline) repo else null
        override fun isDevMode(): Boolean = devModeFlag
        override fun setDevMode(enabled: Boolean) {
            devModeFlag = enabled
        }

        override suspend fun refreshAllEnabled(): Map<String, Result<RepoIndex>> = mapOf(
            "official" to if (offline) Result.failure(java.io.IOException("Offline")) else Result.success(repo),
        )

        override fun loadCatalogItems(): List<CatalogItem> = if (offline) emptyList() else listOf(
            CatalogItem("official", indexUrl, glassEntry, 1, true, false),
            CatalogItem("official", indexUrl, sidekeyEntry, null, false, true),
        )

        override fun findAvailableUpdates(): List<AvailableUpdate> = if (offline) emptyList() else listOf(
            AvailableUpdate(
                pluginId = sidekeyEntry.id,
                installedVersion = "0.9.0",
                installedVersionCode = 1,
                availableVersion = "1.0.0",
                availableVersionCode = 2,
                repoId = "official",
                entry = sidekeyEntry,
            ),
        )

        override suspend fun fetchRepoPackage(repo: RepoIndex, indexUrl: String, item: CatalogItem): ByteArray {
            lastFetchedEntry = item.entry
            return byteArrayOf(1, 2, 3)
        }

        override fun inspectArchive(
            archiveBytes: ByteArray,
            sourcePublicKey: String?,
            devMode: Boolean,
            requireOfficialSignature: Boolean,
        ): InstallInspection {
            signatureRequired = requireOfficialSignature
            val entry = if (sourcePublicKey != null) lastFetchedEntry else sidekeyEntry
            return when (inspectMode) {
                "key_mismatch" -> InstallInspection(
                    pluginId = entry.id,
                    name = entry.name,
                    description = entry.description,
                    version = entry.version,
                    versionCode = entry.versionCode,
                    apiVersion = 1,
                    targets = entry.targets,
                    requiresSystemServer = entry.allowSystemServer,
                    trustLevel = TrustLevel.TOFU,
                    keyFingerprint = "newfp",
                    isUpdate = false,
                    isDowngrade = false,
                    installedVersionCode = 1,
                    keyMismatch = TrustEvaluation.KeyMismatch(entry.id, "oldfp", "newfp"),
                    restartPlan = RestartPlan(emptyList(), requiresDeviceReboot = entry.allowSystemServer),
                )
                else -> InstallInspection(
                    pluginId = entry.id,
                    name = entry.name,
                    description = entry.description,
                    version = entry.version,
                    versionCode = if (inspectMode == "wrong_version") entry.versionCode + 1 else entry.versionCode,
                    apiVersion = 1,
                    targets = entry.targets,
                    requiresSystemServer = entry.allowSystemServer,
                    trustLevel = TrustLevel.OFFICIAL,
                    keyFingerprint = null,
                    isUpdate = false,
                    isDowngrade = false,
                    installedVersionCode = null,
                    keyMismatch = null,
                    restartPlan = RestartPlan(emptyList(), requiresDeviceReboot = entry.allowSystemServer),
                )
            }
        }

        override fun installBytes(
            archiveBytes: ByteArray,
            sourceRepoId: String?,
            sourcePublicKey: String?,
            devMode: Boolean,
            requireOfficialSignature: Boolean,
        ): InstallResult {
            installedCount++
            val manifest = ArcManifest(
                formatVersion = 2,
                id = sidekeyEntry.id,
                version = "1.0.0",
                versionCode = 1,
                apiVersion = 1,
                name = sidekeyEntry.name,
                description = sidekeyEntry.description,
                targets = listOf(ArcTargetSpec("android", allowSystemServer = true)),
                classLoaderMode = ClassLoaderMode.ISOLATED,
                entryClass = "dev.novacain.arc.sidekey.SidekeyPlugin",
                components = com.novacain.arc.runtime.pkg.ArcComponentsSpec(),
                capabilities = setOf("system_server"),
                uiSchema = emptyList(),
            )
            val pkg = ArcPackage(manifest, emptyList(), emptyMap(), null, "sha", VerificationResult.Verified(false))
            return InstallResult(
                record = InstalledPluginRecord(sidekeyEntry.id, true, File("/tmp/sidekey.arc"), pkg),
                trustLevel = TrustLevel.OFFICIAL,
                keyFingerprint = null,
                restartPlan = RestartPlan(emptyList(), requiresDeviceReboot = true),
            )
        }

        override suspend fun updateAll(devMode: Boolean): BatchUpdateResult {
            val sidekey = findAvailableUpdates().single()
            val glass = sidekey.copy(pluginId = glassEntry.id, entry = glassEntry)
            val another = glass.copy(pluginId = "dev.novacain.arc.launcher")
            return applyPluginUpdates(listOf(sidekey, glass, another)) {
                when (it.pluginId) {
                    sidekey.pluginId -> RestartPlan(listOf("com.android.systemui"), requiresDeviceReboot = true)
                    glass.pluginId -> error("Archive versionCode mismatch")
                    else -> RestartPlan(listOf("com.android.systemui", "com.nothing.launcher"), requiresDeviceReboot = false)
                }
            }
        }

        override fun addRepository(name: String, indexUrl: String): RepoSource =
            RepoSource("custom", name, indexUrl)

        override fun removeRepository(id: String): Boolean = true
        override fun setRepositoryEnabled(id: String, enabled: Boolean) {}
        override suspend fun restartHosts(packages: List<String>): Boolean = true
    }

    @Test
    fun catalogInspectionRejectsMismatchedVersionCode() = runTest {
        val gateway = FakeStoreGateway().apply { inspectMode = "wrong_version" }
        val vm = StoreViewModel(gateway, this)
        vm.loadInitial(refreshRemote = false)
        val item = vm.state.value.catalogItems.first()
        vm.inspectRepoItem(item)
        advanceUntilIdle()
        vm.confirmInstall()
        advanceUntilIdle()

        assertNull(vm.state.value.pendingInstall)
        assertEquals(0, gateway.installedCount)
        assertTrue(vm.state.value.statusMessage.orEmpty().contains("${item.entry.id}@1"))
    }

    @Test
    fun batchContinuesAfterFailureAndPublishesTheSuccessfulRestartPlan() = runTest {
        val vm = StoreViewModel(FakeStoreGateway(), this)
        vm.loadInitial(refreshRemote = false)
        var refreshed = false
        vm.updateAll { refreshed = true }
        advanceUntilIdle()

        val state = vm.state.value
        val report = requireNotNull(state.updateReport)
        assertEquals(2, report.updatedCount)
        assertTrue(report.packages[0] is PackageUpdateResult.Updated)
        assertEquals("Archive versionCode mismatch", (report.packages[1] as PackageUpdateResult.Failed).error)
        assertTrue(report.packages[2] is PackageUpdateResult.Updated)
        assertEquals(RestartPlan(listOf("com.android.systemui", "com.nothing.launcher"), true), state.pendingRestartPlan)
        assertTrue(refreshed)
    }

    @Test
    fun filteringAndInspectionFlow() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gw = FakeStoreGateway()
        val vm = StoreViewModel(gw, TestScope(dispatcher))

        vm.loadInitial(refreshRemote = false)
        assertEquals(2, vm.state.value.filteredItems.size)

        vm.selectCategory(PluginCategory.VISUAL)
        assertEquals(1, vm.state.value.filteredItems.size)
        assertEquals("dev.novacain.arc.glass", vm.state.value.filteredItems.first().entry.id)

        vm.selectCategory(null)
        vm.setSearchQuery("sidekey")
        assertEquals(1, vm.state.value.filteredItems.size)
        assertEquals("dev.novacain.arc.sidekey", vm.state.value.filteredItems.first().entry.id)

        // Inspect with KeyMismatch blocks confirmInstall
        gw.inspectMode = "key_mismatch"
        vm.inspectRepoItem(vm.state.value.filteredItems.first())
        advanceUntilIdle()
        assertNotNull(vm.state.value.pendingInstall?.inspection?.keyMismatch)
        vm.confirmInstall()
        advanceUntilIdle()
        assertEquals(0, gw.installedCount)

        // Normal inspect allows confirmInstall and propagates requiresDeviceReboot
        gw.inspectMode = "normal"
        vm.inspectLocalArchive(byteArrayOf(4, 5, 6), "sidekey.arc")
        advanceUntilIdle()
        assertTrue(vm.state.value.pendingInstall?.inspection?.requiresSystemServer == true)
        vm.confirmInstall()
        advanceUntilIdle()
        assertEquals(1, gw.installedCount)
        assertNull(vm.state.value.pendingInstall)
        assertTrue(vm.state.value.pendingRestartPlan?.requiresDeviceReboot == true)
    }

    @Test
    fun offlineCatalogCanRetryAndOnlyVerifiedOfficialSourceGetsBadge() = runTest {
        val gateway = FakeStoreGateway().apply { offline = true }
        val vm = StoreViewModel(gateway, TestScope(StandardTestDispatcher(testScheduler)))
        vm.loadInitial()
        advanceUntilIdle()
        assertTrue(vm.state.value.catalogRefreshFailed)
        assertTrue(vm.state.value.filteredItems.isEmpty())
        assertEquals(false, vm.state.value.sources.single().isOfficialVerified)

        gateway.offline = false
        vm.refreshCatalog()
        advanceUntilIdle()
        assertEquals(false, vm.state.value.catalogRefreshFailed)
        assertTrue(vm.state.value.sources.single().isOfficialVerified)
        vm.inspectRepoItem(vm.state.value.filteredItems.first())
        advanceUntilIdle()
        assertTrue(vm.state.value.pendingInstall!!.isOfficialVerified)
        assertTrue(gateway.signatureRequired)
        vm.dismissInstallSheet()

        gateway.repo = gateway.repo.copy(signingPublicKey = "substituted")
        vm.reloadLocalCatalog()
        assertEquals(false, vm.state.value.sources.single().isOfficialVerified)
        vm.inspectRepoItem(vm.state.value.filteredItems.first())
        advanceUntilIdle()
        assertNull(vm.state.value.pendingInstall)

        gateway.indexUrl = "https://mirror.example/arc/repo.json"
        gateway.repo = gateway.repo.copy(signingPublicKey = OfficialSigningKey.SPKI_BASE64)
        vm.reloadLocalCatalog()
        assertEquals(false, vm.state.value.sources.single().isOfficialVerified)
        vm.inspectRepoItem(vm.state.value.filteredItems.first())
        advanceUntilIdle()
        assertEquals(false, vm.state.value.pendingInstall!!.isOfficialVerified)
        assertEquals(false, gateway.signatureRequired)
    }
}
