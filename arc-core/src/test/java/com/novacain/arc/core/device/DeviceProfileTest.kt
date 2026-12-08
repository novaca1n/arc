package com.novacain.arc.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {
    @Test
    fun formatDeviceLineIncludesNothingOsBuildAndAndroidFallback() {
        assertEquals(
            "Nothing OS · B4.1-260812-1729",
            DeviceProfiles.formatDeviceLine(
                device = "galaga",
                displayBuild = "B4.1-260812-1729",
                androidRelease = "16",
                model = "A001",
                nothingVersionId = "4.1",
            ),
        )
        assertEquals(
            "Nothing OS 4.1",
            DeviceProfiles.formatDeviceLine(
                device = "galaga",
                displayBuild = "",
                androidRelease = "16",
                model = "A001",
                nothingVersionId = "4.1",
            ),
        )
        assertEquals(
            "Android 16 · Pixel 9",
            DeviceProfiles.formatDeviceLine(
                device = "tokay",
                displayBuild = "AP4A.250105.002",
                androidRelease = "16",
                model = "Pixel 9",
            ),
        )
    }

    @Test
    fun galagaMatchesTestedNothingOs41AndFlagsDrift() {
        val matchingVersions = mapOf(
            "com.android.systemui" to 160000L,
            "com.nothing.launcher" to 40020116L,
            "com.android.settings" to 160000L,
            "com.nothing.wallpaper" to 1082400L,
        )
        val ok = DeviceProfiles.evaluate("Galaga", "B4.1-260812-1729", matchingVersions)
        assertTrue(ok.isCompatible)

        val drifted = DeviceProfiles.evaluate(
            "galaga",
            "B4.2-270101-0000",
            matchingVersions + ("com.nothing.launcher" to 40030000L),
        )
        assertFalse(drifted.isCompatible)
        assertTrue(drifted.knownDevice)
        assertTrue(drifted.mismatchedItems.size == 2)

        val unknown = DeviceProfiles.evaluate("tetris", "B3.0", emptyMap())
        assertFalse(unknown.knownDevice)
        assertFalse(unknown.isCompatible)
    }
}
