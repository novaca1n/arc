package com.novacain.arc.proxy

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.service.quicksettings.TileService
import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.runtime.loader.ArcPluginLoader
import com.novacain.arc.runtime.loader.DexClassLoaderFactory
import com.novacain.arc.runtime.pkg.ArcComponentsSpec
import com.novacain.arc.runtime.pkg.ArcManifest
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcTargetSpec
import com.novacain.arc.runtime.pkg.ClassLoaderMode
import com.novacain.arc.runtime.pkg.VerificationResult
import com.novacain.arc.sdk.PluginAssets
import com.novacain.arc.sdk.components.PluginActivityDelegate
import com.novacain.arc.sdk.components.PluginAssetsAware
import com.novacain.arc.sdk.components.PluginServiceDelegate
import com.novacain.arc.sdk.components.PluginTileDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PluginProxyRegistryTest {
    class FakeActivityDelegate : PluginActivityDelegate {
        override fun onCreate(activity: Activity, savedInstanceState: Bundle?) {}
    }

    class FakeServiceDelegate : PluginServiceDelegate {
        override fun onBind(service: Service, intent: Intent?): IBinder? = null
    }

    class FakeTileDelegate : PluginTileDelegate {
        override fun onClick(tileService: TileService) {}
    }

    class AssetsAwareActivityDelegate : PluginActivityDelegate, PluginAssetsAware {
        var attachedAssets: PluginAssets? = null
        override fun attachAssets(assets: PluginAssets) {
            attachedAssets = assets
        }
    }

    class AssetsAwareServiceDelegate : PluginServiceDelegate, PluginAssetsAware {
        var attachedAssets: PluginAssets? = null
        override fun attachAssets(assets: PluginAssets) {
            attachedAssets = assets
        }
    }

    private class FakeLookup(var records: List<InstalledPluginRecord>) : InstalledPluginLookup {
        override fun getEnabled(pluginId: String): InstalledPluginRecord? =
            records.firstOrNull { it.pluginId == pluginId && it.enabled }

        override fun listEnabled(): List<InstalledPluginRecord> =
            records.filter { it.enabled }
    }

    private fun record(
        pluginId: String = "dev.novacain.arc.test",
        sha: String = "sha-v1",
        enabled: Boolean = true,
        exportedActivities: Set<String> = emptySet(),
    ): InstalledPluginRecord {
        val manifest = ArcManifest(
            formatVersion = 2,
            id = pluginId,
            version = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            name = "Test",
            description = "",
            targets = listOf(ArcTargetSpec("com.android.systemui")),
            classLoaderMode = ClassLoaderMode.ISOLATED,
            entryClass = null,
            components = ArcComponentsSpec(
                activities = listOf(FakeActivityDelegate::class.java.name),
                services = listOf(FakeServiceDelegate::class.java.name),
                tiles = listOf(FakeTileDelegate::class.java.name),
                exportedActivities = exportedActivities,
            ),
            capabilities = setOf("activity", "service", "tile"),
            uiSchema = emptyList(),
        )
        val pkg = ArcPackage(
            manifest = manifest,
            dexFiles = listOf(ByteArray(112)),
            assets = emptyMap(),
            script = null,
            archiveSha256 = sha,
            verification = VerificationResult.Verified(devKey = true),
        )
        return InstalledPluginRecord(pluginId, enabled, File("$pluginId.arc"), pkg)
    }

    @Test
    fun lazyLoadsOnColdStartCachesClassLoaderAndReloadsOnShaChange() {
        var createCount = 0
        val loader = ArcPluginLoader(
            dexClassLoaderFactory = DexClassLoaderFactory { _, parent ->
                createCount++
                object : ClassLoader(parent) {}
            },
            sdkClassLoader = FakeActivityDelegate::class.java.classLoader!!,
        )
        val resolver = PluginProxyResolver(loader)
        val lookup = FakeLookup(listOf(record(sha = "sha-v1")))

        // Cold start: nothing in memory yet, resolver must lazily load from lookup
        val act = resolver.createActivityDelegate(lookup, "dev.novacain.arc.test", FakeActivityDelegate::class.java.name)
        assertNotNull(act)
        assertEquals(1, createCount)

        // Second call reuses cached ClassLoader
        val svc = resolver.createServiceDelegate(lookup, "dev.novacain.arc.test", FakeServiceDelegate::class.java.name)
        val tile = resolver.createTileDelegate(lookup, 0)
        assertNotNull(svc)
        assertNotNull(tile)
        assertEquals(1, createCount)

        // Undeclared component or out-of-range slot returns null
        assertNull(resolver.createActivityDelegate(lookup, "dev.novacain.arc.test", "com.example.Undeclared"))
        assertNull(resolver.createTileDelegate(lookup, 1))

        // Updated archive SHA invalidates cache and reloads
        lookup.records = listOf(record(sha = "sha-v2"))
        val act2 = resolver.createActivityDelegate(lookup, "dev.novacain.arc.test", FakeActivityDelegate::class.java.name)
        assertNotNull(act2)
        assertEquals(2, createCount)

        // Disabled plugin returns null
        lookup.records = listOf(record(sha = "sha-v2", enabled = false))
        assertNull(resolver.createActivityDelegate(lookup, "dev.novacain.arc.test", FakeActivityDelegate::class.java.name))
    }

    @Test
    fun enforcesExternalLaunchExportPolicy() {
        val loader = ArcPluginLoader(
            dexClassLoaderFactory = DexClassLoaderFactory { _, parent ->
                object : ClassLoader(parent) {}
            },
            sdkClassLoader = FakeActivityDelegate::class.java.classLoader!!,
        )
        val resolver = PluginProxyResolver(loader)
        val activityClass = FakeActivityDelegate::class.java.name

        // Default (not exported): internal launch succeeds, external launch denied
        val internalOnly = FakeLookup(listOf(record(exportedActivities = emptySet())))
        assertNotNull(resolver.createActivityDelegate(internalOnly, "dev.novacain.arc.test", activityClass, isExternalCaller = false))
        assertNull(resolver.createActivityDelegate(internalOnly, "dev.novacain.arc.test", activityClass, isExternalCaller = true))

        // Explicitly exported: external launch succeeds
        val exported = FakeLookup(listOf(record(exportedActivities = setOf(activityClass))))
        assertNotNull(resolver.createActivityDelegate(exported, "dev.novacain.arc.test", activityClass, isExternalCaller = true))

        assertFalse(PluginProxyResolver.isExternalLaunch(10200, 10200))
        assertTrue(PluginProxyResolver.isExternalLaunch(10200, 1000))
        assertTrue(PluginProxyResolver.isExternalLaunch(10200, -1))
    }

    @Test
    fun injectsPluginAssetsIntoAssetsAwareDelegatesAndChecksDeclaredServices() {
        val loader = ArcPluginLoader(
            dexClassLoaderFactory = DexClassLoaderFactory { _, parent ->
                object : ClassLoader(parent) {}
            },
            sdkClassLoader = FakeActivityDelegate::class.java.classLoader!!,
        )
        val resolver = PluginProxyResolver(loader)
        val manifest = ArcManifest(
            formatVersion = 2,
            id = "dev.novacain.arc.screen-clips",
            version = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            name = "Screen Clips",
            description = "",
            targets = listOf(ArcTargetSpec("com.novacain.arc")),
            classLoaderMode = ClassLoaderMode.ISOLATED,
            entryClass = null,
            components = ArcComponentsSpec(
                activities = listOf(AssetsAwareActivityDelegate::class.java.name),
                services = listOf(AssetsAwareServiceDelegate::class.java.name),
                exportedActivities = setOf(AssetsAwareActivityDelegate::class.java.name),
            ),
            capabilities = setOf("assets", "activity", "service", "media_projection"),
            uiSchema = emptyList(),
        )
        val pkg = ArcPackage(
            manifest = manifest,
            dexFiles = listOf(ByteArray(112)),
            assets = mapOf("strings.json" to """{"en":{"copy":"Copy"}}""".toByteArray()),
            script = null,
            archiveSha256 = "sha-clips",
            verification = VerificationResult.Verified(devKey = true),
        )
        val lookup = FakeLookup(listOf(InstalledPluginRecord("dev.novacain.arc.screen-clips", true, File("clips.arc"), pkg)))

        val act = resolver.createActivityDelegate(
            lookup,
            "dev.novacain.arc.screen-clips",
            AssetsAwareActivityDelegate::class.java.name,
            isExternalCaller = true,
        ) as AssetsAwareActivityDelegate
        assertEquals("""{"en":{"copy":"Copy"}}""", act.attachedAssets?.readText("strings.json"))

        val svc = resolver.createServiceDelegate(
            lookup,
            "dev.novacain.arc.screen-clips",
            AssetsAwareServiceDelegate::class.java.name,
        ) as AssetsAwareServiceDelegate
        assertTrue(svc.attachedAssets?.exists("strings.json") == true)

        assertNull(resolver.createServiceDelegate(lookup, "dev.novacain.arc.screen-clips", FakeServiceDelegate::class.java.name))
    }
}
