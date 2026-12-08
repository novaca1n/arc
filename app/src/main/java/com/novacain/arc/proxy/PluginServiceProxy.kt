package com.novacain.arc.proxy

import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import com.novacain.arc.sdk.components.PluginServiceDelegate

class PluginServiceProxy : Service() {
    private var delegate: PluginServiceDelegate? = null
    private var activePluginId: String? = null
    private var activeComponentClass: String? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val pluginId = intent?.getStringExtra(PluginProxyRegistry.EXTRA_PLUGIN_ID)
        val componentClass = intent?.getStringExtra(PluginProxyRegistry.EXTRA_COMPONENT_CLASS)
        if (delegate == null && pluginId != null && componentClass != null) {
            delegate = PluginProxyRegistry.createServiceDelegate(this, pluginId, componentClass)
            if (delegate != null) {
                activePluginId = pluginId
                activeComponentClass = componentClass
                runCatching { delegate?.onCreate(this) }.onFailure { delegate = null }
            }
        } else if (delegate != null && pluginId != null &&
            (pluginId != activePluginId || (componentClass != null && componentClass != activeComponentClass))
        ) {
            return START_NOT_STICKY
        }
        val active = delegate
        if (active == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return runCatching { active.onStartCommand(this, intent, flags, startId) }
            .getOrElse {
                stopSelf(startId)
                START_NOT_STICKY
            }
    }

    override fun onBind(intent: Intent?): IBinder? {
        val pluginId = intent?.getStringExtra(PluginProxyRegistry.EXTRA_PLUGIN_ID)
        val componentClass = intent?.getStringExtra(PluginProxyRegistry.EXTRA_COMPONENT_CLASS)
        if (delegate == null && pluginId != null && componentClass != null) {
            delegate = PluginProxyRegistry.createServiceDelegate(this, pluginId, componentClass)
            if (delegate != null) {
                activePluginId = pluginId
                activeComponentClass = componentClass
                runCatching { delegate?.onCreate(this) }.onFailure { delegate = null }
            }
        } else if (delegate != null && pluginId != null &&
            (pluginId != activePluginId || (componentClass != null && componentClass != activeComponentClass))
        ) {
            return null
        }
        return runCatching { delegate?.onBind(this, intent) }.getOrNull()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runCatching { delegate?.onConfigurationChanged(this, newConfig) }
    }

    override fun onDestroy() {
        runCatching { delegate?.onDestroy(this) }
        delegate = null
        super.onDestroy()
    }
}
