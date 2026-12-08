package com.novacain.arc.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeApiTest {
    private class SampleObj(val value: Int) {
        private var flag = false
        private fun doubleIt(x: Int): Int = x * 2
        companion object {
            @JvmStatic
            private fun add(a: Int, b: Int): Int = a + b
        }
    }

    @Test
    fun helpersNewInstanceCallAndAdditionalFields() {
        val obj = XposedHelpers.newInstance(SampleObj::class.java, 21) as SampleObj
        assertEquals(21, obj.value)
        assertEquals(14, XposedHelpers.callMethod(obj, "doubleIt", 7))
        assertEquals(9, XposedHelpers.callStaticMethod(SampleObj::class.java, "add", 4, 5))

        XposedHelpers.setBooleanField(obj, "flag", true)
        assertTrue(XposedHelpers.getBooleanField(obj, "flag"))

        XposedHelpers.setAdditionalInstanceField(obj, "tag", "arc")
        assertEquals("arc", XposedHelpers.getAdditionalInstanceField(obj, "tag"))
        XposedHelpers.removeAdditionalInstanceField(obj, "tag")
        assertNull(XposedHelpers.getAdditionalInstanceField(obj, "tag"))
    }

    @Test
    fun methodHookParamSupportsThrowableAndResult() {
        val m = SampleObj::class.java.getDeclaredMethod("doubleIt", Int::class.javaPrimitiveType)
        val param = XC_MethodHook.MethodHookParam(m, SampleObj(1), arrayOf(3))
        assertFalse(param.hasThrowable())
        param.setThrowable(IllegalArgumentException("bad"))
        assertTrue(param.hasThrowable())
        assertTrue(param.returnEarly)

        param.setResult(99)
        assertFalse(param.hasThrowable())
        assertEquals(99, param.getResultOrThrowable())
    }
}
