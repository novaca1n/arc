package com.novacain.arc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginUpdateRepositoryTest {

    private class FakePluginUpdateStore(
        override var lastCheckMs: Long = 0L,
        override var cachedUpdates: List<AvailablePluginUpdate> = emptyList(),
    ) : PluginUpdateStore

    private class FakePluginUpdateSource(
        var installedVersions: Map<String, Int> = emptyMap(),
        var remoteCatalog: List<RemoteEntry> = emptyList(),
        var refreshBehavior: (Long) -> Map<String, Result<Unit>> = { mapOf("main" to Result.success(Unit)) },
    ) : PluginUpdateSource {

        data class RemoteEntry(
            val pluginId: String,
            val name: String,
            val versionCode: Int,
            val versionName: String,
            val changelog: String? = null,
        )

        var refreshCalls = 0
            private set

        override fun refreshRepositories(nowMs: Long): Map<String, Result<Unit>> {
            refreshCalls++
            return refreshBehavior(nowMs)
        }

        override fun findAvailableUpdates(): List<AvailablePluginUpdate> =
            remoteCatalog.mapNotNull { remote ->
                val installedCode = installedVersions[remote.pluginId] ?: return@mapNotNull null
                if (remote.versionCode <= installedCode) return@mapNotNull null
                AvailablePluginUpdate(
                    pluginId = remote.pluginId,
                    name = remote.name,
                    installedVersionCode = installedCode,
                    remoteVersionCode = remote.versionCode,
                    remoteVersionName = remote.versionName,
                    changelog = remote.changelog,
                )
            }

        override fun installedVersionCodes(): Map<String, Int> = installedVersions
    }

    @Test
    fun findsUpdatesOnlyForInstalledPluginsWithNewerRemoteVersionCode() {
        val source = FakePluginUpdateSource(
            installedVersions = mapOf(
                "com.example.needs_update" to 2,
                "com.example.up_to_date" to 5,
                "com.example.ahead" to 7,
            ),
            remoteCatalog = listOf(
                FakePluginUpdateSource.RemoteEntry("com.example.needs_update", "Needs Update", 3, "1.3.0", "Bugfixes"),
                FakePluginUpdateSource.RemoteEntry("com.example.up_to_date", "Up To Date", 5, "1.5.0"),
                FakePluginUpdateSource.RemoteEntry("com.example.ahead", "Ahead", 6, "1.6.0"),
                FakePluginUpdateSource.RemoteEntry("com.example.uninstalled", "Uninstalled", 10, "2.0.0"),
            ),
        )
        val store = FakePluginUpdateStore()
        val repo = PluginUpdateRepository(source, store)

        val result = repo.checkNow(nowMs = 1_000_000L)

        assertTrue(result is PluginUpdateCheckResult.Success)
        val success = result as PluginUpdateCheckResult.Success
        assertEquals(1, success.updates.size)
        val update = success.updates.single()
        assertEquals("com.example.needs_update", update.pluginId)
        assertEquals(2, update.installedVersionCode)
        assertEquals(3, update.remoteVersionCode)
        assertEquals("1.3.0", update.remoteVersionName)
        assertEquals("Bugfixes", update.changelog)
        assertEquals(success.updates, repo.getCachedUpdates())
    }

    @Test
    fun backgroundCheckRespectsAutoCheckDisabledAndTwelveHourThrottleWhileCheckNowBypasses() {
        val source = FakePluginUpdateSource(
            installedVersions = mapOf("com.example.clock" to 1),
            remoteCatalog = listOf(
                FakePluginUpdateSource.RemoteEntry("com.example.clock", "Clock", 2, "1.1.0"),
            ),
        )
        val store = FakePluginUpdateStore()
        val repo = PluginUpdateRepository(source, store)

        val t0 = 10_000_000L
        val disabledResult = repo.checkInBackgroundIfDue(autoCheckEnabled = false, nowMs = t0)
        assertEquals(PluginUpdateCheckResult.Skipped, disabledResult)
        assertEquals(0, source.refreshCalls)

        val firstBackground = repo.checkInBackgroundIfDue(autoCheckEnabled = true, nowMs = t0)
        assertTrue(firstBackground is PluginUpdateCheckResult.Success)
        assertEquals(1, source.refreshCalls)
        assertEquals(t0, store.lastCheckMs)

        val beforeThrottle = repo.checkInBackgroundIfDue(
            autoCheckEnabled = true,
            nowMs = t0 + PluginUpdateRepository.THROTTLE_MS - 1L,
        )
        assertEquals(PluginUpdateCheckResult.Skipped, beforeThrottle)
        assertEquals(1, source.refreshCalls)

        val forcedWithinThrottle = repo.checkNow(nowMs = t0 + 60_000L)
        assertTrue(forcedWithinThrottle is PluginUpdateCheckResult.Success)
        assertEquals(2, source.refreshCalls)
        assertEquals(t0 + 60_000L, store.lastCheckMs)

        val afterThrottle = repo.checkInBackgroundIfDue(
            autoCheckEnabled = true,
            nowMs = t0 + 60_000L + PluginUpdateRepository.THROTTLE_MS,
        )
        assertTrue(afterThrottle is PluginUpdateCheckResult.Success)
        assertEquals(3, source.refreshCalls)
    }

    @Test
    fun reconcileInstalledRemovesUpdatedAndUninstalledPluginsAndPersistsCache() {
        val pendingUpdate = AvailablePluginUpdate("com.example.pending", "Pending", 3, 5, "1.5.0", null)
        val equalUpdate = AvailablePluginUpdate("com.example.equal", "Equal", 4, 5, "1.5.0", null)
        val aheadUpdate = AvailablePluginUpdate("com.example.ahead", "Ahead", 4, 5, "1.5.0", null)
        val uninstalledUpdate = AvailablePluginUpdate("com.example.uninstalled", "Uninstalled", 1, 2, "1.2.0", null)

        val store = FakePluginUpdateStore(
            lastCheckMs = 5_000L,
            cachedUpdates = listOf(pendingUpdate, equalUpdate, aheadUpdate, uninstalledUpdate),
        )
        val source = FakePluginUpdateSource()
        val repo = PluginUpdateRepository(source, store)

        val remaining = repo.reconcileInstalled(
            installedVersions = mapOf(
                "com.example.pending" to 4,
                "com.example.equal" to 5,
                "com.example.ahead" to 6,
            ),
        )

        assertEquals(listOf(pendingUpdate), remaining)
        assertEquals(listOf(pendingUpdate), store.cachedUpdates)
        assertEquals(listOf(pendingUpdate), repo.getCachedUpdates())
    }

    @Test
    fun refreshFailureReturnsErrorWithoutOverwritingCachedUpdatesOrLastCheckMs() {
        val existingUpdate = AvailablePluginUpdate("com.example.clock", "Clock", 1, 2, "1.1.0", "Fix")
        val store = FakePluginUpdateStore(
            lastCheckMs = 777_777L,
            cachedUpdates = listOf(existingUpdate),
        )
        val source = FakePluginUpdateSource(
            refreshBehavior = {
                mapOf("main" to Result.failure(IllegalStateException("Network timeout")))
            },
        )
        val repo = PluginUpdateRepository(source, store)

        val failureMapResult = repo.checkNow(nowMs = 999_999L)
        assertTrue(failureMapResult is PluginUpdateCheckResult.Error)
        assertEquals("Network timeout", (failureMapResult as PluginUpdateCheckResult.Error).message)
        assertEquals(listOf(existingUpdate), store.cachedUpdates)
        assertEquals(777_777L, store.lastCheckMs)

        source.refreshBehavior = { throw RuntimeException("DNS failure") }
        val thrownResult = repo.checkNow(nowMs = 1_000_000L)
        assertTrue(thrownResult is PluginUpdateCheckResult.Error)
        assertEquals("DNS failure", (thrownResult as PluginUpdateCheckResult.Error).message)
        assertEquals(listOf(existingUpdate), store.cachedUpdates)
        assertEquals(777_777L, store.lastCheckMs)
    }
}
