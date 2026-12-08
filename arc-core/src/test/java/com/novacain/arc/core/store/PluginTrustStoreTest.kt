package com.novacain.arc.core.store

import com.novacain.arc.runtime.pkg.ArcPackageException
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.Ed25519Verifier
import com.novacain.arc.runtime.pkg.PackageErrorReason
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.runtime.pkg.TrustPolicy
import com.novacain.arc.runtime.pkg.VerificationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginTrustStoreTest {
    private fun generatePair() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    private fun buildArc(
        id: String = "com.example.thirdparty",
        versionCode: Int = 1,
        signWith: PrivateKey? = null,
        signingPubKeyInManifest: String? = null,
        corruptSig: Boolean = false,
    ): ByteArray {
        val keyField = if (signingPubKeyInManifest != null) {
            """"signingPublicKey": "$signingPubKeyInManifest","""
        } else {
            ""
        }
        val manifest = """
            {
              "formatVersion": 2,
              "id": "$id",
              "version": "1.0.$versionCode",
              "versionCode": $versionCode,
              "apiVersion": 1,
              "name": "Third Party",
              $keyField
              "targets": [{"package": "com.android.settings"}],
              "classLoader": "isolated",
              "entryClass": "com.example.Entry"
            }
        """.trimIndent()
        val entries = LinkedHashMap<String, ByteArray>()
        entries["manifest.json"] = manifest.toByteArray()
        if (corruptSig) {
            entries[ArcPackageReader.SIGNATURE_ENTRY] = ByteArray(64) { 0x11 }
        } else if (signWith != null) {
            val digests = entries.mapValues { (_, data) -> Ed25519Verifier.sha256Hex(data) }
            val payload = Ed25519Verifier.buildCanonicalPayload(digests)
            val sig = Signature.getInstance("Ed25519").apply {
                initSign(signWith)
                update(payload)
            }.sign()
            entries[ArcPackageReader.SIGNATURE_ENTRY] = sig
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun officialOkAndBrokenSignatureRejected() {
        val dir = Files.createTempDirectory("trust-store-official-").toFile()
        try {
            val official = generatePair()
            val store = PluginTrustStore(File(dir, "pins.json"))
            val policy = TrustPolicy(trustedPublicKeys = listOf(official.public))

            val validPkg = ArcPackageReader.read(buildArc(signWith = official.private), policy)
            val allowed = store.requireTrustedAndPin(validPkg.manifest.id, validPkg.verification)
            assertEquals(TrustLevel.OFFICIAL, allowed.trustLevel)
            assertNull(store.getPinnedFingerprint(validPkg.manifest.id))

            try {
                ArcPackageReader.read(buildArc(corruptSig = true), policy)
                fail("Expected SIGNATURE_INVALID")
            } catch (e: ArcPackageException) {
                assertEquals(PackageErrorReason.SIGNATURE_INVALID, e.reason)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun tofuPinsFirstKeyAllowsSameKeyUpdateAndBlocksKeyMismatchUntilRemoved() {
        val dir = Files.createTempDirectory("trust-store-tofu-").toFile()
        try {
            val keyA = generatePair()
            val keyB = generatePair()
            val fpA = Ed25519Verifier.fingerprint(keyA.public)
            val fpB = Ed25519Verifier.fingerprint(keyB.public)
            val pubA = Base64.getEncoder().encodeToString(keyA.public.encoded)
            val pubB = Base64.getEncoder().encodeToString(keyB.public.encoded)

            val storeFile = File(dir, "pins.json")
            val store = PluginTrustStore(storeFile)
            val policy = TrustPolicy(allowTofu = true)

            // First install pins key A
            val v1 = ArcPackageReader.read(buildArc(versionCode = 1, signWith = keyA.private, signingPubKeyInManifest = pubA), policy)
            val firstEval = store.requireTrustedAndPin(v1.manifest.id, v1.verification, sourceRepoId = "custom", nowMs = 1000L)
            assertEquals(TrustLevel.TOFU, firstEval.trustLevel)
            assertTrue(firstEval.isFirstTofuUse)
            assertEquals(fpA, firstEval.keyFingerprint)

            // Reload from disk and update with same key A -> succeeds
            val reloaded = PluginTrustStore(storeFile)
            assertEquals(fpA, reloaded.getPinnedFingerprint(v1.manifest.id))
            val v2 = ArcPackageReader.read(buildArc(versionCode = 2, signWith = keyA.private, signingPubKeyInManifest = pubA), policy)
            val updateEval = reloaded.requireTrustedAndPin(v2.manifest.id, v2.verification)
            assertEquals(TrustLevel.TOFU, updateEval.trustLevel)
            assertEquals(false, updateEval.isFirstTofuUse)

            // Update with key B -> blocked with KeyMismatch
            val v3WrongKey = ArcPackageReader.read(buildArc(versionCode = 3, signWith = keyB.private, signingPubKeyInManifest = pubB), policy)
            val mismatch = reloaded.evaluate(v3WrongKey.manifest.id, v3WrongKey.verification)
            assertEquals(TrustEvaluation.KeyMismatch(v1.manifest.id, fpA, fpB), mismatch)
            try {
                reloaded.requireTrustedAndPin(v3WrongKey.manifest.id, v3WrongKey.verification)
                fail("Expected TrustKeyMismatchException")
            } catch (e: TrustKeyMismatchException) {
                assertEquals(fpA, e.expectedFingerprint)
                assertEquals(fpB, e.actualFingerprint)
            }

            // Uninstall removes pin, allowing key B
            assertTrue(reloaded.remove(v1.manifest.id))
            val afterRemove = reloaded.requireTrustedAndPin(v3WrongKey.manifest.id, v3WrongKey.verification)
            assertEquals(fpB, afterRemove.keyFingerprint)
            assertTrue(afterRemove.isFirstTofuUse)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun devModeAllowsUnsignedAsUnverifiedDevAndDisabledRejects() {
        val dir = Files.createTempDirectory("trust-store-dev-").toFile()
        try {
            val store = PluginTrustStore(File(dir, "pins.json"))
            val unsigned = buildArc(signWith = null)

            try {
                ArcPackageReader.read(unsigned, TrustPolicy(devMode = false, allowTofu = true))
                fail("Expected unsigned rejection when devMode=false")
            } catch (e: ArcPackageException) {
                assertEquals(PackageErrorReason.SIGNATURE_INVALID, e.reason)
            }

            val pkg = ArcPackageReader.read(unsigned, TrustPolicy(devMode = true, allowTofu = true))
            val eval = store.requireTrustedAndPin(pkg.manifest.id, pkg.verification)
            assertEquals(TrustLevel.UNVERIFIED_DEV, eval.trustLevel)
            assertEquals(VerificationResult.UnsignedAllowedByDevMode, pkg.verification)
        } finally {
            dir.deleteRecursively()
        }
    }
}
