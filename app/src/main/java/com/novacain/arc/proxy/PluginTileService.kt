package com.novacain.arc.proxy

import android.service.quicksettings.TileService
import com.novacain.arc.sdk.components.PluginTileDelegate

abstract class BasePluginTileService(private val slotIndex: Int) : TileService() {
    private var delegate: PluginTileDelegate? = null

    private fun resolveDelegate(refresh: Boolean = false): PluginTileDelegate? {
        val current = if (refresh || delegate == null) {
            PluginProxyRegistry.createTileDelegate(this, slotIndex)
        } else {
            delegate
        }
        delegate = current
        return current
    }

    override fun onTileAdded() {
        runCatching { resolveDelegate(refresh = true)?.onTileAdded(this) }
    }

    override fun onStartListening() {
        runCatching { resolveDelegate(refresh = true)?.onStartListening(this) }
    }

    override fun onStopListening() {
        runCatching { delegate?.onStopListening(this) }
    }

    override fun onClick() {
        runCatching { resolveDelegate()?.onClick(this) }
    }

    override fun onTileRemoved() {
        runCatching { delegate?.onTileRemoved(this) }
        delegate = null
    }
}

class PluginTileSlot0 : BasePluginTileService(0)
class PluginTileSlot1 : BasePluginTileService(1)
