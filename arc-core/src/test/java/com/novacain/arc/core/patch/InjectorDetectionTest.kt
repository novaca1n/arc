package com.novacain.arc.core.patch

import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InjectorDetectionTest {
    @Test
    fun vectorTakesPrecedenceWhenCliIsExecutable() = runBlocking {
        val probes = mutableListOf<String>()
        val mode = InjectorDetection.detect {
            probes += it
            RootResult.Ok(0, "")
        }

        assertEquals(InjectorMode.VECTOR, mode)
        assertEquals(listOf("test -x ${InjectorDetection.VECTOR_CLI}"), probes)
    }

    @Test
    fun fallsBackToEnabledStandardLsposedModules() = runBlocking {
        val mode = InjectorDetection.detect { command ->
            if (command.startsWith("test -x ")) {
                RootResult.Ok(1, "")
            } else {
                for (id in listOf("zygisk_lsposed", "riru_lsposed", "lsposed")) {
                    assertTrue(command.contains("/$id/module.prop"))
                    assertTrue(command.contains("test ! -e /data/adb/modules/$id/disable"))
                    assertTrue(command.contains("test ! -e /data/adb/modules/$id/remove"))
                }
                RootResult.Ok(0, "")
            }
        }

        assertEquals(InjectorMode.LSPOSED, mode)
    }

    @Test
    fun missingOrInaccessibleFrameworksStayUnavailable() = runBlocking {
        assertEquals(InjectorMode.UNAVAILABLE, InjectorDetection.detect { RootResult.Ok(1, "") })
        assertEquals(
            InjectorMode.UNAVAILABLE,
            InjectorDetection.detect { RootResult.Fail(RootCause.DENIED, "denied") },
        )
    }
}
