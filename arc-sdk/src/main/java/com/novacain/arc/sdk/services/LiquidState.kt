package com.novacain.arc.sdk.services

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Shared coordination state for dynamic glass/liquid rendering across plugins.
 */
interface LiquidState {
    fun isActive(scope: String = DEFAULT_SCOPE): Boolean
    fun setActive(scope: String = DEFAULT_SCOPE, active: Boolean)
    fun activeScopes(): Set<String>
    fun addListener(listener: (scope: String, active: Boolean) -> Unit): AutoCloseable

    companion object {
        const val DEFAULT_SCOPE = "global"
    }
}

class DefaultLiquidState : LiquidState {
    private val scopes = ConcurrentHashMap.newKeySet<String>()
    private val listeners = CopyOnWriteArraySet<(String, Boolean) -> Unit>()

    override fun isActive(scope: String): Boolean = scope in scopes

    override fun setActive(scope: String, active: Boolean) {
        val changed = if (active) scopes.add(scope) else scopes.remove(scope)
        if (changed) {
            for (listener in listeners) listener(scope, active)
        }
    }

    override fun activeScopes(): Set<String> = scopes.toSet()

    override fun addListener(listener: (scope: String, active: Boolean) -> Unit): AutoCloseable {
        listeners += listener
        return AutoCloseable { listeners -= listener }
    }
}

/**
 * Process-wide [LiquidState] singleton backed by [System.getProperties] so isolated
 * plugin classloaders in the same host process share state without reflection.
 */
object ProcessLiquidState {
    private const val PROP_KEY = "com.novacain.arc.sdk.services.LiquidState.shared"

    @JvmStatic
    fun shared(): LiquidState {
        val props = System.getProperties()
        synchronized(props) {
            val existing = props[PROP_KEY] as? LiquidState
            if (existing != null) return existing
            val created = DefaultLiquidState()
            props[PROP_KEY] = created
            return created
        }
    }
}
