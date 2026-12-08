package com.novacain.arc.runtime.pkg

import com.novacain.arc.runtime.script.ArcScript
import com.novacain.arc.sdk.ArcApi
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

enum class PackageErrorReason {
    CORRUPT_ARCHIVE,
    UNSAFE_PATH,
    DUPLICATE_ENTRY,
    SIZE_LIMIT_EXCEEDED,
    MISSING_MANIFEST,
    INVALID_MANIFEST,
    UNSUPPORTED_API_VERSION,
    INVALID_DEX,
    INVALID_SCRIPT,
    SIGNATURE_INVALID,
}

class ArcPackageException(
    val reason: PackageErrorReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

data class ArcPackage(
    val manifest: ArcManifest,
    val dexFiles: List<ByteArray>,
    val assets: Map<String, ByteArray>,
    val script: ArcScript?,
    val archiveSha256: String,
    val verification: VerificationResult,
)

object ArcPackageReader {
    const val MANIFEST_ENTRY = "manifest.json"
    const val SIGNATURE_ENTRY = "signature.ed25519"
    const val SCRIPT_ENTRY = "script.arc"
    const val ASSETS_PREFIX = "assets/"

    const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
    const val MAX_ENTRY_BYTES = 24 * 1024 * 1024
    const val MAX_ENTRIES = 1024
    const val MIN_DEX_BYTES = 112

    private val dexFilePattern = Regex("^classes(\\d*)\\.dex$")

    fun read(file: File, policy: TrustPolicy): ArcPackage =
        read(file.readBytes(), policy)

    /**
     * Reads an already-installed `.arc` package from trusted private storage without re-verifying
     * its signature against a `TrustPolicy` (used when listing TOFU-pinned packages).
     */
    fun readInstalled(file: File): ArcPackage =
        readInternal(file.readBytes(), policy = null)

    fun readInstalled(archiveBytes: ByteArray): ArcPackage =
        readInternal(archiveBytes, policy = null)

    fun read(archiveBytes: ByteArray, policy: TrustPolicy): ArcPackage =
        readInternal(archiveBytes, policy = policy)

    private fun readInternal(archiveBytes: ByteArray, policy: TrustPolicy?): ArcPackage {
        if (archiveBytes.size > MAX_ARCHIVE_BYTES) {
            throw ArcPackageException(PackageErrorReason.SIZE_LIMIT_EXCEEDED, "Archive exceeds $MAX_ARCHIVE_BYTES bytes")
        }
        val archiveSha256 = Ed25519Verifier.sha256Hex(archiveBytes)
        val entries = unzipValidated(ByteArrayInputStream(archiveBytes))

        val manifestBytes = entries[MANIFEST_ENTRY]
            ?: throw ArcPackageException(PackageErrorReason.MISSING_MANIFEST, "Missing $MANIFEST_ENTRY")

        val digests = LinkedHashMap<String, String>()
        for ((name, data) in entries) {
            if (name != SIGNATURE_ENTRY) {
                digests[name] = Ed25519Verifier.sha256Hex(data)
            }
        }

        val signatureBytes = entries[SIGNATURE_ENTRY]
        val verification = if (policy != null) {
            val effectivePolicy = resolveEffectivePolicy(manifestBytes, policy)
            val result = Ed25519Verifier.verify(digests, signatureBytes, effectivePolicy)
            if (result is VerificationResult.Rejected) {
                throw ArcPackageException(PackageErrorReason.SIGNATURE_INVALID, result.reason)
            }
            result
        } else {
            VerificationResult.UnsignedAllowedByDevMode
        }

        val dexEntries = entries.entries
            .filter { dexFilePattern.matches(it.key) }
            .sortedBy { dexSortOrder(it.key) }
        for ((name, dexBytes) in dexEntries) {
            if (!isValidDexHeader(dexBytes)) {
                throw ArcPackageException(PackageErrorReason.INVALID_DEX, "Invalid DEX header in $name")
            }
        }

        val manifest = try {
            ArcManifestParser.parse(
                String(manifestBytes, StandardCharsets.UTF_8),
                hasDex = dexEntries.isNotEmpty(),
            )
        } catch (e: Exception) {
            throw ArcPackageException(PackageErrorReason.INVALID_MANIFEST, e.message ?: "Invalid manifest", e)
        }

        if (manifest.apiVersion !in ArcApi.MIN_SUPPORTED_API_VERSION..ArcApi.ARC_API_VERSION) {
            throw ArcPackageException(
                PackageErrorReason.UNSUPPORTED_API_VERSION,
                "Plugin apiVersion=${manifest.apiVersion} is outside supported " +
                    "${ArcApi.MIN_SUPPORTED_API_VERSION}..${ArcApi.ARC_API_VERSION}",
            )
        }

        val script = entries[SCRIPT_ENTRY]?.let { bytes ->
            try {
                ArcScript.parse(String(bytes, StandardCharsets.UTF_8))
            } catch (e: Exception) {
                throw ArcPackageException(PackageErrorReason.INVALID_SCRIPT, e.message ?: "Invalid script.arc", e)
            }
        }

        val assets = LinkedHashMap<String, ByteArray>()
        for ((name, data) in entries) {
            if (name.startsWith(ASSETS_PREFIX) && name.length > ASSETS_PREFIX.length) {
                assets[name.removePrefix(ASSETS_PREFIX)] = data
            }
        }

        return ArcPackage(
            manifest = manifest,
            dexFiles = dexEntries.map { it.value },
            assets = assets,
            script = script,
            archiveSha256 = archiveSha256,
            verification = verification,
        )
    }

    /**
     * Validates standard DEX magic (`dex\nNNN\0`) without pinning to DEX 039 or 512 KiB.
     */
    fun isValidDexHeader(bytes: ByteArray): Boolean {
        if (bytes.size < MIN_DEX_BYTES) return false
        if (bytes[0] != 'd'.code.toByte() ||
            bytes[1] != 'e'.code.toByte() ||
            bytes[2] != 'x'.code.toByte() ||
            bytes[3] != '\n'.code.toByte() ||
            bytes[7] != 0.toByte()
        ) {
            return false
        }
        return bytes[4] in '0'.code.toByte()..'9'.code.toByte() &&
            bytes[5] in '0'.code.toByte()..'9'.code.toByte() &&
            bytes[6] in '0'.code.toByte()..'9'.code.toByte()
    }

    private fun dexSortOrder(name: String): Int {
        val suffix = name.removePrefix("classes").removeSuffix(".dex")
        return if (suffix.isEmpty()) 1 else suffix.toIntOrNull() ?: Int.MAX_VALUE
    }

    private fun unzipValidated(input: InputStream): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var entryCount = 0
        try {
            ZipInputStream(input).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw ArcPackageException(
                            PackageErrorReason.SIZE_LIMIT_EXCEEDED,
                            "Archive exceeds $MAX_ENTRIES ZIP entries",
                        )
                    }
                    val name = entry.name
                    if (!isSafeEntryName(name)) {
                        throw ArcPackageException(PackageErrorReason.UNSAFE_PATH, "Unsafe ZIP entry: '$name'")
                    }
                    if (!entry.isDirectory) {
                        if (name in result) {
                            throw ArcPackageException(PackageErrorReason.DUPLICATE_ENTRY, "Duplicate ZIP entry: '$name'")
                        }
                        val data = readBounded(zip, MAX_ENTRY_BYTES)
                            ?: throw ArcPackageException(
                                PackageErrorReason.SIZE_LIMIT_EXCEEDED,
                                "Entry '$name' exceeds $MAX_ENTRY_BYTES bytes",
                            )
                        totalBytes += data.size
                        if (totalBytes > MAX_ARCHIVE_BYTES) {
                            throw ArcPackageException(
                                PackageErrorReason.SIZE_LIMIT_EXCEEDED,
                                "Uncompressed archive exceeds $MAX_ARCHIVE_BYTES bytes",
                            )
                        }
                        result[name] = data
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (e: ArcPackageException) {
            throw e
        } catch (e: Exception) {
            throw ArcPackageException(PackageErrorReason.CORRUPT_ARCHIVE, e.message ?: "Corrupt ZIP archive", e)
        }
        return result
    }

    private fun resolveEffectivePolicy(manifestBytes: ByteArray, policy: TrustPolicy): TrustPolicy {
        if (!policy.allowTofu || policy.thirdPartyPublicKeys.isNotEmpty()) return policy
        val manifestObj = try {
            JSONObject(String(manifestBytes, StandardCharsets.UTF_8))
        } catch (_: Exception) {
            return policy
        }
        val rawKey = manifestObj.optString("signingPublicKey", "").trim()
        if (rawKey.isEmpty()) return policy
        val parsedKey = try {
            Ed25519Verifier.publicKeyFromString(rawKey)
        } catch (e: Exception) {
            throw ArcPackageException(
                PackageErrorReason.INVALID_MANIFEST,
                "Invalid manifest signingPublicKey: ${e.message}",
                e,
            )
        }
        return policy.copy(thirdPartyPublicKeys = policy.thirdPartyPublicKeys + parsedKey)
    }

    private fun isSafeEntryName(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("/") || '\\' in name) return false
        if (name.any { it.code < 0x20 }) return false
        val trimmed = name.trimEnd('/')
        if (trimmed.isEmpty()) return false
        return trimmed.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val data = input.readNBytes(maxBytes + 1)
        return if (data.size > maxBytes) null else data
    }
}
