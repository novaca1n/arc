package com.novacain.arc.runtime.script

data class ArcOptionSpec(
    val wire: String,
    val choices: Set<String> = emptySet(),
    val range: IntRange = IntRange.EMPTY,
) {
    fun normalize(value: String): String {
        if (choices.isNotEmpty()) {
            require(value in choices) { "Value '$value' not in allowed choices $choices for '$wire'" }
            return value
        }
        val num = value.toIntOrNull()
            ?: throw IllegalArgumentException("Expected integer for '$wire', got '$value'")
        require(num in range) { "Value $num out of range $range for '$wire'" }
        return num.toString()
    }
}

data class ArcTargetSchema(
    val wire: String,
    val hostPackage: String,
    val options: Map<String, ArcOptionSpec>,
)

class ArcScriptSchema(targets: List<ArcTargetSchema>) {
    private val byWire = targets.associateBy { it.wire }

    fun target(wire: String): ArcTargetSchema? = byWire[wire]

    companion object {
        val DEFAULT = ArcScriptSchema(
            listOf(
                ArcTargetSchema(
                    wire = "settings.arc-entry",
                    hostPackage = "com.android.settings",
                    options = listOf(
                        ArcOptionSpec("palette", choices = setOf("primary", "secondary", "tertiary")),
                        ArcOptionSpec("radius", range = 8..32),
                    ).associateBy { it.wire },
                ),
                ArcTargetSchema(
                    wire = "settings.arc-entry-ripple",
                    hostPackage = "com.android.settings",
                    options = listOf(
                        ArcOptionSpec("opacity", range = 0..100),
                    ).associateBy { it.wire },
                ),
            ),
        )
    }
}

data class ArcScript(
    val formatVersion: Int,
    val bindings: Map<String, Map<String, String>>,
    val targetHosts: Map<String, String> = emptyMap(),
) {
    fun encode(): String = buildString {
        appendLine("arc-script 2")
        for ((target, options) in bindings) {
            appendLine("target $target")
            for ((option, value) in options) {
                appendLine("$option $value")
            }
        }
    }

    fun optionsForHost(hostPackage: String): Map<String, Map<String, String>> =
        bindings.filterKeys { targetHosts[it] == hostPackage }

    fun conflictsWith(other: ArcScript): Boolean =
        bindings.keys.any(other.bindings::containsKey)

    companion object {
        const val MAX_BYTES = 16 * 1024

        fun parse(source: String, schema: ArcScriptSchema = ArcScriptSchema.DEFAULT): ArcScript {
            require(source.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
                "arc-script exceeds $MAX_BYTES bytes"
            }
            val lines = source.lineSequence()
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .toList()
            val header = lines.firstOrNull()
            val version = when (header) {
                "arc-script 1" -> 1
                "arc-script 2" -> 2
                else -> throw IllegalArgumentException("Unsupported arc-script header: '$header'")
            }

            val bindings = linkedMapOf<String, MutableMap<String, String>>()
            val targetHosts = linkedMapOf<String, String>()
            var currentTarget: ArcTargetSchema? = null

            for (line in lines.drop(1)) {
                val parts = line.split(' ', limit = 2)
                require(parts.size == 2) { "Malformed arc-script line: '$line'" }
                val name = parts[0].trim()
                val value = parts[1].trim()
                if (name == "target") {
                    val next = schema.target(value)
                        ?: throw IllegalArgumentException("Unknown arc-script target: '$value'")
                    require(next.wire !in bindings) { "Duplicate target: '${next.wire}'" }
                    if (version == 1) {
                        require(next.wire == "settings.arc-entry" && bindings.isEmpty()) {
                            "arc-script 1 only allows a single settings.arc-entry target"
                        }
                    }
                    bindings[next.wire] = linkedMapOf()
                    targetHosts[next.wire] = next.hostPackage
                    currentTarget = next
                } else {
                    val target = requireNotNull(currentTarget) { "Option '$name' before any target" }
                    val spec = target.options[name]
                        ?: throw IllegalArgumentException("Unknown option '$name' for target '${target.wire}'")
                    val options = bindings.getValue(target.wire)
                    require(name !in options) { "Duplicate option '$name' for target '${target.wire}'" }
                    options[name] = spec.normalize(value)
                }
            }

            require(bindings.isNotEmpty() && bindings.values.all { it.isNotEmpty() }) {
                "arc-script must define at least one non-empty target"
            }
            return ArcScript(version, bindings, targetHosts)
        }
    }
}
