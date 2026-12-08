package com.novacain.arc.runtime.pkg

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TrustPolicyTest {
    private fun generateEd25519Pair() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    private fun manifestJson(signingPublicKey: String? = null): String {
        val keyField = if (signingPublicKey != null) {
            """"signingPublicKey": "$signingPublicKey","""
        } else {
            ""
        }
        return """
            {
              "formatVersion": 2,
              "id": "com.novacain.arc.plugin.tofu",
              "version": "1.0.0",
              "versionCode": 1,
              "apiVersion": 1,
              "name": "TOFU Plugin",
              $keyField
              "targets": [{"package": "com.android.settings"}],
              "classLoader": "isolated",
              "entryClass": "com.example.TofuPlugin"
            }
        """.trimIndent()
    }

    private fun buildSignedZip(manifest: String, signWith: PrivateKey?): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["manifest.json"] = manifest.toByteArray()
        if (signWith != null) {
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
    fun parsesAllKeyFormatsToIdenticalFingerprint() {
        val kp = generateEd25519Pair()
        val expectedFp = Ed25519Verifier.fingerprint(kp.public)
        val raw = Ed25519Verifier.rawPublicKeyBytes(kp.public)
        val hex = raw.joinToString("") { "%02x".format(it) }
        val rawBase64 = Base64.getEncoder().encodeToString(raw)
        val spkiBase64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val pem = "-----BEGIN PUBLIC KEY-----\n$spkiBase64\n-----END PUBLIC KEY-----"

        assertEquals(expectedFp, Ed25519Verifier.fingerprint(Ed25519Verifier.publicKeyFromString(hex)))
        assertEquals(expectedFp, Ed25519Verifier.fingerprint(Ed25519Verifier.publicKeyFromString(rawBase64)))
        assertEquals(expectedFp, Ed25519Verifier.fingerprint(Ed25519Verifier.publicKeyFromString(spkiBase64)))
        assertEquals(expectedFp, Ed25519Verifier.fingerprint(Ed25519Verifier.publicKeyFromString(pem)))
    }

    @Test
    fun verifiesTofuViaPolicyAndManifestSigningPublicKey() {
        val thirdPartyKp = generateEd25519Pair()
        val spkiBase64 = Base64.getEncoder().encodeToString(thirdPartyKp.public.encoded)
        val expectedFp = Ed25519Verifier.fingerprint(thirdPartyKp.public)

        val pkgWithManifestKey = buildSignedZip(manifestJson(signingPublicKey = spkiBase64), thirdPartyKp.private)
        val tofuPolicy = TrustPolicy(allowTofu = true)
        val pkg = ArcPackageReader.read(pkgWithManifestKey, tofuPolicy)
        assertEquals(VerificationResult.TofuVerified(expectedFp), pkg.verification)
        assertEquals(TrustLevel.TOFU, pkg.verification.trustLevel())
        assertEquals(spkiBase64, pkg.manifest.signingPublicKey)

        // Rejected when allowTofu = false
        try {
            ArcPackageReader.read(pkgWithManifestKey, TrustPolicy(allowTofu = false))
            fail("Expected SIGNATURE_INVALID when allowTofu=false")
        } catch (e: ArcPackageException) {
            assertEquals(PackageErrorReason.SIGNATURE_INVALID, e.reason)
        }

        // Verified via policy.thirdPartyPublicKeys (e.g. from repo.json)
        val pkgWithoutManifestKey = buildSignedZip(manifestJson(signingPublicKey = null), thirdPartyKp.private)
        val repoKeyPolicy = TrustPolicy(thirdPartyPublicKeys = listOf(thirdPartyKp.public), allowTofu = true)
        val repoPkg = ArcPackageReader.read(pkgWithoutManifestKey, repoKeyPolicy)
        assertEquals(VerificationResult.TofuVerified(expectedFp), repoPkg.verification)
    }

    @Test
    fun officialAndDevKeyMapToExpectedTrustLevels() {
        val officialKp = generateEd25519Pair()
        val devKp = generateEd25519Pair()
        val archive = buildSignedZip(manifestJson(), officialKp.private)
        val devArchive = buildSignedZip(manifestJson(), devKp.private)

        val policy = TrustPolicy(
            trustedPublicKeys = listOf(officialKp.public),
            devMode = true,
            devPublicKeys = listOf(devKp.public),
            allowTofu = true,
        )
        assertEquals(TrustLevel.OFFICIAL, ArcPackageReader.read(archive, policy).verification.trustLevel())
        assertEquals(TrustLevel.OFFICIAL, ArcPackageReader.read(devArchive, policy).verification.trustLevel())
    }
}
