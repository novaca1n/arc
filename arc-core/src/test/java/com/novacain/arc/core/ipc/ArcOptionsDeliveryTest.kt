package com.novacain.arc.core.ipc

import com.novacain.arc.runtime.pkg.ArcManifest
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcTargetSpec
import com.novacain.arc.runtime.pkg.ClassLoaderMode
import com.novacain.arc.runtime.pkg.VerificationResult
import com.novacain.arc.runtime.script.ArcScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcOptionsDeliveryTest {
    private fun scriptPackage(id: String, scriptSource: String): ArcPackage {
        val manifest = ArcManifest(
            formatVersion = 2,
            id = id,
            version = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            name = id,
            description = "",
            targets = listOf(ArcTargetSpec("com.android.settings")),
            classLoaderMode = ClassLoaderMode.ISOLATED,
            entryClass = null,
            components = com.novacain.arc.runtime.pkg.ArcComponentsSpec(),
            capabilities = setOf("script"),
            uiSchema = emptyList(),
        )
        return ArcPackage(
            manifest = manifest,
            dexFiles = emptyList(),
            assets = emptyMap(),
            script = ArcScript.parse(scriptSource),
            archiveSha256 = "sha-$id",
            verification = VerificationResult.Verified(devKey = true),
        )
    }

    @Test
    fun enforcesArcOptionsAclAndMergesPerHost() {
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_ARC_OPTIONS, "com.android.settings"))
        assertTrue(PrefsAccess.allowsCall(PrefsAccess.METHOD_ARC_OPTIONS, PrefsAccess.CORE_PACKAGE))
        assertFalse(PrefsAccess.allowsCall(PrefsAccess.METHOD_ARC_OPTIONS, "com.example.evil"))

        val stylePkg = scriptPackage(
            "dev.novacain.arc.settings-entry-style",
            "arc-script 2\ntarget settings.arc-entry\npalette primary\nradius 12\ntarget settings.arc-entry-ripple\nopacity 40\n",
        )
        val merged = PluginStore.mergeArcOptionsForHost(listOf(stylePkg), "com.android.settings")
        assertEquals(mapOf("palette" to "primary", "radius" to "12"), merged["settings.arc-entry"])
        assertEquals(mapOf("opacity" to "40"), merged["settings.arc-entry-ripple"])
        assertTrue(PluginStore.mergeArcOptionsForHost(listOf(stylePkg), "com.android.systemui").isEmpty())

        val encoded = PluginStore.encodeArcOptionsJson(merged)
        assertEquals(merged, PluginStore.decodeArcOptionsJson(encoded))
    }
}
