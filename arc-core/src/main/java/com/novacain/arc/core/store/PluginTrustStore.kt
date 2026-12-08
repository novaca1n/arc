package com.novacain.arc.core.store

import android.content.Context
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.runtime.pkg.VerificationResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

data class TofuTrustEntry(
    val pluginId: String,
    val keyFingerprint: String,
    val firstSeenAtMs: Long,
    val sourceRepoId: String? = null,
)

sealed interface TrustEvaluation {
    data class Allowed(
        val trustLevel: TrustLevel,
        val keyFingerprint: String? = null,
        val isFirstTofuUse: Boolean = false,
    ) : TrustEvaluation

    data class KeyMismatch(
        val pluginId: String,
        val expectedFingerprint: String,
        val actualFingerprint: String,
    ) : TrustEvaluation

    data class Rejected(val reason: String) : TrustEvaluation
}

class TrustKeyMismatchException(
    val pluginId: String,
    val expectedFingerprint: String,
    val actualFingerprint: String,
) : SecurityException(
    "KeyMismatch for '$pluginId': pinned=$expectedFingerprint, actual=$actualFingerprint. " +
        "Uninstall the existing plugin before trusting a new key.",
)

/**
 * Direct-Boot compatible (DE storage) TOFU key-pinning store for third-party `.arc` plugins.
 */
class PluginTrustStore(
    private val storeFile: File,
    private val writer: AtomicFileWriter = JvmAtomicFileWriter,
) {
    constructor(context: Context) : this(
        storeFile = File(
            (context.applicationContext ?: context).createDeviceProtectedStorageContext().filesDir,
            "arc-store/trust-pins.json",
        ),
        writer = AndroidAtomicFileWriter,
    )

    private val entries = LinkedHashMap<String, TofuTrustEntry>()
    private var loaded = false

    @Synchronized
    fun getEntry(pluginId: String): TofuTrustEntry? {
        ensureLoaded()
        return entries[pluginId]
    }

    @Synchronized
    fun getPinnedFingerprint(pluginId: String): String? = getEntry(pluginId)?.keyFingerprint

    @Synchronized
    fun listEntries(): List<TofuTrustEntry> {
        ensureLoaded()
        return entries.values.sortedBy { it.pluginId }
    }

    @Synchronized
    fun evaluate(pluginId: String, verification: VerificationResult): TrustEvaluation {
        ensureLoaded()
        if (verification is VerificationResult.Rejected) {
            return TrustEvaluation.Rejected(verification.reason)
        }
        val pinned = entries[pluginId]?.keyFingerprint
        if (pinned != null) {
            return when (verification) {
                is VerificationResult.TofuVerified -> if (verification.keyFingerprint == pinned) {
                    TrustEvaluation.Allowed(
                        trustLevel = TrustLevel.TOFU,
                        keyFingerprint = pinned,
                        isFirstTofuUse = false,
                    )
                } else {
                    TrustEvaluation.KeyMismatch(
                        pluginId = pluginId,
                        expectedFingerprint = pinned,
                        actualFingerprint = verification.keyFingerprint,
                    )
                }
                is VerificationResult.Verified -> TrustEvaluation.KeyMismatch(
                    pluginId = pluginId,
                    expectedFingerprint = pinned,
                    actualFingerprint = "official",
                )
                VerificationResult.UnsignedAllowedByDevMode -> TrustEvaluation.KeyMismatch(
                    pluginId = pluginId,
                    expectedFingerprint = pinned,
                    actualFingerprint = "unsigned",
                )
                is VerificationResult.Rejected -> TrustEvaluation.Rejected(verification.reason)
            }
        }

        return when (verification) {
            is VerificationResult.Verified -> TrustEvaluation.Allowed(TrustLevel.OFFICIAL)
            is VerificationResult.TofuVerified -> TrustEvaluation.Allowed(
                trustLevel = TrustLevel.TOFU,
                keyFingerprint = verification.keyFingerprint,
                isFirstTofuUse = true,
            )
            VerificationResult.UnsignedAllowedByDevMode -> TrustEvaluation.Allowed(TrustLevel.UNVERIFIED_DEV)
            is VerificationResult.Rejected -> TrustEvaluation.Rejected(verification.reason)
        }
    }

    @Synchronized
    fun verifyAndPin(
        pluginId: String,
        verification: VerificationResult,
        sourceRepoId: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): TrustEvaluation {
        val result = evaluate(pluginId, verification)
        if (result is TrustEvaluation.Allowed &&
            result.trustLevel == TrustLevel.TOFU &&
            result.isFirstTofuUse &&
            result.keyFingerprint != null
        ) {
            entries[pluginId] = TofuTrustEntry(
                pluginId = pluginId,
                keyFingerprint = result.keyFingerprint,
                firstSeenAtMs = nowMs,
                sourceRepoId = sourceRepoId,
            )
            persist()
        }
        return result
    }

    @Synchronized
    fun requireTrustedAndPin(
        pluginId: String,
        verification: VerificationResult,
        sourceRepoId: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): TrustEvaluation.Allowed {
        return when (val result = verifyAndPin(pluginId, verification, sourceRepoId, nowMs)) {
            is TrustEvaluation.Allowed -> result
            is TrustEvaluation.KeyMismatch -> throw TrustKeyMismatchException(
                result.pluginId,
                result.expectedFingerprint,
                result.actualFingerprint,
            )
            is TrustEvaluation.Rejected -> throw SecurityException(result.reason)
        }
    }

    @Synchronized
    fun remove(pluginId: String): Boolean {
        ensureLoaded()
        val removed = entries.remove(pluginId) != null
        if (removed) {
            persist()
        }
        return removed
    }

    private fun ensureLoaded() {
        if (loaded) return
        val parsed = LinkedHashMap<String, TofuTrustEntry>()
        if (storeFile.isFile) {
            val raw = storeFile.readText(StandardCharsets.UTF_8)
            if (raw.isNotBlank()) {
                val root = JSONObject(raw)
                val arr = root.optJSONArray("pins")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val pluginId = obj.optString("pluginId", "").trim()
                        val fp = obj.optString("keyFingerprint", "").trim()
                        if (pluginId.isEmpty() || fp.isEmpty()) continue
                        val firstSeen = obj.optLong("firstSeenAtMs", 0L)
                        val repoId = obj.optString("sourceRepoId", "").trim().takeIf { it.isNotEmpty() }
                        parsed[pluginId] = TofuTrustEntry(pluginId, fp, firstSeen, repoId)
                    }
                }
            }
        }
        entries.clear()
        entries.putAll(parsed)
        loaded = true
    }

    private fun persist() {
        val arr = JSONArray()
        for (entry in entries.values.sortedBy { it.pluginId }) {
            arr.put(
                JSONObject().apply {
                    put("pluginId", entry.pluginId)
                    put("keyFingerprint", entry.keyFingerprint)
                    put("firstSeenAtMs", entry.firstSeenAtMs)
                    if (entry.sourceRepoId != null) put("sourceRepoId", entry.sourceRepoId)
                },
            )
        }
        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("pins", arr)
        }
        writer.write(storeFile, root.toString(2).toByteArray(StandardCharsets.UTF_8))
    }
}
