package com.novacain.arc.core.patch

import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootTransport
import com.novacain.arc.runtime.guard.Guard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatcherKillSwitchTest {
    private val rootOk = RootResult.Ok(0, "0")

    @Test
    fun readsActiveSystemServerKillSwitchWithReasonViaRootTransport() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = RootTransport { args, _ ->
            val cmd = args.last()
            commands += cmd
            if (cmd == "id -u") {
                rootOk
            } else {
                RootResult.Ok(0, "===status\ndisabled\n===reason\n1700000000000\nSideKey crash")
            }
        }

        val status = Patcher.systemServerKillSwitchStatus(transport)
        assertEquals(
            SystemServerKillSwitchStatus(active = true, reason = "1700000000000\nSideKey crash"),
            status,
        )
        assertTrue(commands.last().contains(Guard.systemServerKillSwitchPath()))
        assertTrue(commands.last().contains(Guard.systemServerKillSwitchReasonPath()))
    }

    @Test
    fun readsInactiveKillSwitchAndClearsFilesViaRootTransport() = runBlocking {
        val commands = mutableListOf<String>()
        val transport = RootTransport { args, _ ->
            val cmd = args.last()
            commands += cmd
            if (cmd == "id -u") rootOk else RootResult.Ok(0, "===status\n\n===reason\n")
        }

        val status = Patcher.systemServerKillSwitchStatus(transport)
        assertEquals(SystemServerKillSwitchStatus(active = false, reason = null), status)

        assertTrue(Patcher.clearSystemServerKillSwitch(transport))
        val rmCmd = commands.last()
        assertTrue(rmCmd.startsWith("rm -f "))
        assertTrue(rmCmd.contains(Guard.systemServerKillSwitchPath()))
        assertTrue(rmCmd.contains("${Guard.systemServerKillSwitchPath()}.bak"))
        assertTrue(rmCmd.contains(Guard.systemServerKillSwitchReasonPath()))
        assertTrue(rmCmd.contains("${Guard.systemServerKillSwitchReasonPath()}.bak"))
    }

    @Test
    fun returnsNullAndFalseWhenRootUnavailable() = runBlocking {
        val transport = RootTransport { _, _ -> RootResult.Fail(RootCause.DENIED, "denied") }
        assertNull(Patcher.systemServerKillSwitchStatus(transport))
        assertFalse(Patcher.clearSystemServerKillSwitch(transport))
    }
}
