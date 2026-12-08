package com.novacain.arc.proxy

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.novacain.arc.sdk.components.PluginActivityDelegate

class PluginActivityProxy : Activity() {
    private var delegate: PluginActivityDelegate? = null
    private var activePluginId: String? = null
    private var activeComponentClass: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pluginId = intent?.getStringExtra(PluginProxyRegistry.EXTRA_PLUGIN_ID)
        val componentClass = intent?.getStringExtra(PluginProxyRegistry.EXTRA_COMPONENT_CLASS)
        val selfUid = android.os.Process.myUid()
        val launchedUid = runCatching { launchedFromUid }.getOrElse { -1 }
        val isExternal = PluginProxyResolver.isExternalLaunch(selfUid, launchedUid)
        if (pluginId != null && componentClass != null) {
            delegate = PluginProxyRegistry.createActivityDelegate(
                this,
                pluginId,
                componentClass,
                isExternalCaller = isExternal,
            )
            if (delegate != null) {
                activePluginId = pluginId
                activeComponentClass = componentClass
            }
        }
        val active = delegate
        if (active == null) {
            finish()
            return
        }
        runCatching { active.onCreate(this, savedInstanceState) }.onFailure { finish() }
    }

    override fun onStart() {
        super.onStart()
        runCatching { delegate?.onStart(this) }
    }

    override fun onResume() {
        super.onResume()
        runCatching { delegate?.onResume(this) }
    }

    override fun onPause() {
        runCatching { delegate?.onPause(this) }
        super.onPause()
    }

    override fun onStop() {
        runCatching { delegate?.onStop(this) }
        super.onStop()
    }

    override fun onDestroy() {
        runCatching { delegate?.onDestroy(this) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val incomingPlugin = intent.getStringExtra(PluginProxyRegistry.EXTRA_PLUGIN_ID)
        val incomingComponent = intent.getStringExtra(PluginProxyRegistry.EXTRA_COMPONENT_CLASS)
        if (incomingPlugin != null && incomingPlugin != activePluginId) return
        if (incomingComponent != null && incomingComponent != activeComponentClass) return
        runCatching { delegate?.onNewIntent(this, intent) }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        runCatching { delegate?.onActivityResult(this, requestCode, resultCode, data) }
    }
}
