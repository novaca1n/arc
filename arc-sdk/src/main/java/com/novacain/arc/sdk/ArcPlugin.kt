package com.novacain.arc.sdk

/**
 * Primary entry contract implemented by `.arc` plugins.
 */
interface ArcPlugin {
    fun install(context: ArcContext)

    fun onPrefsChanged(key: String?, prefs: PluginPrefs) {}
}
