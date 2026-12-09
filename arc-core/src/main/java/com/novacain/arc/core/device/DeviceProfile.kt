package com.novacain.arc.core.device

import android.content.Context
import android.os.Build

data class DeviceProfile(
    val device: String,
    val model: String,
    val osBuildPrefixes: Set<String>,
    val testedPackages: Map<String, Set<Long>>,
)

data class CompatibilityReport(
    val knownDevice: Boolean,
    val mismatchedItems: List<String>,
) {
    val isCompatible: Boolean get() = knownDevice && mismatchedItems.isEmpty()
}

object DeviceProfiles {
    val GALAGA = DeviceProfile(
        device = "galaga",
        model = "A001",
        osBuildPrefixes = setOf("B4.1-260812", "B4.1-260615-1653"),
        testedPackages = mapOf(
            "com.android.systemui" to setOf(160000L),
            "com.nothing.launcher" to setOf(40020116L, 40020216L),
            "com.android.settings" to setOf(160000L),
            "com.nothing.wallpaper" to setOf(1082400L),
        ),
    )

    private val known = listOf(GALAGA).associateBy { it.device }

    fun findProfile(device: String): DeviceProfile? = known[device.lowercase()]

    fun current(): DeviceProfile? = findProfile(Build.DEVICE)

    fun isNothingDevice(
        device: String,
        brand: String = "",
        manufacturer: String = "",
        nothingVersionId: String? = null,
    ): Boolean {
        if (findProfile(device) != null) return true
        if (!nothingVersionId.isNullOrBlank()) return true
        val combined = "$brand $manufacturer".lowercase()
        return "nothing" in combined || "cmf" in combined
    }

    fun formatDeviceLine(
        device: String,
        displayBuild: String,
        androidRelease: String,
        model: String,
        brand: String = "",
        manufacturer: String = "",
        nothingVersionId: String? = null,
    ): String {
        val cleanDisplay = displayBuild.trim()
        val cleanNothingVer = nothingVersionId?.trim().orEmpty()
        return if (isNothingDevice(device, brand, manufacturer, cleanNothingVer)) {
            when {
                cleanDisplay.isNotEmpty() -> "Nothing OS · $cleanDisplay"
                cleanNothingVer.isNotEmpty() -> "Nothing OS $cleanNothingVer"
                else -> "Nothing OS"
            }
        } else {
            val cleanModel = model.trim()
            val cleanRelease = androidRelease.trim()
            if (cleanModel.isNotEmpty()) "Android $cleanRelease · $cleanModel" else "Android $cleanRelease"
        }
    }

    fun currentDeviceLine(): String {
        val displayBuild = Build.DISPLAY?.takeIf { it.isNotBlank() }
            ?: readSystemProperty("ro.build.display.id")
        val nothingVer = readSystemProperty("ro.nothing.version.id")
        return formatDeviceLine(
            device = Build.DEVICE.orEmpty(),
            displayBuild = displayBuild,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            model = Build.MODEL.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            nothingVersionId = nothingVer,
        )
    }

    private fun readSystemProperty(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        get.invoke(null, key, "") as? String ?: ""
    }.getOrDefault("")

    fun evaluate(
        device: String,
        displayBuild: String,
        installedVersions: Map<String, Long?>,
    ): CompatibilityReport {
        val profile = findProfile(device)
            ?: return CompatibilityReport(knownDevice = false, mismatchedItems = listOf("untested_device:$device"))
        val changed = mutableListOf<String>()
        val build = displayBuild.trim().removePrefix("Galaga-")
        if (profile.osBuildPrefixes.none { build == it || build.startsWith("$it-") }) {
            changed += "Nothing OS $displayBuild"
        }
        for ((pkg, expectedCodes) in profile.testedPackages) {
            val actual = installedVersions[pkg]
            if (actual !in expectedCodes) {
                changed += "$pkg ($actual != ${expectedCodes.joinToString(" or ")})"
            }
        }
        return CompatibilityReport(knownDevice = true, mismatchedItems = changed)
    }

    fun evaluate(ctx: Context): CompatibilityReport {
        val profile = current() ?: return evaluate(Build.DEVICE, Build.DISPLAY, emptyMap())
        val versions = profile.testedPackages.keys.associateWith { pkg ->
            runCatching { ctx.packageManager.getPackageInfo(pkg, 0).longVersionCode }.getOrNull()
        }
        return evaluate(Build.DEVICE, Build.DISPLAY, versions)
    }
}
