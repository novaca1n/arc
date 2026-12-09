package com.novacain.arc.core.store

import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.core.patch.Patcher
import com.novacain.arc.runtime.pkg.ArcManifestParser
import com.novacain.arc.runtime.pkg.ArcPackage
import com.novacain.arc.runtime.pkg.ArcPackageException
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.Ed25519Verifier
import com.novacain.arc.runtime.pkg.OfficialSigningKey
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.runtime.pkg.TrustPolicy
import com.novacain.arc.runtime.pkg.VerificationResult
import java.io.InputStream
import java.security.PublicKey

enum class StoreErrorReason {
    SHA256_MISMATCH,
    SIZE_MISMATCH,
    KEY_MISMATCH,
    INVALID_PACKAGE,
    INVALID_URL,
    DOWNLOAD_FAILED,
    PLUGIN_NOT_FOUND,
}

class StoreException(
    val reason: StoreErrorReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

data class InstallInspection(
    val pluginId: String,
    val name: String,
    val description: String = "",
    val version: String,
    val versionCode: Int,
    val apiVersion: Int,
    val targets: List<String>,
    val requiresSystemServer: Boolean,
    val trustLevel: TrustLevel,
    val keyFingerprint: String?,
    val isUpdate: Boolean,
    val isDowngrade: Boolean,
    val installedVersionCode: Int?,
    val keyMismatch: TrustEvaluation.KeyMismatch?,
    val restartPlan: RestartPlan,
)

data class InstallResult(
    val record: InstalledPluginRecord,
    val trustLevel: TrustLevel,
    val keyFingerprint: String?,
    val restartPlan: RestartPlan,
)

/**
 * Verifies, inspects, installs, toggles, and uninstalls `.arc` plugins from remote repositories
 * or local streams/files while enforcing Official / TOFU / Dev Mode trust policy.
 */
class PluginInstaller(
    private val backend: InstalledPluginBackend,
    private val trustStore: PluginTrustStore,
    private val fetcher: StoreFetcher = StoreFetcher(),
    private val officialPublicKeys: List<PublicKey> = listOf(OfficialSigningKey.publicKey),
    private val devPublicKeys: List<PublicKey> = emptyList(),
    private val allowInsecureUrls: Boolean = false,
) {
    fun inspectBeforeInstall(
        input: InputStream,
        sourcePublicKey: String? = null,
        devMode: Boolean = false,
    ): InstallInspection = inspectBeforeInstall(
        archiveBytes = readBoundedBytes(input, ArcPackageReader.MAX_ARCHIVE_BYTES.toLong(), "local-stream"),
        sourcePublicKey = sourcePublicKey,
        devMode = devMode,
    )

    fun inspectBeforeInstall(
        archiveBytes: ByteArray,
        sourcePublicKey: String? = null,
        devMode: Boolean = false,
        requireOfficialSignature: Boolean = false,
    ): InstallInspection {
        val policy = buildPolicy(sourcePublicKey, devMode, requireOfficialSignature)
        val pkg = readPackageOrThrow(archiveBytes, policy)
        val manifest = pkg.manifest
        val installed = backend.getInstalled(manifest.id)
        val installedCode = installed?.arcPackage?.manifest?.versionCode
        val evaluation = evaluateAgainstInstalled(installed, manifest.id, pkg.verification)
        val mismatch = evaluation as? TrustEvaluation.KeyMismatch
        val trustLevel = when (evaluation) {
            is TrustEvaluation.Allowed -> evaluation.trustLevel
            is TrustEvaluation.KeyMismatch -> TrustLevel.TOFU
            is TrustEvaluation.Rejected -> throw StoreException(StoreErrorReason.INVALID_PACKAGE, evaluation.reason)
        }
        val keyFp = when (evaluation) {
            is TrustEvaluation.Allowed -> evaluation.keyFingerprint
            is TrustEvaluation.KeyMismatch -> evaluation.actualFingerprint
            is TrustEvaluation.Rejected -> null
        }
        val targetNames = manifest.targets.map { it.packageName }
        return InstallInspection(
            pluginId = manifest.id,
            name = manifest.name,
            description = manifest.description,
            version = manifest.version,
            versionCode = manifest.versionCode,
            apiVersion = manifest.apiVersion,
            targets = targetNames,
            requiresSystemServer = manifest.targetFor(ArcManifestParser.SYSTEM_SERVER_PACKAGE)?.allowSystemServer == true,
            trustLevel = trustLevel,
            keyFingerprint = keyFp,
            isUpdate = installedCode != null && manifest.versionCode > installedCode,
            isDowngrade = installedCode != null && manifest.versionCode < installedCode,
            installedVersionCode = installedCode,
            keyMismatch = mismatch,
            restartPlan = affectedHostPackages(targetNames),
        )
    }

    fun installFromStream(
        input: InputStream,
        sourceRepoId: String? = null,
        sourcePublicKey: String? = null,
        devMode: Boolean = false,
    ): InstallResult {
        val bytes = readBoundedBytes(input, ArcPackageReader.MAX_ARCHIVE_BYTES.toLong(), "local-stream")
        return installFromBytes(bytes, sourceRepoId, sourcePublicKey, devMode)
    }

    fun installFromBytes(
        archiveBytes: ByteArray,
        sourceRepoId: String? = null,
        sourcePublicKey: String? = null,
        devMode: Boolean = false,
        requireOfficialSignature: Boolean = false,
        expectedEntry: RepoPluginEntry? = null,
    ): InstallResult {
        val policy = buildPolicy(sourcePublicKey, devMode, requireOfficialSignature)
        val pkg = readPackageOrThrow(archiveBytes, policy)
        expectedEntry?.let { validateCatalogMatch(pkg.manifest.id, pkg.manifest.versionCode, it) }
        val installed = backend.getInstalled(pkg.manifest.id)
        when (val preEval = evaluateAgainstInstalled(installed, pkg.manifest.id, pkg.verification)) {
            is TrustEvaluation.Allowed -> Unit
            is TrustEvaluation.KeyMismatch -> throw StoreException(
                StoreErrorReason.KEY_MISMATCH,
                "KeyMismatch for '${preEval.pluginId}': pinned=${preEval.expectedFingerprint}, actual=${preEval.actualFingerprint}",
            )
            is TrustEvaluation.Rejected -> throw StoreException(StoreErrorReason.INVALID_PACKAGE, preEval.reason)
        }
        val record = backend.install(archiveBytes, policy)
        val eval = try {
            trustStore.requireTrustedAndPin(pkg.manifest.id, pkg.verification, sourceRepoId = sourceRepoId)
        } catch (e: TrustKeyMismatchException) {
            throw StoreException(StoreErrorReason.KEY_MISMATCH, e.message ?: "Key mismatch", e)
        }
        return InstallResult(
            record = record,
            trustLevel = eval.trustLevel,
            keyFingerprint = eval.keyFingerprint,
            restartPlan = affectedHostPackages(pkg.manifest.targets.map { it.packageName }),
        )
    }

    fun installFromRepo(
        repo: RepoIndex,
        indexUrl: String,
        entry: RepoPluginEntry,
        devMode: Boolean = false,
    ): InstallResult {
        val sourceKey = OfficialRepository.sourceKey(indexUrl, repo, entry)
        val requireOfficial = OfficialRepository.isOfficialUrl(indexUrl)
        val bytes = fetchRepositoryArchive(indexUrl, entry, fetcher, allowInsecureUrls)
        return installFromBytes(
            archiveBytes = bytes,
            sourceRepoId = repo.repoId,
            sourcePublicKey = sourceKey,
            devMode = devMode,
            requireOfficialSignature = requireOfficial,
            expectedEntry = entry,
        )
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean): RestartPlan {
        val existing = backend.getInstalled(pluginId)
            ?: throw StoreException(StoreErrorReason.PLUGIN_NOT_FOUND, "Plugin '$pluginId' is not installed")
        backend.setEnabled(pluginId, enabled)
        return affectedHostPackages(existing.arcPackage.manifest.targets.map { it.packageName })
    }

    fun uninstallPlugin(
        pluginId: String,
        clearPrefs: Boolean = false,
        clearBlobs: Boolean = false,
    ): RestartPlan {
        val existing = backend.getInstalled(pluginId)
        val targets = existing?.arcPackage?.manifest?.targets?.map { it.packageName }.orEmpty()
        backend.uninstall(pluginId, clearPrefs = clearPrefs, clearBlobs = clearBlobs)
        trustStore.remove(pluginId)
        return affectedHostPackages(targets)
    }

    private fun evaluateAgainstInstalled(
        installed: InstalledPluginRecord?,
        pluginId: String,
        verification: VerificationResult,
    ): TrustEvaluation {
        if (installed != null && isInstalledOfficial(installed)) {
            if (verification !is VerificationResult.Verified || verification.devKey) {
                val actualFp = when (verification) {
                    is VerificationResult.TofuVerified -> verification.keyFingerprint
                    VerificationResult.UnsignedAllowedByDevMode -> "unsigned"
                    is VerificationResult.Verified -> "dev"
                    is VerificationResult.Rejected -> "rejected"
                }
                return TrustEvaluation.KeyMismatch(
                    pluginId = pluginId,
                    expectedFingerprint = "official",
                    actualFingerprint = actualFp,
                )
            }
        }
        return trustStore.evaluate(pluginId, verification)
    }

    private fun isInstalledOfficial(installed: InstalledPluginRecord): Boolean {
        if (officialPublicKeys.isEmpty() || !installed.arcFile.isFile) return false
        return runCatching {
            val verified = ArcPackageReader.read(
                installed.arcFile,
                TrustPolicy(trustedPublicKeys = officialPublicKeys),
            )
            verified.verification is VerificationResult.Verified
        }.getOrDefault(false)
    }

    private fun readPackageOrThrow(bytes: ByteArray, policy: TrustPolicy): ArcPackage {
        return try {
            ArcPackageReader.read(bytes, policy)
        } catch (e: ArcPackageException) {
            throw StoreException(StoreErrorReason.INVALID_PACKAGE, e.message ?: "Invalid .arc package", e)
        }
    }

    private fun buildPolicy(sourcePublicKey: String?, devMode: Boolean, requireOfficialSignature: Boolean): TrustPolicy {
        if (requireOfficialSignature) return TrustPolicy(trustedPublicKeys = listOf(OfficialSigningKey.publicKey))
        val thirdParty = if (!sourcePublicKey.isNullOrBlank()) {
            try {
                listOf(Ed25519Verifier.publicKeyFromString(sourcePublicKey))
            } catch (e: Exception) {
                throw StoreException(
                    StoreErrorReason.INVALID_PACKAGE,
                    "Invalid repository/source public key: ${e.message}",
                    e,
                )
            }
        } else {
            emptyList()
        }
        return TrustPolicy(
            trustedPublicKeys = officialPublicKeys,
            devMode = devMode,
            devPublicKeys = devPublicKeys,
            thirdPartyPublicKeys = thirdParty,
            allowTofu = true,
        )
    }

    companion object {
        fun validateCatalogMatch(pluginId: String, versionCode: Int, entry: RepoPluginEntry) {
            if (pluginId != entry.id || versionCode != entry.versionCode) {
                throw StoreException(
                    StoreErrorReason.INVALID_PACKAGE,
                    "Archive manifest ($pluginId@$versionCode) does not match repository entry (${entry.id}@${entry.versionCode})",
                )
            }
        }

        fun affectedHostPackages(targets: Collection<String>): RestartPlan {
            val requiresReboot = targets.any { it == ArcManifestParser.SYSTEM_SERVER_PACKAGE }
            val hosts = targets
                .filter { it != ArcManifestParser.SYSTEM_SERVER_PACKAGE && it != Patcher.CORE_PKG }
                .distinct()
                .sorted()
            return RestartPlan(
                hostPackagesToRestart = hosts,
                requiresDeviceReboot = requiresReboot,
            )
        }
    }
}

fun fetchRepositoryArchive(
    indexUrl: String,
    entry: RepoPluginEntry,
    fetcher: StoreFetcher,
    allowInsecure: Boolean = false,
): ByteArray {
    val url = try {
        RepoIndexParser.resolveDownloadUrl(indexUrl, entry.downloadUrl, allowInsecure)
    } catch (e: IllegalArgumentException) {
        throw StoreException(StoreErrorReason.INVALID_URL, e.message ?: "Invalid downloadUrl", e)
    }
    val maxArchiveBytes = ArcPackageReader.MAX_ARCHIVE_BYTES.toLong()
    val maxBytes = if (entry.sizeBytes > 0) minOf(entry.sizeBytes, maxArchiveBytes) else maxArchiveBytes
    val bytes = fetcher.fetchBytes(url, maxBytes)
    if (entry.sizeBytes > 0 && bytes.size.toLong() != entry.sizeBytes) {
        throw StoreException(StoreErrorReason.SIZE_MISMATCH, "Unexpected size for '${entry.id}'")
    }
    if (Ed25519Verifier.sha256Hex(bytes) != entry.sha256.lowercase()) {
        throw StoreException(StoreErrorReason.SHA256_MISMATCH, "SHA-256 mismatch for '${entry.id}'")
    }
    return bytes
}
