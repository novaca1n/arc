package com.novacain.arc.core.store

import java.nio.charset.StandardCharsets

data class AvailableUpdate(
    val pluginId: String,
    val installedVersion: String,
    val installedVersionCode: Int,
    val availableVersion: String,
    val availableVersionCode: Int,
    val repoId: String,
    val entry: RepoPluginEntry,
)

data class CatalogItem(
    val repoId: String,
    val indexUrl: String,
    val entry: RepoPluginEntry,
    val installedVersionCode: Int?,
    val installedEnabled: Boolean,
    val hasUpdate: Boolean,
)

class StoreCatalogService(
    private val registry: RepositoryRegistry,
    private val backend: InstalledPluginBackend,
    private val fetcher: StoreFetcher = StoreFetcher(),
) {
    fun refreshRepository(
        sourceId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): RepoIndex {
        val source = registry.getSource(sourceId)
            ?: throw StoreException(StoreErrorReason.INVALID_URL, "Unknown repository '$sourceId'")
        val bytes = fetcher.fetchBytes(source.indexUrl, MAX_REPO_INDEX_BYTES)
        val raw = String(bytes, StandardCharsets.UTF_8)
        return registry.saveCachedIndex(sourceId, raw, nowMs).index
    }

    fun refreshAllEnabled(nowMs: Long = System.currentTimeMillis()): Map<String, Result<RepoIndex>> {
        val results = LinkedHashMap<String, Result<RepoIndex>>()
        for (source in registry.listSources().filter { it.enabled }) {
            results[source.id] = runCatching { refreshRepository(source.id, nowMs) }
        }
        return results
    }

    fun catalogItems(): List<CatalogItem> {
        val installedById = backend.listInstalled().associateBy { it.pluginId }
        val items = ArrayList<CatalogItem>()
        for (source in registry.listSources().filter { it.enabled }) {
            val cached = registry.loadCachedIndex(source.id) ?: continue
            for (entry in cached.index.plugins) {
                val installed = installedById[entry.id]
                val installedCode = installed?.arcPackage?.manifest?.versionCode
                items += CatalogItem(
                    repoId = source.id,
                    indexUrl = source.indexUrl,
                    entry = entry,
                    installedVersionCode = installedCode,
                    installedEnabled = installed?.enabled == true,
                    hasUpdate = installedCode != null && entry.versionCode > installedCode,
                )
            }
        }
        return items
    }

    fun findAvailableUpdates(): List<AvailableUpdate> {
        val installedList = backend.listInstalled()
        val installedById = installedList.associateBy { it.pluginId }
        val officialIds = installedList
            .filter { rec ->
                rec.arcFile.isFile && runCatching {
                    com.novacain.arc.runtime.pkg.ArcPackageReader.read(
                        rec.arcFile,
                        com.novacain.arc.runtime.pkg.TrustPolicy(
                            trustedPublicKeys = listOf(com.novacain.arc.runtime.pkg.OfficialSigningKey.publicKey),
                        ),
                    ).verification is com.novacain.arc.runtime.pkg.VerificationResult.Verified
                }.getOrDefault(false)
            }
            .mapTo(HashSet()) { it.pluginId }
        val bestByPlugin = LinkedHashMap<String, AvailableUpdate>()
        for (source in registry.listSources().filter { it.enabled }) {
            val cached = registry.loadCachedIndex(source.id) ?: continue
            for (entry in cached.index.plugins) {
                val installed = installedById[entry.id] ?: continue
                if (entry.id in officialIds && !source.isOfficialVerified) continue
                val currentManifest = installed.arcPackage.manifest
                if (entry.versionCode <= currentManifest.versionCode) continue
                val previous = bestByPlugin[entry.id]
                if (previous == null || entry.versionCode > previous.availableVersionCode) {
                    bestByPlugin[entry.id] = AvailableUpdate(
                        pluginId = entry.id,
                        installedVersion = currentManifest.version,
                        installedVersionCode = currentManifest.versionCode,
                        availableVersion = entry.version,
                        availableVersionCode = entry.versionCode,
                        repoId = source.id,
                        entry = entry,
                    )
                }
            }
        }
        return bestByPlugin.values.sortedBy { it.pluginId }
    }

    companion object {
        const val MAX_REPO_INDEX_BYTES = 4L * 1024L * 1024L
    }
}
