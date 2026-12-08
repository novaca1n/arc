package com.novacain.arc.core.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootTransportTest {
    private val root = RootResult.Ok(0, "0")
    private val ok = RootResult.Ok(0, "done")
    private val unsupported = RootResult.Fail(RootCause.FLAG_UNSUPPORTED, "unknown option")

    @Test
    fun magiskKeepsCommandAndCachesProbe() {
        val calls = mutableListOf<List<String>>()
        val transport = RootTransport { args, _ -> calls += args; if (calls.size == 1) root else ok }
        assertEquals(ok, transport.execute("first", 1000))
        assertEquals(ok, transport.execute("second", 1000))
        assertEquals(
            listOf(
                listOf("su", "--mount-master", "-c", "id -u"),
                listOf("su", "--mount-master", "-c", "first"),
                listOf("su", "--mount-master", "-c", "second"),
            ),
            calls,
        )
    }

    @Test
    fun unsupportedFlagUsesGlobalNamespaceNsenter() {
        val calls = mutableListOf<List<String>>()
        val replies = ArrayDeque(listOf(unsupported, root, ok))
        val transport = RootTransport { args, _ -> calls += args; replies.removeFirst() }
        assertEquals(ok, transport.execute("echo 'quoted'; exit 7", 1000))
        assertEquals(3, calls.size)
        assertEquals(listOf("su", "-c"), calls.last().take(2))
        assertTrue(calls.last().last().contains("nsenter -t 1 -m -- /system/bin/sh -c"))
        assertTrue(calls.last().last().contains("'echo '\"'\"'quoted'\"'\"'; exit 7'"))
    }

    @Test
    fun denialTimeoutAndMissingSuDoNotFallbackOrMutate() {
        for (cause in listOf(RootCause.DENIED, RootCause.TIMEOUT, RootCause.NO_SU, RootCause.NO_ANSWER)) {
            var count = 0
            val failure = RootResult.Fail(cause, "failure")
            val transport = RootTransport { _, _ -> count++; failure }
            assertEquals(failure, transport.execute("mutation", 1000))
            assertEquals(1, count)
        }
    }

    @Test
    fun nonRootUidIsRejectedAndFailedCommandInvalidatesProbe() {
        var count = 0
        val rejected = RootTransport { _, _ -> count++; RootResult.Ok(0, "2000") }
        val result = rejected.execute("mutation", 1000)
        assertEquals(RootCause.DENIED, (result as RootResult.Fail).cause)
        assertEquals(1, count)

        val calls = mutableListOf<List<String>>()
        val replies = ArrayDeque(listOf(root, unsupported, root, ok))
        val transport = RootTransport { args, _ -> calls += args; replies.removeFirst() }
        transport.execute("first", 1000)
        assertEquals(ok, transport.execute("second", 1000))
        assertEquals("id -u", calls[2].last())
    }

    @Test
    fun recoversCleanlyAfterDeniedTimeoutOrNoAnswerOnceGrantIsGiven() {
        for (cause in listOf(RootCause.DENIED, RootCause.TIMEOUT, RootCause.NO_ANSWER)) {
            val calls = mutableListOf<List<String>>()
            val replies = ArrayDeque(
                listOf(
                    RootResult.Fail(cause, "initial $cause"),
                    root,
                    ok,
                    ok,
                ),
            )
            val transport = RootTransport { args, _ -> calls += args; replies.removeFirst() }

            val first = transport.execute("check", 1000)
            assertEquals(cause, (first as RootResult.Fail).cause)

            assertEquals(ok, transport.execute("after-grant", 1000))
            assertEquals(ok, transport.execute("cached", 1000))
            assertEquals(
                listOf(
                    listOf("su", "--mount-master", "-c", "id -u"),
                    listOf("su", "--mount-master", "-c", "id -u"),
                    listOf("su", "--mount-master", "-c", "after-grant"),
                    listOf("su", "--mount-master", "-c", "cached"),
                ),
                calls,
            )
        }
    }

    @Test
    fun commandFailedDoesNotInvalidateCachedProbe() {
        val calls = mutableListOf<List<String>>()
        val cmdFail = RootResult.Fail(RootCause.COMMAND_FAILED, "rc=1")
        val replies = ArrayDeque(listOf(root, cmdFail, ok))
        val transport = RootTransport { args, _ -> calls += args; replies.removeFirst() }

        assertEquals(cmdFail, transport.execute("failing-cmd", 1000))
        assertEquals(ok, transport.execute("next-cmd", 1000))
        assertEquals(3, calls.size)
        assertEquals("next-cmd", calls[2].last())
    }
}
