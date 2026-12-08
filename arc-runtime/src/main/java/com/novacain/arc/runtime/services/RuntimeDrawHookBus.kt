package com.novacain.arc.runtime.services

import android.graphics.Canvas
import android.view.ViewGroup
import com.novacain.arc.bridge.XC_MethodHook
import com.novacain.arc.bridge.XposedHelpers
import com.novacain.arc.sdk.ArcLogger
import com.novacain.arc.sdk.services.DefaultDrawHookBus
import com.novacain.arc.sdk.services.DrawHookBus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-wide [DrawHookBus] in `:arc-runtime`.
 * Lazily installs a single `ViewGroup.dispatchDraw(Canvas)` Xposed hook on the first subscriber,
 * dispatches listeners in priority order, and isolates listener failures.
 */
class RuntimeDrawHookBus @JvmOverloads constructor(
    private val logger: ArcLogger? = null,
    private val hookInstaller: ((RuntimeDrawHookBus) -> AutoCloseable?)? = null,
) : DrawHookBus {
    private val delegate = DefaultDrawHookBus { pluginId, error ->
        logger?.e("DrawHookBus listener '$pluginId' failed", error)
    }
    private val installLock = Any()
    private val activeListeners = AtomicInteger(0)

    @Volatile
    private var hookInstalled = false

    @Volatile
    private var hookHandle: AutoCloseable? = null

    override fun register(pluginId: String, priority: Int, listener: DrawHookBus.Listener): AutoCloseable {
        ensureHookInstalled()
        activeListeners.incrementAndGet()
        val sub = delegate.register(pluginId, priority, listener)
        val closed = AtomicBoolean(false)
        return AutoCloseable {
            if (closed.compareAndSet(false, true)) {
                activeListeners.decrementAndGet()
                sub.close()
            }
        }
    }

    override fun dispatchBefore(viewGroup: ViewGroup, canvas: Canvas): Boolean =
        delegate.dispatchBefore(viewGroup, canvas)

    override fun dispatchAfter(viewGroup: ViewGroup, canvas: Canvas) {
        delegate.dispatchAfter(viewGroup, canvas)
    }

    fun isHookInstalled(): Boolean = hookInstalled

    fun listenerCount(): Int = activeListeners.get()

    private fun ensureHookInstalled() {
        if (hookInstalled) return
        synchronized(installLock) {
            if (hookInstalled) return
            try {
                val installer = hookInstaller
                hookHandle = if (installer != null) {
                    installer(this)
                } else {
                    installDefaultHook()
                }
                hookInstalled = true
            } catch (t: Throwable) {
                logger?.e("Failed to install ViewGroup.dispatchDraw hook", t)
            }
        }
    }

    private fun installDefaultHook(): AutoCloseable {
        val unhook = XposedHelpers.findAndHookMethod(
            ViewGroup::class.java,
            "dispatchDraw",
            Canvas::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val vg = param.thisObject as? ViewGroup ?: return
                    val canvas = param.args.firstOrNull() as? Canvas ?: return
                    if (dispatchBefore(vg, canvas)) {
                        param.result = null
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable()) return
                    val vg = param.thisObject as? ViewGroup ?: return
                    val canvas = param.args.firstOrNull() as? Canvas ?: return
                    dispatchAfter(vg, canvas)
                }
            },
        )
        return AutoCloseable { unhook.unhook() }
    }
}
