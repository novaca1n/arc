package com.novacain.arc.core.store

import kotlin.coroutines.cancellation.CancellationException

sealed interface PackageUpdateResult {
    val update: AvailableUpdate

    data class Updated(
        override val update: AvailableUpdate,
        val restartPlan: RestartPlan,
    ) : PackageUpdateResult

    data class Failed(
        override val update: AvailableUpdate,
        val error: String,
    ) : PackageUpdateResult
}

data class BatchUpdateResult(val packages: List<PackageUpdateResult>) {
    private val updated = packages.filterIsInstance<PackageUpdateResult.Updated>()
    val updatedCount = updated.size
    val hasFailures = packages.any { it is PackageUpdateResult.Failed }
    val restartPlan = RestartPlan(
        hostPackagesToRestart = updated.flatMap { it.restartPlan.hostPackagesToRestart }.distinct().sorted(),
        requiresDeviceReboot = updated.any { it.restartPlan.requiresDeviceReboot },
    )
}

suspend fun applyPluginUpdates(
    updates: List<AvailableUpdate>,
    install: suspend (AvailableUpdate) -> RestartPlan,
): BatchUpdateResult = BatchUpdateResult(updates.map { update ->
    try {
        PackageUpdateResult.Updated(update, install(update))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PackageUpdateResult.Failed(update, e.message ?: e.javaClass.simpleName)
    }
})
