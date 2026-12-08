package com.novacain.arc.sdk

import android.content.Context
import com.novacain.arc.sdk.services.ArcServices

/**
 * Execution context passed to [ArcPlugin.install].
 */
interface ArcContext {
    val pluginId: String
    val hostPackage: String
    val hostProcess: String
    val hostContext: Context
    val hostClassLoader: ClassLoader
    val prefs: PluginPrefs
    val assets: PluginAssets
    val logger: ArcLogger
    val services: ArcServices
    val arcOptions: Map<String, Map<String, String>>
        get() = emptyMap()
}
