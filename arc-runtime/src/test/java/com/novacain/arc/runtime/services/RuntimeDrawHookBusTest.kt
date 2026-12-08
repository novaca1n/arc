package com.novacain.arc.runtime.services

import android.graphics.Canvas
import android.view.ViewGroup
import com.novacain.arc.sdk.ArcLogger
import com.novacain.arc.sdk.services.DrawHookBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeDrawHookBusTest {
    private class RecordingLogger : ArcLogger {
        val errors = mutableListOf<Pair<String, Throwable?>>()
        override fun d(message: String) {}
        override fun i(message: String) {}
        override fun w(message: String, error: Throwable?) {}
        override fun e(message: String, error: Throwable?) {
            errors += message to error
        }
    }

    @Test
    fun installsSingleHookLazilyAndIsolatesSubscriberErrors() {
        val logger = RecordingLogger()
        var installCount = 0
        val bus = RuntimeDrawHookBus(logger) {
            installCount++
            AutoCloseable {}
        }

        assertFalse(bus.isHookInstalled())
        assertEquals(0, installCount)
        assertEquals(0, bus.listenerCount())

        val order = mutableListOf<String>()
        val h1 = bus.register("p2", priority = 20, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                order += "before:p2"
                return true
            }

            override fun onAfterDispatchDraw(viewGroup: ViewGroup, canvas: Canvas) {
                order += "after:p2"
            }
        })
        val hBad = bus.register("bad", priority = 10, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                throw IllegalStateException("before boom")
            }

            override fun onAfterDispatchDraw(viewGroup: ViewGroup, canvas: Canvas) {
                throw IllegalStateException("after boom")
            }
        })
        val h2 = bus.register("p1", priority = 5, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                order += "before:p1"
                return false
            }

            override fun onAfterDispatchDraw(viewGroup: ViewGroup, canvas: Canvas) {
                order += "after:p1"
            }
        })

        assertTrue(bus.isHookInstalled())
        assertEquals(1, installCount)
        assertEquals(3, bus.listenerCount())

        val vg = object : ViewGroup(null) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {}
        }
        val canvas = Canvas()

        assertTrue(bus.dispatchBefore(vg, canvas))
        bus.dispatchAfter(vg, canvas)

        assertEquals(listOf("before:p1", "before:p2", "after:p1", "after:p2"), order)
        assertEquals(2, logger.errors.size)

        hBad.close()
        h1.close()
        h1.close() // idempotent close
        assertEquals(1, bus.listenerCount())

        order.clear()
        assertFalse(bus.dispatchBefore(vg, canvas))
        bus.dispatchAfter(vg, canvas)
        assertEquals(listOf("before:p1", "after:p1"), order)
        h2.close()
        assertEquals(0, bus.listenerCount())
    }
}
