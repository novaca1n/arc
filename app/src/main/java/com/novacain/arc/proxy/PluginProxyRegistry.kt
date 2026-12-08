package com.novacain.arc.proxy

import android.content.Context
import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.runtime.loader.ArcPluginLoader
import com.novacain.arc.runtime.loader.ZipPluginAssets
import com.novacain.arc.sdk.components.PluginActivityDelegate
import com.novacain.arc.sdk.components.PluginAssetsAware
import com.novacain.arc.sdk.components.PluginServiceDelegate
import com.novacain.arc.sdk.components.PluginTileDelegate
import java.util.concurrent.ConcurrentHashMap

interface InstalledPluginLookup {
    fun getEnabled(pluginId: String): InstalledPluginRecord?
    fun listEnabled(): List<InstalledPluginRecord>
}

private class PluginStoreLookup(private val store: PluginStore) : InstalledPluginLookup {
    override fun getEnabled(pluginId: String): InstalledPluginRecord? {
        if (!store.isEnabled(pluginId)) return null
        return store.getInstalled(pluginId)?.takeIf { it.enabled }
    }

    override fun listEnabled(): List<InstalledPluginRecord> =
        store.listInstalled().filter { it.enabled }
}

/**
 * Resolves plugin component delegates from enabled `.arc` packages without static stubs per plugin.
 * Supports cold-start lazy loading from [InstalledPluginLookup] and caches classloaders per archive SHA-256.
 */
class PluginProxyResolver(
    private val loader: ArcPluginLoader = ArcPluginLoader(),
) {
    private data class CachedLoader(
        val archiveSha256: String,
        val classLoader: ClassLoader,
    )

    private val classLoaderCache = ConcurrentHashMap<String, CachedLoader>()

    fun createActivityDelegate(
        lookup: InstalledPluginLookup,
        pluginId: String,
        className: String,
        isExternalCaller: Boolean = false,
    ): PluginActivityDelegate? {
        val record = lookup.getEnabled(pluginId) ?: return null
        val components = record.arcPackage.manifest.components
        if (!components.isActivityDeclared(className)) return null
        if (isExternalCaller && !components.isActivityExported(className)) return null
        return instantiate(record, className, PluginActivityDelegate::class.java)
    }

    fun createServiceDelegate(
        lookup: InstalledPluginLookup,
        pluginId: String,
        className: String,
    ): PluginServiceDelegate? {
        val record = lookup.getEnabled(pluginId) ?: return null
        if (className !in record.arcPackage.manifest.components.services) return null
        return instantiate(record, className, PluginServiceDelegate::class.java)
    }

    fun createTileDelegate(
        lookup: InstalledPluginLookup,
        slotIndex: Int,
    ): PluginTileDelegate? {
        if (slotIndex < 0) return null
        val tiles = lookup.listEnabled().flatMap { rec ->
            rec.arcPackage.manifest.components.tiles.map { tileClass -> rec to tileClass }
        }
        val (record, tileClass) = tiles.getOrNull(slotIndex) ?: return null
        return instantiate(record, tileClass, PluginTileDelegate::class.java)
    }

    fun evict(pluginId: String) {
        classLoaderCache.remove(pluginId)
    }

    fun clearCache() {
        classLoaderCache.clear()
    }

    private fun <T> instantiate(
        record: InstalledPluginRecord,
        className: String,
        type: Class<T>,
    ): T? = runCatching {
        val classLoader = resolveClassLoader(record)
        val instance = loader.instantiateComponent(classLoader, className)
        val casted = type.cast(instance)
        if (casted is PluginAssetsAware) {
            casted.attachAssets(ZipPluginAssets(record.arcPackage.assets))
        }
        casted
    }.getOrNull()

    private fun resolveClassLoader(record: InstalledPluginRecord): ClassLoader {
        val sha = record.arcPackage.archiveSha256
        val cached = classLoaderCache.compute(record.pluginId) { _, existing ->
            if (existing != null && existing.archiveSha256 == sha) {
                existing
            } else {
                CachedLoader(sha, loader.createClassLoader(record.arcPackage))
            }
        }
        return requireNotNull(cached).classLoader
    }

    companion object {
        /** Fail-closed: only exact match with own UID is treated as an internal launch. */
        fun isExternalLaunch(selfUid: Int, launchedFromUid: Int): Boolean =
            launchedFromUid != selfUid
    }
}

object PluginProxyRegistry {
    const val EXTRA_PLUGIN_ID = "com.novacain.arc.extra.PLUGIN_ID"
    const val EXTRA_COMPONENT_CLASS = "com.novacain.arc.extra.COMPONENT_CLASS"

    private val resolver = PluginProxyResolver()

    fun createActivityDelegate(
        context: Context,
        pluginId: String,
        className: String,
        isExternalCaller: Boolean = false,
    ): PluginActivityDelegate? =
        resolver.createActivityDelegate(
            PluginStoreLookup(PluginStore(context)),
            pluginId,
            className,
            isExternalCaller = isExternalCaller,
        )

    fun createServiceDelegate(context: Context, pluginId: String, className: String): PluginServiceDelegate? =
        resolver.createServiceDelegate(PluginStoreLookup(PluginStore(context)), pluginId, className)

    fun createTileDelegate(context: Context, slotIndex: Int): PluginTileDelegate? =
        resolver.createTileDelegate(PluginStoreLookup(PluginStore(context)), slotIndex)

    fun evictPlugin(pluginId: String) {
        resolver.evict(pluginId)
    }
}
