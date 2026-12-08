package com.novacain.arc.core.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootShellTest {
    @Test
    fun resolveSuBinaryUsesPathThenSystemExtFallback() {
        val fromPath = RootShell.resolveSuBinary(
            pathEnv = "/product/bin:/system_ext/bin:/system/bin",
            isExecutable = { it == "/system_ext/bin/su" },
        )
        assertEquals("/system_ext/bin/su", fromPath)

        val fromFallback = RootShell.resolveSuBinary(
            pathEnv = "/product/bin:/system/bin",
            isExecutable = { it == "/system_ext/bin/su" },
        )
        assertEquals("/system_ext/bin/su", fromFallback)

        val defaultName = RootShell.resolveSuBinary(
            pathEnv = "",
            isExecutable = { false },
        )
        assertEquals("su", defaultName)
    }

    @Test
    fun runProcessEnforcesHardTimeoutAndDestroysProcess() {
        val start = System.currentTimeMillis()
        val result = RootShell.runProcess(
            args = listOf("/bin/sh", "-c", "sleep 10"),
            timeoutMs = 200L,
        )
        val elapsed = System.currentTimeMillis() - start

        assertTrue("Expected Fail on timeout, got $result", result is RootResult.Fail)
        assertEquals(RootCause.NO_ANSWER, (result as RootResult.Fail).cause)
        assertTrue("Expected fast timeout under 3000ms, took ${elapsed}ms", elapsed < 3_000L)
    }
}
