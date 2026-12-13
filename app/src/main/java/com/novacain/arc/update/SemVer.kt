package com.novacain.arc.update

import java.math.BigInteger

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: List<String> = emptyList(),
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val aEmpty = preRelease.isEmpty()
        val bEmpty = other.preRelease.isEmpty()
        if (aEmpty && bEmpty) return 0
        if (aEmpty) return 1
        if (bEmpty) return -1

        val count = minOf(preRelease.size, other.preRelease.size)
        for (i in 0 until count) {
            val cmp = compareIdentifier(preRelease[i], other.preRelease[i])
            if (cmp != 0) return cmp
        }
        return preRelease.size.compareTo(other.preRelease.size)
    }

    companion object {
        private val CORE_REGEX = Regex("""^\d+(\.\d+){0,2}$""")
        private val TOKEN_REGEX = Regex("""\d+|\D+""")

        fun parse(raw: String): SemVer? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val withoutPrefix = if (trimmed.startsWith("v", ignoreCase = true)) {
                trimmed.substring(1)
            } else {
                trimmed
            }
            val withoutBuild = withoutPrefix.substringBefore('+')
            if (withoutBuild.isEmpty()) return null

            val dashIndex = withoutBuild.indexOf('-')
            val corePart = if (dashIndex >= 0) withoutBuild.substring(0, dashIndex) else withoutBuild
            val prePart = if (dashIndex >= 0) withoutBuild.substring(dashIndex + 1) else ""

            if (!CORE_REGEX.matches(corePart)) return null
            val coreNums = corePart.split('.').map { it.toIntOrNull() ?: return null }
            val major = coreNums[0]
            val minor = coreNums.getOrElse(1) { 0 }
            val patch = coreNums.getOrElse(2) { 0 }

            val preList = if (dashIndex >= 0) {
                if (prePart.isEmpty()) return null
                val parts = prePart.split('.')
                if (parts.any { it.isEmpty() }) return null
                parts
            } else {
                emptyList()
            }

            return SemVer(major = major, minor = minor, patch = patch, preRelease = preList)
        }

        fun isNewer(candidate: String, current: String): Boolean {
            val c = parse(candidate) ?: return false
            val cur = parse(current) ?: return false
            return c > cur
        }

        private fun compareIdentifier(a: String, b: String): Int {
            if (a == b) return 0
            val aTokens = TOKEN_REGEX.findAll(a).map { it.value }.toList()
            val bTokens = TOKEN_REGEX.findAll(b).map { it.value }.toList()
            val count = minOf(aTokens.size, bTokens.size)
            for (i in 0 until count) {
                val tA = aTokens[i]
                val tB = bTokens[i]
                val aNum = tA.all { it.isDigit() }
                val bNum = tB.all { it.isDigit() }
                val cmp = when {
                    aNum && bNum -> BigInteger(tA).compareTo(BigInteger(tB))
                    aNum && !bNum -> -1
                    !aNum && bNum -> 1
                    else -> tA.lowercase().compareTo(tB.lowercase())
                }
                if (cmp != 0) return cmp
            }
            return aTokens.size.compareTo(bTokens.size)
        }
    }
}
