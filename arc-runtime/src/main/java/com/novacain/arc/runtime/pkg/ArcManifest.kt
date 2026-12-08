package com.novacain.arc.runtime.pkg

import com.novacain.arc.sdk.UiSchemaItem
import com.novacain.arc.sdk.UiSchemaParser
import org.json.JSONArray
import org.json.JSONObject

enum class ClassLoaderMode(val wire: String) {
    ISOLATED("isolated"),
    HOST_CHILD("host-child");

    companion object {
        fun parse(raw: String): ClassLoaderMode =
            entries.firstOrNull { it.wire == raw }
                ?: throw IllegalArgumentException("Unsupported classLoader mode '$raw' (expected 'isolated' or 'host-child')")
    }
}

data class ArcTargetSpec(
    val packageName: String,
    val allowSystemServer: Boolean = false,
    val entryClass: String? = null,
)

data class ArcComponentsSpec(
    val activities: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val tiles: List<String> = emptyList(),
    val exportedActivities: Set<String> = emptySet(),
) {
    fun isActivityDeclared(className: String): Boolean = className in activities

    fun isActivityExported(className: String): Boolean =
        className in activities && className in exportedActivities
}

data class ArcManifest(
    val formatVersion: Int,
    val id: String,
    val version: String,
    val versionCode: Int,
    val apiVersion: Int,
    val name: String,
    val description: String,
    val targets: List<ArcTargetSpec>,
    val classLoaderMode: ClassLoaderMode,
    val entryClass: String?,
    val components: ArcComponentsSpec,
    val capabilities: Set<String>,
    val uiSchema: List<UiSchemaItem>,
    val signingPublicKey: String? = null,
) {
    fun targetFor(hostPackage: String): ArcTargetSpec? =
        targets.firstOrNull { it.packageName == hostPackage }

    fun entryClassFor(hostPackage: String): String? =
        targetFor(hostPackage)?.entryClass ?: entryClass
}

object ArcManifestParser {
    const val SUPPORTED_FORMAT_VERSION = 2
    const val SYSTEM_SERVER_PACKAGE = "android"
    const val CAPABILITY_SYSTEM_SERVER = "system_server"

    private val idPattern = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_-]+)+$")
    private val pkgPattern = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)*$")

    fun parse(rawJson: String, hasDex: Boolean): ArcManifest {
        val root = JSONObject(rawJson)
        val formatVersion = root.optInt("formatVersion", -1)
        require(formatVersion == SUPPORTED_FORMAT_VERSION) {
            "Unsupported formatVersion: $formatVersion (expected $SUPPORTED_FORMAT_VERSION)"
        }

        val id = root.optString("id", "").trim()
        require(id.length in 3..128 && idPattern.matches(id)) { "Invalid plugin id: '$id'" }

        val version = root.optString("version", "").trim()
        require(version.isNotEmpty()) { "Manifest 'version' must not be blank" }

        val versionCode = root.optInt("versionCode", 0)
        require(versionCode >= 1) { "Manifest 'versionCode' must be >= 1" }

        val apiVersion = root.optInt("apiVersion", 0)
        require(apiVersion >= 1) { "Manifest 'apiVersion' must be >= 1" }

        val name = root.optString("name", "").trim()
        require(name.isNotEmpty()) { "Manifest 'name' must not be blank" }

        val description = root.optString("description", "").trim()

        val capabilities = parseStringSet(root.optJSONArray("capabilities"))
        val targetsArray = root.optJSONArray("targets")
            ?: throw IllegalArgumentException("Manifest 'targets' must be a non-empty array")
        require(targetsArray.length() > 0) { "Manifest 'targets' must not be empty" }

        val seenTargets = HashSet<String>()
        val targets = ArrayList<ArcTargetSpec>(targetsArray.length())
        for (i in 0 until targetsArray.length()) {
            val obj = targetsArray.optJSONObject(i)
                ?: throw IllegalArgumentException("targets[$i] must be a JSON object")
            val pkg = obj.optString("package", "").trim()
            require(pkg.isNotEmpty() && pkgPattern.matches(pkg)) { "Invalid target package '$pkg'" }
            require(seenTargets.add(pkg)) { "Duplicate target package '$pkg'" }

            val allowSystemServer = obj.optBoolean("allowSystemServer", false)
            if (pkg == SYSTEM_SERVER_PACKAGE) {
                require(allowSystemServer) {
                    "Target 'android' requires explicit 'allowSystemServer': true"
                }
                require(CAPABILITY_SYSTEM_SERVER in capabilities) {
                    "Target 'android' requires '$CAPABILITY_SYSTEM_SERVER' capability"
                }
            } else {
                require(!allowSystemServer) {
                    "allowSystemServer is only valid for target 'android', got '$pkg'"
                }
            }

            val targetEntry = obj.optString("entryClass", "").trim().takeIf { it.isNotEmpty() }
            targets += ArcTargetSpec(pkg, allowSystemServer, targetEntry)
        }

        val classLoaderRaw = root.optString("classLoader", ClassLoaderMode.ISOLATED.wire).trim()
        val classLoaderMode = ClassLoaderMode.parse(classLoaderRaw)
        val entryClass = root.optString("entryClass", "").trim().takeIf { it.isNotEmpty() }
        if (hasDex) {
            require(entryClass != null || targets.all { it.entryClass != null }) {
                "Manifest with DEX code must define 'entryClass' (root or per-target)"
            }
        }

        val componentsObj = root.optJSONObject("components")
        val components = if (componentsObj == null) {
            ArcComponentsSpec()
        } else {
            val (activities, inlineExported) = parseActivities(componentsObj.optJSONArray("activities"))
            val explicitExported = parseStringSet(componentsObj.optJSONArray("exportedActivities"))
            for (cls in explicitExported) {
                require(cls in activities) {
                    "exportedActivities entry '$cls' is not declared in components.activities"
                }
            }
            ArcComponentsSpec(
                activities = activities,
                services = parseUniqueStringList(componentsObj.optJSONArray("services"), "service"),
                tiles = parseUniqueStringList(componentsObj.optJSONArray("tiles"), "tile"),
                exportedActivities = inlineExported + explicitExported,
            )
        }

        val uiSchema = UiSchemaParser.parse(root.optJSONArray("uiSchema"))
        val signingPublicKey = root.optString("signingPublicKey", "").trim().takeIf { it.isNotEmpty() }

        return ArcManifest(
            formatVersion = formatVersion,
            id = id,
            version = version,
            versionCode = versionCode,
            apiVersion = apiVersion,
            name = name,
            description = description,
            targets = targets,
            classLoaderMode = classLoaderMode,
            entryClass = entryClass,
            components = components,
            capabilities = capabilities,
            uiSchema = uiSchema,
            signingPublicKey = signingPublicKey,
        )
    }

    private fun parseActivities(array: JSONArray?): Pair<List<String>, Set<String>> {
        if (array == null) return emptyList<String>() to emptySet()
        val activities = ArrayList<String>(array.length())
        val exported = LinkedHashSet<String>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.get(i)
            val className: String
            val isExported: Boolean
            when (item) {
                is String -> {
                    className = item.trim()
                    isExported = false
                }
                is JSONObject -> {
                    val rawClass = item.opt("class")
                    require(rawClass is String && rawClass.trim().isNotEmpty()) {
                        "components.activities[$i].class must be a non-empty string"
                    }
                    className = rawClass.trim()
                    if (item.has("exported")) {
                        val rawExported = item.get("exported")
                        require(rawExported is Boolean) {
                            "components.activities[$i].exported must be a boolean"
                        }
                        isExported = rawExported
                    } else {
                        isExported = false
                    }
                }
                else -> throw IllegalArgumentException(
                    "components.activities[$i] must be a string or {class, exported} object",
                )
            }
            require(className.isNotEmpty()) { "Empty activity entry at index $i" }
            require(seen.add(className)) { "Duplicate activity entry '$className'" }
            activities += className
            if (isExported) exported += className
        }
        return activities to exported
    }

    private fun parseStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val value = array.optString(i, "").trim()
                require(value.isNotEmpty()) { "Empty string entry at index $i" }
                add(value)
            }
        }
    }

    private fun parseUniqueStringList(array: JSONArray?, label: String): List<String> {
        val list = parseStringList(array)
        val seen = HashSet<String>(list.size)
        for (item in list) {
            require(seen.add(item)) { "Duplicate $label entry '$item'" }
        }
        return list
    }

    private fun parseStringSet(array: JSONArray?): Set<String> = parseStringList(array).toSet()
}
