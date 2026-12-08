package com.novacain.arc.core.ipc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsAccessTest {
    private val sysUiPlugin = PluginAccessEntry(
        pluginId = "com.novacain.arc.plugin.clock",
        enabled = true,
        targetPackages = setOf("com.android.systemui"),
    )

    private val disabledPlugin = PluginAccessEntry(
        pluginId = "com.novacain.arc.plugin.disabled",
        enabled = false,
        targetPackages = setOf("com.android.systemui"),
    )

    @Test
    fun enforcesMethodCallAclAndPluginIsolation() {
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_ALIVE, "com.android.systemui"))
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_PLUGINS_FOR_HOST, "com.nothing.launcher"))
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_GUARD_SAFE_MODE, "android"))
        assertFalse(PrefsAccess.allowsCall(PrefsAccess.METHOD_ALIVE, "com.example.evil"))
        assertFalse(PrefsAccess.allowsCall("unknownMethod", "com.android.systemui"))
        assertFalse(PrefsAccess.allowsCall(PrefsAccess.METHOD_ALIVE, null))

        // Dynamic registered host is allowed
        assertTrue(
            PrefsAccess.allowsCall(
                PrefsAccess.METHOD_PLUGINS_FOR_HOST,
                "com.custom.host",
                registeredHosts = setOf("com.custom.host"),
            ),
        )
    }

    @Test
    fun isolatesPluginPrefsBlobsAndPackagesByTargetAndEnabledState() {
        val pid = sysUiPlugin.pluginId
        assertTrue(PrefsAccess.allowsPluginPrefs(pid, "com.android.systemui", sysUiPlugin))
        assertTrue(PrefsAccess.allowsPluginPrefs(pid, PrefsAccess.CORE_PACKAGE, sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPrefs(pid, "com.nothing.launcher", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPrefs(pid, "com.example.evil", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPrefs(pid, null, sysUiPlugin))

        assertTrue(PrefsAccess.allowsPluginBlob(pid, "wallpaper.png", "com.android.systemui", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginBlob(pid, "../secret", "com.android.systemui", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPackage(pid, "com.nothing.launcher", sysUiPlugin))

        // Disabled plugin is blocked for hosts, still readable by core app
        assertFalse(PrefsAccess.allowsPluginPrefs(disabledPlugin.pluginId, "com.android.systemui", disabledPlugin))
        assertTrue(PrefsAccess.allowsPluginPrefs(disabledPlugin.pluginId, PrefsAccess.CORE_PACKAGE, disabledPlugin))
    }

    @Test
    fun enforcesBlobAndPrefWriteAclAndCrossPluginIsolation() {
        val pid = sysUiPlugin.pluginId
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_DELETE_BLOB, "com.android.systemui"))
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_PUT_PREF, "com.android.systemui"))
        assertFalse(PrefsAccess.allowsCall(PrefsAccess.METHOD_DELETE_BLOB, "com.example.evil"))
        assertFalse(PrefsAccess.allowsCall(PrefsAccess.METHOD_PUT_PREF, "com.example.evil"))

        // Allowed for declared target & core
        assertTrue(PrefsAccess.allowsPluginBlobWrite(pid, "clock_shot", "com.android.systemui", sysUiPlugin))
        assertTrue(PrefsAccess.allowsPluginPrefWrite(pid, "widgets_stamp", "com.android.systemui", sysUiPlugin))
        assertTrue(PrefsAccess.allowsPluginBlobWrite(pid, "depth_cutout", PrefsAccess.CORE_PACKAGE, sysUiPlugin))

        // Blocked for other host packages or mismatched pluginId
        assertFalse(PrefsAccess.allowsPluginBlobWrite(pid, "clock_shot", "com.nothing.launcher", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPrefWrite(pid, "widgets_stamp", "com.nothing.launcher", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginBlobWrite("dev.novacain.arc.other", "clock_shot", "com.android.systemui", sysUiPlugin))

        // Invalid keys rejected
        assertFalse(PrefsAccess.allowsPluginBlobWrite(pid, "../escape", "com.android.systemui", sysUiPlugin))
        assertFalse(PrefsAccess.allowsPluginPrefWrite(pid, "bad/key", "com.android.systemui", sysUiPlugin))
    }

    @Test
    fun resolvesSystemUidAndEnforcesSystemServerManifestCapability() {
        assertEquals("android", PrefsAccess.resolveCaller(null, PrefsAccess.SYSTEM_UID))
        assertEquals("android", PrefsAccess.resolveCaller("", PrefsAccess.SYSTEM_UID))
        assertEquals("com.android.systemui", PrefsAccess.resolveCaller("com.android.systemui", PrefsAccess.SYSTEM_UID))
        assertNull(PrefsAccess.resolveCaller(null, 10123))

        val validSysPlugin = PluginAccessEntry(
            pluginId = "dev.novacain.arc.sidekey",
            enabled = true,
            targetPackages = setOf("android", "com.android.systemui"),
            allowSystemServer = true,
            hasSystemServerCapability = true,
        )
        assertTrue(PrefsAccess.allowsPluginPrefs("dev.novacain.arc.sidekey", "android", validSysPlugin))
        assertTrue(PrefsAccess.allowsPluginPackage("dev.novacain.arc.sidekey", "android", validSysPlugin))

        val missingCap = validSysPlugin.copy(hasSystemServerCapability = false)
        assertFalse(PrefsAccess.allowsPluginPrefs("dev.novacain.arc.sidekey", "android", missingCap))
        assertTrue(PrefsAccess.allowsPluginPrefs("dev.novacain.arc.sidekey", "com.android.systemui", missingCap))

        val missingFlag = validSysPlugin.copy(allowSystemServer = false)
        assertFalse(PrefsAccess.allowsPluginPrefs("dev.novacain.arc.sidekey", "android", missingFlag))
    }
}
