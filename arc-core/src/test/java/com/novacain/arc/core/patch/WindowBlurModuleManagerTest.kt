package com.novacain.arc.core.patch

import com.novacain.arc.core.root.RootCause
import com.novacain.arc.core.root.RootResult
import com.novacain.arc.core.root.RootTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WindowBlurModuleManagerTest {
    private val rootOk = RootResult.Ok(0, "0")

    @Test
    fun parsesStatusForEnabledRebootNeededAndLegacyModules() {
        val parsed = WindowBlurModuleManager.parseStatus(
            """
            ===prop
            0
            ===arc
            installed
            version=v1.0
            ===legacy
            ntweaker-blur
            ntweaker_window_blur
            ===installer
            ksud
            """.trimIndent(),
        )
        assertFalse(parsed.blurPropEnabled)
        assertTrue(parsed.arcModuleInstalled)
        assertTrue(parsed.needsReboot)
        assertEquals("v1.0", parsed.arcModuleVersion)
        assertEquals(listOf("ntweaker-blur", "ntweaker_window_blur"), parsed.legacyModuleIds)
        assertEquals(RootModuleInstaller.KERNELSU, parsed.availableInstaller)

        val active = WindowBlurModuleManager.parseStatus(
            """
            ===prop
            1
            ===arc
            installed
            system_prop_ok
            version=v1.0
            ===legacy
            ===installer
            magisk
            """.trimIndent(),
        )
        assertTrue(active.blurPropEnabled)
        assertTrue(active.arcSystemPropValid)
        assertFalse(active.arcPendingUpdate)
        assertFalse(active.needsReboot)
        assertEquals(RootModuleInstaller.MAGISK, active.availableInstaller)
    }

    @Test
    fun parsesPendingUpdateMissingSystemPropAndNonNtweakerLegacyModules() {
        val stagedBroken = WindowBlurModuleManager.parseStatus(
            """
            ===prop
            1
            ===arc
            installed
            pending_update
            system_prop_missing
            version=v1.0
            ===legacy
            custom_blur_mod
            arc-window-blur
            custom_blur_mod
            ===installer
            magisk
            """.trimIndent(),
        )
        assertTrue(stagedBroken.arcModuleInstalled)
        assertTrue(stagedBroken.arcPendingUpdate)
        assertFalse(stagedBroken.arcSystemPropValid)
        assertTrue(stagedBroken.needsReboot)
        assertEquals(listOf("custom_blur_mod"), stagedBroken.legacyModuleIds)
    }

    @Test
    fun buildsInstallerCommandsForMagiskKsuApatchAndLegacyMigration() {
        val magiskCmd = WindowBlurModuleManager.installCommand(
            "/data/local/tmp/arc-window-blur.zip",
            RootModuleInstaller.MAGISK,
            legacyModuleIdsToRemove = listOf("ntweaker-blur"),
        )
        assertTrue(magiskCmd.contains("magisk --install-module '/data/local/tmp/arc-window-blur.zip'"))
        assertTrue(magiskCmd.contains("/system_ext/bin/magisk --install-module '/data/local/tmp/arc-window-blur.zip'"))
        assertTrue(magiskCmd.contains("touch /data/adb/modules/ntweaker-blur/remove"))

        val ksuCmd = WindowBlurModuleManager.installCommand("/tmp/blur.zip", RootModuleInstaller.KERNELSU)
        assertTrue(ksuCmd.contains("ksud module install '/tmp/blur.zip'"))

        val apatchCmd = WindowBlurModuleManager.installCommand("/tmp/blur.zip", RootModuleInstaller.APATCH)
        assertTrue(apatchCmd.contains("apd module install '/tmp/blur.zip'"))

        try {
            WindowBlurModuleManager.removeCommand("../escape")
            fail("Expected invalid moduleId rejection")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun installAutoSelectsDetectedInstallerAndMigratesLegacyViaRootTransport() = runBlocking {
        val executed = mutableListOf<String>()
        val transport = RootTransport { args, _ ->
            val cmd = args.last()
            executed += cmd
            when {
                cmd == "id -u" -> rootOk
                cmd.contains("===prop") -> RootResult.Ok(
                    0,
                    "===prop\n0\n===arc\n===legacy\nntweaker-blur\n===installer\napd",
                )
                else -> RootResult.Ok(0, "ok")
            }
        }

        val res = WindowBlurModuleManager.install("/data/user/0/com.novacain.arc/cache/arc-window-blur.zip", true, transport)
        assertTrue(res is RootResult.Ok)
        val installExec = executed.last()
        assertTrue(installExec.contains("apd module install"))
        assertTrue(installExec.contains("touch /data/adb/modules/ntweaker-blur/remove"))
    }

    @Test
    fun checkStatusIncludesSystemExtMagiskFallbackInProbeCommand() = runBlocking {
        var capturedCmd = ""
        val transport = RootTransport { args, _ ->
            val cmd = args.last()
            if (cmd == "id -u") rootOk else {
                capturedCmd = cmd
                RootResult.Ok(0, "===prop\n0\n===arc\n===legacy\n===installer\nmagisk")
            }
        }
        val status = WindowBlurModuleManager.checkStatus(transport)
        assertEquals(RootModuleInstaller.MAGISK, status?.availableInstaller)
        assertTrue(capturedCmd.contains("/system_ext/bin/magisk"))
        assertTrue(capturedCmd.contains("/data/adb/modules_update"))
        assertTrue(capturedCmd.contains("disable"))
        assertTrue(capturedCmd.contains("ro.surface_flinger.supports_background_blur"))
        assertTrue(capturedCmd.contains("system_prop_missing"))
    }

    @Test
    fun returnsNullWhenRootDenied() = runBlocking {
        val transport = RootTransport { _, _ -> RootResult.Fail(RootCause.DENIED, "denied") }
        assertNull(WindowBlurModuleManager.checkStatus(transport))
    }
}
