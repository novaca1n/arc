package com.novacain.arc.ui

import com.novacain.arc.core.patch.PatchOutcome
import com.novacain.arc.core.patch.Patcher
import com.novacain.arc.core.patch.RootModuleInstaller
import com.novacain.arc.core.patch.SystemServerKillSwitchStatus
import com.novacain.arc.core.patch.WindowBlurModuleStatus
import com.novacain.arc.runtime.guard.SafeModeEvent
import com.novacain.arc.ui.state.HomeGateway
import com.novacain.arc.ui.state.HomeSnapshot
import com.novacain.arc.ui.state.HomeViewModel
import com.novacain.arc.ui.state.InstalledDiagnosticEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeViewModelTest {

    private class FakeHomeGateway : HomeGateway {
        var patchEnabled: Boolean? = false
        var hooksAlive: Boolean = false
        var safeModeEvents: List<SafeModeEvent> = listOf(
            SafeModeEvent("com.android.systemui", 3, null, "IllegalStateException"),
        )
        var killSwitch: SystemServerKillSwitchStatus? = SystemServerKillSwitchStatus(
            active = true,
            reason = "watchdog",
        )
        var blurStatus: WindowBlurModuleStatus? = WindowBlurModuleStatus(
            blurPropEnabled = false,
            arcModuleInstalled = false,
            arcModuleVersion = null,
            legacyModuleIds = listOf("ntweaker-blur"),
            availableInstaller = RootModuleInstaller.MAGISK,
        )

        override suspend fun loadSnapshot(): HomeSnapshot = HomeSnapshot(
            deviceLine = "Nothing OS · B4.1-260812-1729",
            versionLine = "v0.1.0 · novaca1n",
            compatibilityWarning = null,
            patchEnabled = patchEnabled,
            hooksAlive = hooksAlive,
            installedCount = 2,
            activeCount = 1,
            availableUpdatesCount = 1,
            safeModeEvents = safeModeEvents,
            systemServerKillSwitch = killSwitch,
            windowBlurStatus = blurStatus,
            installedDiagnostics = listOf(
                InstalledDiagnosticEntry("dev.novacain.arc.glass", "1.0.0", true, "abc123"),
            ),
        )

        override suspend fun runPatch(onStep: suspend (String) -> Unit): PatchOutcome {
            onStep("Module enabled in Vector")
            onStep("Scope set")
            patchEnabled = true
            hooksAlive = true
            return PatchOutcome.SUCCESS
        }

        override suspend fun runUnpatch(onStep: suspend (String) -> Unit): PatchOutcome {
            onStep("Module disabled in Vector")
            patchEnabled = false
            hooksAlive = false
            return PatchOutcome.SUCCESS
        }

        override suspend fun restartSystemUi(): Boolean = true

        override suspend fun restartHosts(packages: List<String>): Boolean = true

        override suspend fun clearSafeMode(packages: List<String>): Boolean {
            safeModeEvents = emptyList()
            return true
        }

        override suspend fun clearSystemServerKillSwitch(): Boolean {
            killSwitch = SystemServerKillSwitchStatus(active = false, reason = null)
            return true
        }

        override suspend fun installOrMigrateWindowBlur(): Result<String> {
            blurStatus = WindowBlurModuleStatus(
                blurPropEnabled = false,
                arcModuleInstalled = true,
                arcModuleVersion = "v1.0",
                legacyModuleIds = emptyList(),
                availableInstaller = RootModuleInstaller.MAGISK,
            )
            return Result.success("arc: Window Blur installed")
        }
    }

    @Test
    fun refreshPatchUnpatchAndRecoveryFlow() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vm = HomeViewModel(FakeHomeGateway(), TestScope(dispatcher))

        vm.refresh()
        advanceUntilIdle()

        assertEquals(false, vm.state.value.patchEnabled)
        assertEquals(1, vm.state.value.safeModeEvents.size)
        assertTrue(vm.state.value.systemServerKillSwitch?.active == true)
        assertEquals(listOf("ntweaker-blur"), vm.state.value.windowBlurStatus?.legacyModuleIds)

        vm.patch()
        advanceUntilIdle()
        assertEquals(true, vm.state.value.patchEnabled)
        assertTrue(vm.state.value.hooksAlive)
        assertTrue(vm.state.value.patchDialogDone)
        assertEquals(listOf("Module enabled in Vector", "Scope set"), vm.state.value.patchLog)

        vm.dismissPatchDialog()
        assertNull(vm.state.value.patchDialogTitle)

        vm.clearSafeMode()
        vm.clearSystemServerKillSwitch()
        vm.installOrMigrateWindowBlur()
        advanceUntilIdle()
        assertTrue(vm.state.value.safeModeEvents.isEmpty())
        assertFalse(vm.state.value.systemServerKillSwitch?.active == true)
        assertTrue(vm.state.value.windowBlurStatus?.arcModuleInstalled == true)
        assertTrue(vm.state.value.windowBlurStatus?.legacyModuleIds?.isEmpty() == true)

        val diag = vm.buildDiagnosticsReport()
        assertTrue(diag.contains("Nothing OS · B4.1-260812-1729"))
        assertTrue(diag.contains("dev.novacain.arc.glass (1.0.0) enabled=true sha256=abc123"))

        vm.unpatch()
        advanceUntilIdle()
        assertEquals(false, vm.state.value.patchEnabled)
        assertFalse(vm.state.value.hooksAlive)
    }

    @Test
    fun rootBadgeUpdatesBeforeManualSetupCompletes() = runTest {
        val finish = CompletableDeferred<Unit>()
        val fake = FakeHomeGateway().apply { patchEnabled = null }
        val gateway = object : HomeGateway by fake {
            override suspend fun runPatch(onStep: suspend (String) -> Unit): PatchOutcome {
                onStep(Patcher.ROOT_GRANTED_STEP)
                finish.await()
                return PatchOutcome.MANUAL_SETUP
            }
        }
        val vm = HomeViewModel(gateway, this)
        vm.patch()
        runCurrent()

        assertTrue(vm.state.value.rootGranted)
        assertTrue(vm.state.value.busy)
        assertNull(vm.state.value.patchEnabled)

        finish.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.state.value.rootGranted)
        assertEquals("Manage in LSPosed", vm.state.value.patchDialogTitle)
        assertNull(vm.state.value.patchSucceeded)
    }

    @Test
    fun busyAlwaysResetsInFinallyOnExceptionAndLocalSnapshotPopulatesImmediately() = runTest {
        val throwingGateway = object : HomeGateway {
            override fun loadLocalSnapshot(): HomeSnapshot = HomeSnapshot(
                deviceLine = "Nothing OS · B4.1-260812-1729",
                versionLine = "v0.1.0-alpha1 · novaca1n",
                compatibilityWarning = null,
                patchEnabled = null,
                hooksAlive = false,
                installedCount = 0,
                activeCount = 0,
                availableUpdatesCount = 0,
                safeModeEvents = emptyList(),
                systemServerKillSwitch = null,
                windowBlurStatus = null,
                installedDiagnostics = emptyList(),
            )

            override suspend fun loadSnapshot(): HomeSnapshot = loadLocalSnapshot()
            override suspend fun runPatch(onStep: suspend (String) -> Unit): PatchOutcome = error("root boom")
            override suspend fun runUnpatch(onStep: suspend (String) -> Unit): PatchOutcome = error("unpatch boom")
            override suspend fun restartSystemUi(): Boolean = error("restart boom")
            override suspend fun restartHosts(packages: List<String>): Boolean = false
            override suspend fun clearSafeMode(packages: List<String>): Boolean = false
            override suspend fun clearSystemServerKillSwitch(): Boolean = false
            override suspend fun installOrMigrateWindowBlur(): Result<String> = error("blur boom")
        }

        val dispatcher = StandardTestDispatcher(testScheduler)
        val vm = HomeViewModel(throwingGateway, TestScope(dispatcher))

        vm.refresh()
        assertEquals("Nothing OS · B4.1-260812-1729", vm.state.value.deviceLine)

        vm.patch()
        advanceUntilIdle()
        assertFalse(vm.state.value.busy)
        assertTrue(vm.state.value.patchDialogDone)
        assertEquals(false, vm.state.value.patchSucceeded)
        assertTrue(vm.state.value.patchLog.contains("root boom"))
        vm.dismissPatchDialog()

        vm.installOrMigrateWindowBlur()
        advanceUntilIdle()
        assertFalse(vm.state.value.busy)
        assertEquals("blur boom", vm.state.value.snackbarMessage)
    }
}
