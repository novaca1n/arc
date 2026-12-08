package com.novacain.arc.bridge

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Member

class BridgeRegistryTest {
    private class StubBackend(val tag: String) : BridgeBackend {
        override fun hookMethod(hookMethod: Member, callback: XC_MethodHook): XC_MethodHook.Unhook {
            throw UnsupportedOperationException(tag)
        }

        override fun hookAllMethods(hookClass: Class<*>, methodName: String, callback: XC_MethodHook): MutableSet<XC_MethodHook.Unhook> =
            mutableSetOf()

        override fun hookAllConstructors(hookClass: Class<*>, callback: XC_MethodHook): MutableSet<XC_MethodHook.Unhook> =
            mutableSetOf()

        override fun invokeOriginalMethod(method: Member, thisObject: Any?, args: Array<Any?>?): Any? = null

        override fun log(message: String?) {}

        override fun log(throwable: Throwable?) {}
    }

    @After
    fun tearDown() {
        BridgeRegistry.setBackend(null)
    }

    @Test
    fun installIfAbsentIsIdempotentAndDoesNotOverwriteExistingBackend() {
        BridgeRegistry.setBackend(null)
        val first = StubBackend("first")
        val second = StubBackend("second")

        assertFalse(BridgeRegistry.installIfAbsent(null))
        assertTrue(BridgeRegistry.installIfAbsent(first))
        assertSame(first, BridgeRegistry.getBackend())

        assertFalse(BridgeRegistry.installIfAbsent(second))
        assertSame(first, BridgeRegistry.getBackend())
    }
}
