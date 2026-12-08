package com.novacain.arc.runtime.loader

import android.content.Context
import com.novacain.arc.runtime.guard.Guard
import com.novacain.arc.runtime.guard.InMemoryGuardStorage
import com.novacain.arc.runtime.pkg.ArcComponentsSpec
import com.novacain.arc.runtime.pkg.ArcManifest
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcTargetSpec
import com.novacain.arc.runtime.pkg.ClassLoaderMode
import com.novacain.arc.runtime.pkg.VerificationResult
import com.novacain.arc.sdk.ArcContext
import com.novacain.arc.sdk.ArcLogger
import com.novacain.arc.sdk.ArcPlugin
import com.novacain.arc.sdk.MapPluginPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.tools.ToolProvider

class ArcPluginLoaderTest {
    class GoodPlugin : ArcPlugin {
        override fun install(context: ArcContext) {
            installedAsset = context.assets.readText("probe.txt")
        }
        companion object {
            var installedAsset: String? = null
        }
    }

    class CrashingPlugin : ArcPlugin {
        override fun install(context: ArcContext) {
            throw IllegalStateException("plugin crash")
        }
    }

    private val noopLogger = object : ArcLogger {
        override fun d(message: String) {}
        override fun i(message: String) {}
        override fun w(message: String, error: Throwable?) {}
        override fun e(message: String, error: Throwable?) {}
    }

    @Test
    fun loadsIsolatedPluginAndIsolatesCrashingPlugin() {
        val guard = Guard(InMemoryGuardStorage(), pluginLimit = 1)
        val loader = ArcPluginLoader(
            dexClassLoaderFactory = DexClassLoaderFactory { _, parent -> parent },
        )

        val goodPkg = ArcPackage(
            manifest = ArcManifest(
                formatVersion = 2,
                id = "com.example.good",
                version = "1.0",
                versionCode = 1,
                apiVersion = 1,
                name = "Good",
                description = "",
                targets = listOf(ArcTargetSpec("com.android.settings")),
                classLoaderMode = ClassLoaderMode.ISOLATED,
                entryClass = GoodPlugin::class.java.name,
                components = ArcComponentsSpec(),
                capabilities = setOf("assets"),
                uiSchema = emptyList(),
            ),
            dexFiles = listOf(ByteArray(128)),
            assets = mapOf("probe.txt" to "hello-arc".toByteArray()),
            script = null,
            archiveSha256 = "0".repeat(64),
            verification = VerificationResult.UnsignedAllowedByDevMode,
        )

        val dummyContext = Context::class.java.cast(null) ?: object : android.content.ContextWrapper(null) {}
        val outcome = loader.loadForHost(
            pkg = goodPkg,
            hostPackage = "com.android.settings",
            hostProcess = "com.android.settings",
            hostContext = dummyContext,
            hostClassLoader = javaClass.classLoader!!,
            prefs = MapPluginPrefs(),
            logger = noopLogger,
            guard = guard,
        )
        assertTrue(outcome is PluginLoadOutcome.Loaded)
        assertEquals("hello-arc", GoodPlugin.installedAsset)

        val badPkg = goodPkg.copy(
            manifest = goodPkg.manifest.copy(id = "com.example.bad", entryClass = CrashingPlugin::class.java.name),
        )
        val failOutcome = loader.loadForHost(
            pkg = badPkg,
            hostPackage = "com.android.settings",
            hostProcess = "com.android.settings",
            hostContext = dummyContext,
            hostClassLoader = javaClass.classLoader!!,
            prefs = MapPluginPrefs(),
            logger = noopLogger,
            guard = guard,
        )
        assertTrue(failOutcome is PluginLoadOutcome.Failed)
        assertFalse(guard.isPluginAllowed("com.example.bad"))
        assertTrue(guard.isPluginAllowed("com.example.good"))
    }

    @Test
    fun hostChildCompositeClassLoaderRoutesSdkBridgeFacesAndHost() {
        val dir = Files.createTempDirectory("arc-composite-cl-")
        try {
            val sdkDir = dir.resolve("sdk").also { Files.createDirectories(it) }
            val hostDir = dir.resolve("host").also { Files.createDirectories(it) }
            val pluginDir = dir.resolve("plugin").also { Files.createDirectories(it) }

            val facesSrc = sdkDir.resolve("com/novacain/arc/faces/FakeFace.java").also { Files.createDirectories(it.parent) }
            Files.writeString(facesSrc, "package com.novacain.arc.faces; public class FakeFace {}")
            val hostSrc = hostDir.resolve("com/android/systemui/plugins/clocks/FakeClockProvider.java").also { Files.createDirectories(it.parent) }
            Files.writeString(hostSrc, "package com.android.systemui.plugins.clocks; public interface FakeClockProvider {}")
            val pluginSrc = pluginDir.resolve("dev/novacain/arc/clocks/FakePluginImpl.java").also { Files.createDirectories(it.parent) }
            Files.writeString(pluginSrc, "package dev.novacain.arc.clocks; public class FakePluginImpl implements com.android.systemui.plugins.clocks.FakeClockProvider {}")

            val javac = ToolProvider.getSystemJavaCompiler()
            assertEquals(0, javac.run(null, null, null, "-d", sdkDir.toString(), facesSrc.toString()))
            assertEquals(0, javac.run(null, null, null, "-d", hostDir.toString(), hostSrc.toString()))
            assertEquals(0, javac.run(null, null, null, "-cp", hostDir.toString(), "-d", pluginDir.toString(), pluginSrc.toString()))

            val base = javaClass.classLoader!!
            val sdkLoader = object : java.net.URLClassLoader(arrayOf(sdkDir.toUri().toURL()), base) {}
            val hostLoader = object : java.net.URLClassLoader(arrayOf(hostDir.toUri().toURL()), base) {
                override fun loadClass(name: String, resolve: Boolean): Class<*> {
                    if (name.startsWith("com.novacain.arc.faces.")) {
                        throw ClassNotFoundException("Host must not provide faces: $name")
                    }
                    return super.loadClass(name, resolve)
                }
            }

            val composite = CompositeClassLoader(sdkLoader, hostLoader)
            val faceCls = composite.loadClass("com.novacain.arc.faces.FakeFace")
            assertSame(sdkLoader, faceCls.classLoader)
            val sdkCls = composite.loadClass(ArcPlugin::class.java.name)
            assertSame(ArcPlugin::class.java, sdkCls)
            val bridgeCls = composite.loadClass("com.novacain.arc.bridge.XposedBridge")
            assertSame(base.loadClass("com.novacain.arc.bridge.XposedBridge"), bridgeCls)
            val hostCls = composite.loadClass("com.android.systemui.plugins.clocks.FakeClockProvider")
            assertSame(hostLoader, hostCls.classLoader)

            val pluginLoader = java.net.URLClassLoader(arrayOf(pluginDir.toUri().toURL()), composite)
            val implCls = pluginLoader.loadClass("dev.novacain.arc.clocks.FakePluginImpl")
            assertSame(pluginLoader, implCls.classLoader)
            assertTrue(hostCls.isAssignableFrom(implCls))

            var capturedParent: ClassLoader? = null
            val arcLoader = ArcPluginLoader(
                dexClassLoaderFactory = DexClassLoaderFactory { _, parent ->
                    capturedParent = parent
                    parent
                },
                sdkClassLoader = sdkLoader,
            )
            val hostChildPkg = ArcPackage(
                manifest = ArcManifest(
                    formatVersion = 2,
                    id = "dev.novacain.arc.clocks.test",
                    version = "1.0",
                    versionCode = 1,
                    apiVersion = 1,
                    name = "Clocks Test",
                    description = "",
                    targets = listOf(ArcTargetSpec("com.android.systemui")),
                    classLoaderMode = ClassLoaderMode.HOST_CHILD,
                    entryClass = GoodPlugin::class.java.name,
                    components = ArcComponentsSpec(),
                    capabilities = setOf("hooks"),
                    uiSchema = emptyList(),
                ),
                dexFiles = listOf(ByteArray(128)),
                assets = mapOf("probe.txt" to "hello-host-child".toByteArray()),
                script = null,
                archiveSha256 = "0".repeat(64),
                verification = VerificationResult.UnsignedAllowedByDevMode,
            )
            val dummyContext = object : android.content.ContextWrapper(null) {}
            val outcome = arcLoader.loadForHost(
                pkg = hostChildPkg,
                hostPackage = "com.android.systemui",
                hostProcess = "com.android.systemui",
                hostContext = dummyContext,
                hostClassLoader = hostLoader,
                prefs = MapPluginPrefs(),
                logger = noopLogger,
                guard = Guard(InMemoryGuardStorage()),
            )
            assertTrue(outcome is PluginLoadOutcome.Loaded)
            assertTrue(capturedParent is CompositeClassLoader)
            assertSame(sdkLoader, capturedParent!!.loadClass("com.novacain.arc.faces.FakeFace").classLoader)
            assertSame(hostLoader, capturedParent!!.loadClass("com.android.systemui.plugins.clocks.FakeClockProvider").classLoader)
        } finally {
            Files.walk(dir).sorted(java.util.Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }
}
