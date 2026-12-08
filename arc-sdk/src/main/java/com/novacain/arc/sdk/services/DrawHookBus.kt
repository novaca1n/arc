package com.novacain.arc.sdk.services

import android.graphics.Canvas
import android.view.ViewGroup

/**
 * Coordinates multiple plugins hooking `ViewGroup.dispatchDraw` in priority order.
 */
interface DrawHookBus {
    interface Listener {
        fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean = false
        fun onAfterDispatchDraw(viewGroup: ViewGroup, canvas: Canvas) {}
    }

    fun register(pluginId: String, priority: Int = 0, listener: Listener): AutoCloseable
    fun dispatchBefore(viewGroup: ViewGroup, canvas: Canvas): Boolean
    fun dispatchAfter(viewGroup: ViewGroup, canvas: Canvas)
}

class DefaultDrawHookBus(
    private val onListenerError: (pluginId: String, Throwable) -> Unit = { _, _ -> },
) : DrawHookBus {
    private data class Entry(
        val pluginId: String,
        val priority: Int,
        val listener: DrawHookBus.Listener,
    )

    @Volatile
    private var entries: List<Entry> = emptyList()

    @Synchronized
    override fun register(pluginId: String, priority: Int, listener: DrawHookBus.Listener): AutoCloseable {
        val entry = Entry(pluginId, priority, listener)
        entries = (entries + entry).sortedBy { it.priority }
        return AutoCloseable {
            synchronized(this@DefaultDrawHookBus) {
                entries = entries.filterNot { it === entry }
            }
        }
    }

    override fun dispatchBefore(viewGroup: ViewGroup, canvas: Canvas): Boolean {
        var suppressOriginal = false
        for (entry in entries) {
            try {
                if (entry.listener.onBeforeDispatchDraw(viewGroup, canvas)) {
                    suppressOriginal = true
                }
            } catch (t: Throwable) {
                onListenerError(entry.pluginId, t)
            }
        }
        return suppressOriginal
    }

    override fun dispatchAfter(viewGroup: ViewGroup, canvas: Canvas) {
        for (entry in entries) {
            try {
                entry.listener.onAfterDispatchDraw(viewGroup, canvas)
            } catch (t: Throwable) {
                onListenerError(entry.pluginId, t)
            }
        }
    }
}
