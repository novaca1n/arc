package com.novacain.arc.runtime.loader

import android.content.Context
import com.novacain.arc.runtime.guard.Guard
import com.novacain.arc.runtime.pkg.ArcManifestParser
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ClassLoaderMode
import com.novacain.arc.sdk.ArcContext
import com.novacain.arc.sdk.ArcLogger
import com.novacain.arc.sdk.ArcPlugin
import com.novacain.arc.sdk.PluginAssets
import com.novacain.arc.sdk.PluginPrefs
import com.novacain.arc.sdk.services.ArcServices
import com.novacain.arc.sdk.services.DefaultArcServices
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

fun interface DexClassLoaderFactory {
    fun create(dexBuffers: List<ByteArray>, parent: ClassLoader): ClassLoader
}

object AndroidInMemoryDexClassLoaderFactory : DexClassLoaderFactory {
    override fun create(dexBuffers: List<ByteArray>, parent: ClassLoader): ClassLoader {
        val buffers = dexBuffers.map { ByteBuffer.wrap(it) }.toTypedArray()
        return InMemoryDexClassLoader(buffers, parent)
    }
}

data class LoadedPlugin(
    val pluginId: String,
    val instance: ArcPlugin?,
    val classLoader: ClassLoader?,
    val packageData: ArcPackage,
)

sealed interface PluginLoadOutcome {
    data class Loaded(val plugin: LoadedPlugin) : PluginLoadOutcome
    data class Skipped(val pluginId: String, val reason: String) : PluginLoadOutcome
    data class Failed(val pluginId: String, val error: Throwable) : PluginLoadOutcome
}

class ArcPluginLoader(
    private val dexClassLoaderFactory: DexClassLoaderFactory = AndroidInMemoryDexClassLoaderFactory,
    private val sdkClassLoader: ClassLoader = ArcPlugin::class.java.classLoader!!,
) {
    fun loadForHost(
        pkg: ArcPackage,
        hostPackage: String,
        hostProcess: String,
        hostContext: Context,
        hostClassLoader: ClassLoader,
        prefs: PluginPrefs,
        logger: ArcLogger,
        guard: Guard,
        services: ArcServices = DefaultArcServices(),
    ): PluginLoadOutcome {
        val manifest = pkg.manifest
        val target = manifest.targetFor(hostPackage)
            ?: return PluginLoadOutcome.Skipped(manifest.id, "Host '$hostPackage' is not in targets")

        if (hostPackage == ArcManifestParser.SYSTEM_SERVER_PACKAGE) {
            if (!target.allowSystemServer || ArcManifestParser.CAPABILITY_SYSTEM_SERVER !in manifest.capabilities) {
                return PluginLoadOutcome.Skipped(manifest.id, "Missing allowSystemServer/system_server capability")
            }
            if (!guard.isSystemServerAllowed()) {
                return PluginLoadOutcome.Skipped(manifest.id, "system_server kill-switch is active")
            }
        }

        if (!guard.isPluginAllowed(manifest.id)) {
            return PluginLoadOutcome.Skipped(manifest.id, "Disabled by per-plugin Guard")
        }

        if (pkg.dexFiles.isEmpty()) {
            return PluginLoadOutcome.Loaded(
                LoadedPlugin(manifest.id, instance = null, classLoader = null, packageData = pkg),
            )
        }

        val entryClass = manifest.entryClassFor(hostPackage)
            ?: return PluginLoadOutcome.Failed(
                manifest.id,
                IllegalStateException("No entryClass resolved for host '$hostPackage'"),
            )

        val parentLoader = when (manifest.classLoaderMode) {
            ClassLoaderMode.ISOLATED -> sdkClassLoader
            ClassLoaderMode.HOST_CHILD -> CompositeClassLoader(sdkClassLoader, hostClassLoader)
        }

        return try {
            val loader = dexClassLoaderFactory.create(pkg.dexFiles, parentLoader)
            val pluginClass = loader.loadClass(entryClass).asSubclass(ArcPlugin::class.java)
            val instance = pluginClass.getDeclaredConstructor().newInstance()
            val context = RuntimeArcContext(
                pluginId = manifest.id,
                hostPackage = hostPackage,
                hostProcess = hostProcess,
                hostContext = hostContext,
                hostClassLoader = hostClassLoader,
                prefs = prefs,
                assets = ZipPluginAssets(pkg.assets),
                logger = logger,
                services = services,
            )
            instance.install(context)
            prefs.registerListener { key ->
                runCatching { instance.onPrefsChanged(key, prefs) }
                    .onFailure { logger.e("onPrefsChanged failed for ${manifest.id}", it) }
            }
            PluginLoadOutcome.Loaded(LoadedPlugin(manifest.id, instance, loader, pkg))
        } catch (t: Throwable) {
            guard.recordPluginFailure(manifest.id, t, disableImmediately = true)
            logger.e("Plugin '${manifest.id}' failed in '$hostPackage'", t)
            PluginLoadOutcome.Failed(manifest.id, t)
        }
    }

    fun createClassLoader(
        pkg: ArcPackage,
        hostClassLoader: ClassLoader = sdkClassLoader,
    ): ClassLoader {
        val parentLoader = when (pkg.manifest.classLoaderMode) {
            ClassLoaderMode.ISOLATED -> sdkClassLoader
            ClassLoaderMode.HOST_CHILD -> CompositeClassLoader(sdkClassLoader, hostClassLoader)
        }
        return dexClassLoaderFactory.create(pkg.dexFiles, parentLoader)
    }

    fun instantiateComponent(
        classLoader: ClassLoader,
        componentClass: String,
    ): Any = classLoader.loadClass(componentClass).getDeclaredConstructor().newInstance()

    fun instantiateComponent(
        pkg: ArcPackage,
        componentClass: String,
        hostClassLoader: ClassLoader = sdkClassLoader,
    ): Any = instantiateComponent(createClassLoader(pkg, hostClassLoader), componentClass)
}

private class RuntimeArcContext(
    override val pluginId: String,
    override val hostPackage: String,
    override val hostProcess: String,
    override val hostContext: Context,
    override val hostClassLoader: ClassLoader,
    override val prefs: PluginPrefs,
    override val assets: PluginAssets,
    override val logger: ArcLogger,
    override val services: ArcServices,
) : ArcContext {
    override val arcOptions: Map<String, Map<String, String>>
        get() = prefs.getArcOptions()
}
