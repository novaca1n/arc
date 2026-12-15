package com.novacain.arc.update

import com.novacain.arc.ui.state.AndroidArcServices
import kotlinx.coroutines.CancellationException

interface PluginUpdateSource {
    fun refreshRepositories(nowMs: Long): Map<String, Result<Unit>>
    fun findAvailableUpdates(): List<AvailablePluginUpdate>
    fun installedVersionCodes(): Map<String, Int>
}

class AndroidPluginUpdateSource(
    private val services: AndroidArcServices,
) : PluginUpdateSource {

    override fun refreshRepositories(nowMs: Long): Map<String, Result<Unit>> =
        services.catalogService.refreshAllEnabled(nowMs).mapValues { (_, result) ->
            result.map { }
        }

    override fun findAvailableUpdates(): List<AvailablePluginUpdate> =
        services.catalogService.findAvailableUpdates().map { update ->
            AvailablePluginUpdate(
                pluginId = update.pluginId,
                name = update.entry.name,
                installedVersionCode = update.installedVersionCode,
                remoteVersionCode = update.availableVersionCode,
                remoteVersionName = update.availableVersion,
                changelog = update.entry.changelog,
            )
        }

    override fun installedVersionCodes(): Map<String, Int> =
        services.pluginStore.listInstalled().associate { record ->
            record.pluginId to record.arcPackage.manifest.versionCode
        }
}

class PluginUpdateRepository(
    private val source: PluginUpdateSource,
    private val store: PluginUpdateStore,
) {

    fun checkInBackgroundIfDue(
        autoCheckEnabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): PluginUpdateCheckResult {
        if (!autoCheckEnabled) {
            return PluginUpdateCheckResult.Skipped
        }
        val lastCheck = store.lastCheckMs
        if (lastCheck > 0L && nowMs - lastCheck < THROTTLE_MS) {
            return PluginUpdateCheckResult.Skipped
        }
        return checkNow(nowMs)
    }

    fun checkNow(nowMs: Long = System.currentTimeMillis()): PluginUpdateCheckResult {
        val refreshResults = try {
            source.refreshRepositories(nowMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PluginUpdateCheckResult.Error(
                e.message ?: "Failed to refresh plugin repositories",
            )
        }

        if (refreshResults.isNotEmpty() && refreshResults.values.all { it.isFailure }) {
            val firstError = refreshResults.values
                .firstNotNullOfOrNull { it.exceptionOrNull()?.message }
                ?: "Failed to refresh plugin repositories"
            return PluginUpdateCheckResult.Error(firstError)
        }

        val updates = try {
            source.findAvailableUpdates()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PluginUpdateCheckResult.Error(
                e.message ?: "Failed to check available plugin updates",
            )
        }

        store.cachedUpdates = updates
        store.lastCheckMs = nowMs
        return PluginUpdateCheckResult.Success(updates = updates, checkedAtMs = nowMs)
    }

    fun getCachedUpdates(): List<AvailablePluginUpdate> = store.cachedUpdates

    fun reconcileInstalled(
        installedVersions: Map<String, Int> = source.installedVersionCodes(),
    ): List<AvailablePluginUpdate> {
        val filtered = store.cachedUpdates.filter { update ->
            installedVersions[update.pluginId]?.let { it < update.remoteVersionCode } == true
        }
        store.cachedUpdates = filtered
        return filtered
    }

    companion object {
        const val THROTTLE_MS = 12L * 60L * 60L * 1000L
    }
}
