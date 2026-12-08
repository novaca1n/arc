package com.novacain.arc.sdk

import android.graphics.Canvas
import android.view.ViewGroup
import com.novacain.arc.sdk.services.DefaultDrawHookBus
import com.novacain.arc.sdk.services.DefaultLiquidState
import com.novacain.arc.sdk.services.DefaultSymbolResolver
import com.novacain.arc.sdk.services.DefaultTransitionCoordinator
import com.novacain.arc.sdk.services.DeviceTargetInfo
import com.novacain.arc.sdk.services.DrawHookBus
import com.novacain.arc.sdk.services.SymbolCandidate
import com.novacain.arc.sdk.services.SymbolTable
import com.novacain.arc.sdk.services.TransitionRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServicesTest {
    @Test
    fun drawHookBusOrdersByPriorityAndIsolatesErrors() {
        val errors = mutableListOf<String>()
        val bus = DefaultDrawHookBus { pluginId, _ -> errors += pluginId }
        val order = mutableListOf<String>()

        bus.register("p2", priority = 20, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                order += "p2"
                return true
            }
        })
        bus.register("bad", priority = 10, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                throw IllegalStateException("boom")
            }
        })
        val handle = bus.register("p1", priority = 5, listener = object : DrawHookBus.Listener {
            override fun onBeforeDispatchDraw(viewGroup: ViewGroup, canvas: Canvas): Boolean {
                order += "p1"
                return false
            }
        })

        val vg = object : ViewGroup(null) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {}
        }
        val canvas = Canvas()
        val suppressed = bus.dispatchBefore(vg, canvas)

        assertTrue(suppressed)
        assertEquals(listOf("p1", "p2"), order)
        assertEquals(listOf("bad"), errors)

        handle.close()
        order.clear()
        bus.dispatchBefore(vg, canvas)
        assertEquals(listOf("p2"), order)
    }

    @Test
    fun liquidStateNotifiesListenersOnChanges() {
        val state = DefaultLiquidState()
        val events = mutableListOf<Pair<String, Boolean>>()
        val sub = state.addListener { scope, active -> events += scope to active }

        state.setActive("shade", true)
        state.setActive("shade", true) // idempotent
        state.setActive("shade", false)
        sub.close()
        state.setActive("shade", true)

        assertEquals(listOf("shade" to true, "shade" to false), events)
        assertTrue(state.isActive("shade"))
    }

    private class SampleTarget {
        @Suppress("unused")
        fun targetMethod(x: Int): Int = x + 1

        @Suppress("unused")
        private val secret = 42
    }

    @Test
    fun symbolResolverMapsCandidatesAndDegradesGracefully() {
        val resolver = DefaultSymbolResolver()
        val table = SymbolTable(
            logicalName = "sample.targetMethod",
            candidatesByProfile = mapOf(
                "galaga:com.nothing.launcher:40020116" to listOf(
                    SymbolCandidate(SampleTarget::class.java.name, "targetMethod", listOf("int")),
                ),
            ),
        )
        val info = DeviceTargetInfo("galaga", "B4.1-260812", "com.nothing.launcher", 40020116L)
        val method = resolver.resolveMethod(table, SampleTarget::class.java.classLoader!!, info)
        assertNotNull(method)
        assertEquals(8, method!!.invoke(SampleTarget(), 7))

        val missingTable = SymbolTable(
            logicalName = "missing.class",
            fallbackCandidates = listOf(SymbolCandidate("com.does.not.Exist")),
        )
        assertNull(resolver.resolveClass(missingTable, SampleTarget::class.java.classLoader!!, info))
        assertTrue("missing.class" in resolver.missingSymbols())
        assertFalse("sample.targetMethod" in resolver.missingSymbols())
    }

    @Test
    fun transitionCoordinatorCoordinatesClaimsAndStaleCloses() {
        val coordinator = DefaultTransitionCoordinator()
        assertFalse(coordinator.isReturnTargetClaimed())

        val rectA = TransitionRect(10f, 20f, 30f, 40f)
        val rectB = TransitionRect(100f, 200f, 120f, 220f)

        val handleA = coordinator.claimReturnTarget("sidekey", rectA, suppressIconView = true)
        assertTrue(coordinator.isReturnTargetClaimed())
        assertTrue(coordinator.isClaimedBy("sidekey"))
        assertFalse(coordinator.isClaimedBy("arc-motion"))
        assertEquals(rectA, coordinator.activeReturnTarget()?.targetRect)

        // release with another ownerId does not clear sidekey's claim
        coordinator.release("arc-motion")
        assertTrue(coordinator.isClaimedBy("sidekey"))

        // Handoff to arc-motion; stale handleA.close() must NOT clear arc-motion's claim
        val handleB = coordinator.claimReturnTarget("arc-motion", rectB, suppressIconView = false)
        assertTrue(coordinator.isClaimedBy("arc-motion"))
        handleA.close()
        assertTrue(coordinator.isClaimedBy("arc-motion"))
        assertEquals(rectB, coordinator.activeReturnTarget()?.targetRect)

        handleB.close()
        assertFalse(coordinator.isReturnTargetClaimed())
    }
}
