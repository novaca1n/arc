package com.novacain.arc.sdk.services

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

data class DeviceTargetInfo(
    val device: String,
    val osBuild: String,
    val hostPackage: String,
    val hostVersionCode: Long,
)

data class SymbolCandidate(
    val className: String,
    val memberName: String? = null,
    val parameterTypes: List<String> = emptyList(),
)

data class SymbolTable(
    val logicalName: String,
    val candidatesByProfile: Map<String, List<SymbolCandidate>> = emptyMap(),
    val fallbackCandidates: List<SymbolCandidate> = emptyList(),
)

/**
 * Declarative R8/OEM symbol mapping layer with graceful degradation.
 * Missing symbols return null and are recorded rather than crashing the host.
 */
interface SymbolResolver {
    fun resolveClass(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo? = null): Class<*>?
    fun resolveMethod(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo? = null): Method?
    fun resolveField(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo? = null): Field?
    fun missingSymbols(): Set<String>
}

class DefaultSymbolResolver : SymbolResolver {
    private val misses = ConcurrentHashMap.newKeySet<String>()

    override fun resolveClass(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo?): Class<*>? {
        for (candidate in candidatesFor(table, target)) {
            val clazz = runCatching { Class.forName(candidate.className, false, classLoader) }.getOrNull()
            if (clazz != null) return clazz
        }
        misses += table.logicalName
        return null
    }

    override fun resolveMethod(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo?): Method? {
        for (candidate in candidatesFor(table, target)) {
            val member = candidate.memberName ?: continue
            val clazz = runCatching { Class.forName(candidate.className, false, classLoader) }.getOrNull() ?: continue
            val paramClasses = candidate.parameterTypes.map { typeName ->
                resolveTypeName(typeName, classLoader) ?: return@map null
            }
            if (paramClasses.any { it == null }) continue
            val resolvedTypes = paramClasses.filterNotNull().toTypedArray()
            val method = runCatching { clazz.getDeclaredMethod(member, *resolvedTypes) }.getOrNull()
                ?: clazz.declaredMethods.firstOrNull {
                    it.name == member && it.parameterCount == resolvedTypes.size &&
                        it.parameterTypes.zip(resolvedTypes).all { (a, b) -> a == b }
                }
            if (method != null) {
                method.isAccessible = true
                return method
            }
        }
        misses += table.logicalName
        return null
    }

    override fun resolveField(table: SymbolTable, classLoader: ClassLoader, target: DeviceTargetInfo?): Field? {
        for (candidate in candidatesFor(table, target)) {
            val member = candidate.memberName ?: continue
            val clazz = runCatching { Class.forName(candidate.className, false, classLoader) }.getOrNull() ?: continue
            val field = runCatching { clazz.getDeclaredField(member) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return field
            }
        }
        misses += table.logicalName
        return null
    }

    override fun missingSymbols(): Set<String> = misses.toSet()

    private fun candidatesFor(table: SymbolTable, target: DeviceTargetInfo?): List<SymbolCandidate> {
        if (target == null) return table.fallbackCandidates
        val exactKey = "${target.device}:${target.hostPackage}:${target.hostVersionCode}"
        val pkgKey = "${target.device}:${target.hostPackage}"
        return buildList {
            table.candidatesByProfile[exactKey]?.let(::addAll)
            table.candidatesByProfile[pkgKey]?.let(::addAll)
            table.candidatesByProfile[target.device]?.let(::addAll)
            addAll(table.fallbackCandidates)
        }
    }

    private fun resolveTypeName(name: String, classLoader: ClassLoader): Class<*>? = when (name) {
        "boolean" -> java.lang.Boolean.TYPE
        "byte" -> java.lang.Byte.TYPE
        "char" -> Character.TYPE
        "short" -> java.lang.Short.TYPE
        "int" -> Integer.TYPE
        "long" -> java.lang.Long.TYPE
        "float" -> java.lang.Float.TYPE
        "double" -> java.lang.Double.TYPE
        "void" -> Void.TYPE
        else -> runCatching { Class.forName(name, false, classLoader) }.getOrNull()
    }
}
