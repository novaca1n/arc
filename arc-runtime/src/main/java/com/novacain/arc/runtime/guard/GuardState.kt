package com.novacain.arc.runtime.guard

data class SafeModeEvent(
    val pkg: String,
    val crashes: Int,
    val time: Long?,
    val exception: String?,
) {
    val key: String get() = "$pkg:$crashes:$time:$exception"
}

data class PluginDisableRecord(
    val pluginId: String,
    val failures: Int,
    val disabled: Boolean,
    val lastFailureMs: Long?,
    val exception: String?,
)

fun isResolvedGuardEvent(event: SafeModeEvent, closedKey: String?, resetAt: Long): Boolean =
    event.key == closedKey || (event.time != null && resetAt > 0 && event.time <= resetAt)

fun parseSafeModeEvent(pkg: String, raw: String): SafeModeEvent? {
    val lines = raw.trim().lines()
    val header = lines.firstOrNull()?.trim()?.split(Regex("\\s+")) ?: return null
    val count = header.firstOrNull()?.toIntOrNull() ?: return null
    if (header.getOrNull(1) != "safe" || count < 0) return null
    return SafeModeEvent(
        pkg = pkg,
        crashes = count,
        time = lines.getOrNull(1)?.toLongOrNull(),
        exception = lines.getOrNull(2)?.take(500)?.takeIf { it.isNotBlank() },
    )
}

fun parseSafeModeBatch(raw: String, targets: List<String>): List<SafeModeEvent>? {
    val sections = raw.split(Regex("(?m)^===guard:")).drop(1)
    val records = sections.associate { it.substringBefore('\n') to it.substringAfter('\n', "") }
    if (records.keys != targets.toSet()) return null
    return targets.mapNotNull { pkg -> parseSafeModeEvent(pkg, records.getValue(pkg)) }
}
