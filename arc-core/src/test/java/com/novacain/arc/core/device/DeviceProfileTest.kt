package com.novacain.arc.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {
    private val testedVersions = mapOf(
        "com.android.systemui" to 160000L,
        "com.nothing.launcher" to 40020116L,
        "com.android.settings" to 160000L,
        "com.nothing.wallpaper" to 1082400L,
    )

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
    fun galagaAcceptsBothTestedBuildsAndLauncherVersions() {
        val builds = listOf(
            "B4.1-260812-1729",
            "B4.1-260615-1653",
            "Galaga-B4.1-260615-1653-IND",
        )
        for (build in builds) {
            for (launcher in listOf(40020116L, 40020216L)) {
                val versions = testedVersions + ("com.nothing.launcher" to launcher)
                val report = DeviceProfiles.evaluate("Galaga", build, versions)
                assertTrue("$build / $launcher: ${report.mismatchedItems}", report.isCompatible)
            }
        }
    }

    @Test
    fun galagaFlagsUntestedBuildsAndPackageVersions() {
        val drifted = DeviceProfiles.evaluate(
            "galaga",
            "Galaga-B4.1-260615-1654-IND",
            testedVersions + ("com.nothing.launcher" to 40030000L),
        )
        assertFalse(drifted.isCompatible)
        assertTrue(drifted.knownDevice)
        assertEquals(
            listOf(
                "Nothing OS Galaga-B4.1-260615-1654-IND",
                "com.nothing.launcher (40030000 != 40020116 or 40020216)",
            ),
            drifted.mismatchedItems,
        )

        val unknown = DeviceProfiles.evaluate("tetris", "B3.0", emptyMap())
        assertFalse(unknown.knownDevice)
        assertFalse(unknown.isCompatible)
    }
}
