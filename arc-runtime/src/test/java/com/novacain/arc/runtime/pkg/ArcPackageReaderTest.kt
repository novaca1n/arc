package com.novacain.arc.runtime.pkg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArcPackageReaderTest {
    private fun generateEd25519Pair() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    private fun validManifest(
        apiVersion: Int = 1,
        targetsJson: String = """[{"package":"com.android.settings"}]""",
        capabilitiesJson: String = """["assets"]""",
    ): String = """
        {
          "formatVersion": 2,
          "id": "com.novacain.arc.plugin.test",
          "version": "1.0.0",
          "versionCode": 1,
          "apiVersion": $apiVersion,
          "name": "Test Plugin",
          "targets": $targetsJson,
          "classLoader": "isolated",
          "entryClass": "com.example.TestPlugin",
          "capabilities": $capabilitiesJson
        }
    """.trimIndent()

    private fun fakeDex(version: String = "041", size: Int = 128): ByteArray {
        val bytes = ByteArray(size)
        val magic = "dex\n$version\u0000".encodeToByteArray()
        System.arraycopy(magic, 0, bytes, 0, magic.size)
        return bytes
    }

    private fun buildZip(
        entries: Map<String, ByteArray>,
        signWith: java.security.PrivateKey? = null,
    ): ByteArray {
        val allEntries = LinkedHashMap(entries)
        if (signWith != null) {
            val digests = allEntries.mapValues { (_, data) -> Ed25519Verifier.sha256Hex(data) }
            val payload = Ed25519Verifier.buildCanonicalPayload(digests)
            val sig = Signature.getInstance("Ed25519").apply {
                initSign(signWith)
                update(payload)
            }.sign()
            allEntries[ArcPackageReader.SIGNATURE_ENTRY] = sig
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in allEntries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readsValidSignedPackageWithDex041AndAssets() {
        val kp = generateEd25519Pair()
        val archive = buildZip(
            mapOf(
                "manifest.json" to validManifest().toByteArray(),
                "classes.dex" to fakeDex(version = "041", size = 700 * 1024),
                "assets/info.json" to """{"ok":true}""".toByteArray(),
            ),
            signWith = kp.private,
        )
        val policy = TrustPolicy(trustedPublicKeys = listOf(kp.public), devMode = false)
        val pkg = ArcPackageReader.read(archive, policy)

        assertEquals("com.novacain.arc.plugin.test", pkg.manifest.id)
        assertEquals(1, pkg.dexFiles.size)
        assertEquals("""{"ok":true}""", pkg.assets["info.json"]?.toString(Charsets.UTF_8))
        assertEquals(VerificationResult.Verified(devKey = false), pkg.verification)
    }

    @Test
    fun rejectsBrokenSignatureAndTamperedFile() {
        val kp = generateEd25519Pair()
        val otherKp = generateEd25519Pair()
        val policy = TrustPolicy(trustedPublicKeys = listOf(kp.public), devMode = false)

        // Wrong key
        val wrongSig = buildZip(mapOf("manifest.json" to validManifest().toByteArray()), signWith = otherKp.private)
        expectError(PackageErrorReason.SIGNATURE_INVALID) { ArcPackageReader.read(wrongSig, policy) }

        // Tampered file after signing
        val signed = buildZip(
            mapOf(
                "manifest.json" to validManifest().toByteArray(),
                "assets/a.txt" to "clean".toByteArray(),
            ),
            signWith = kp.private,
        )
        val tampered = replaceZipEntry(signed, "assets/a.txt", "tampered".toByteArray())
        expectError(PackageErrorReason.SIGNATURE_INVALID) { ArcPackageReader.read(tampered, policy) }
    }

    @Test
    fun rejectsIncompatibleApiVersion() {
        val kp = generateEd25519Pair()
        val archive = buildZip(
            mapOf("manifest.json" to validManifest(apiVersion = 999).toByteArray()),
            signWith = kp.private,
        )
        val policy = TrustPolicy(trustedPublicKeys = listOf(kp.public))
        expectError(PackageErrorReason.UNSUPPORTED_API_VERSION) { ArcPackageReader.read(archive, policy) }
    }

    @Test
    fun devModeAllowsUnsignedAndDevKeyButRejectsTamperedSignature() {
        val devKp = generateEd25519Pair()
        val unsigned = buildZip(mapOf("manifest.json" to validManifest().toByteArray()))
        val prodPolicy = TrustPolicy(devMode = false)
        val devPolicy = TrustPolicy(devMode = true, devPublicKeys = listOf(devKp.public))

        expectError(PackageErrorReason.SIGNATURE_INVALID) { ArcPackageReader.read(unsigned, prodPolicy) }
        assertEquals(
            VerificationResult.UnsignedAllowedByDevMode,
            ArcPackageReader.read(unsigned, devPolicy).verification,
        )

        val devSigned = buildZip(
            mapOf("manifest.json" to validManifest().toByteArray()),
            signWith = devKp.private,
        )
        assertEquals(
            VerificationResult.Verified(devKey = true),
            ArcPackageReader.read(devSigned, devPolicy).verification,
        )

        val badSig = buildZip(
            mapOf(
                "manifest.json" to validManifest().toByteArray(),
                "signature.ed25519" to ByteArray(64) { 0x42 },
            ),
        )
        expectError(PackageErrorReason.SIGNATURE_INVALID) { ArcPackageReader.read(badSig, devPolicy) }
    }

    @Test
    fun enforcesExplicitSystemServerFlagForAndroidTarget() {
        val devPolicy = TrustPolicy(devMode = true)
        val missingFlag = buildZip(
            mapOf(
                "manifest.json" to validManifest(
                    targetsJson = """[{"package":"android"}]""",
                    capabilitiesJson = """["system_server"]""",
                ).toByteArray(),
            ),
        )
        expectError(PackageErrorReason.INVALID_MANIFEST) { ArcPackageReader.read(missingFlag, devPolicy) }

        val validAndroid = buildZip(
            mapOf(
                "manifest.json" to validManifest(
                    targetsJson = """[{"package":"android","allowSystemServer":true}]""",
                    capabilitiesJson = """["system_server"]""",
                ).toByteArray(),
            ),
        )
        val pkg = ArcPackageReader.read(validAndroid, devPolicy)
        assertTrue(pkg.manifest.targetFor("android")?.allowSystemServer == true)
    }

    @Test
    fun parsesActivityExportPolicyWithBackwardCompatibility() {
        val devPolicy = TrustPolicy(devMode = true)
        val manifestJson = """
            {
              "formatVersion": 2,
              "id": "com.novacain.arc.plugin.test",
              "version": "1.0.0",
              "versionCode": 1,
              "apiVersion": 1,
              "name": "Test Plugin",
              "targets": [{"package": "com.android.systemui"}],
              "classLoader": "isolated",
              "entryClass": "com.example.TestPlugin",
              "components": {
                "activities": [
                  "com.example.InternalActivity",
                  "com.example.ListedExportActivity",
                  { "class": "com.example.InlineExportActivity", "exported": true }
                ],
                "exportedActivities": ["com.example.ListedExportActivity"]
              },
              "capabilities": ["activity"]
            }
        """.trimIndent()
        val pkg = ArcPackageReader.read(buildZip(mapOf("manifest.json" to manifestJson.toByteArray())), devPolicy)
        val comps = pkg.manifest.components
        assertTrue(comps.isActivityDeclared("com.example.InternalActivity"))
        assertFalse(comps.isActivityExported("com.example.InternalActivity"))
        assertTrue(comps.isActivityExported("com.example.ListedExportActivity"))
        assertTrue(comps.isActivityExported("com.example.InlineExportActivity"))

        val undeclaredExportJson = """
            {
              "formatVersion": 2,
              "id": "com.novacain.arc.plugin.test",
              "version": "1.0.0",
              "versionCode": 1,
              "apiVersion": 1,
              "name": "Test Plugin",
              "targets": [{"package": "com.android.systemui"}],
              "classLoader": "isolated",
              "entryClass": "com.example.TestPlugin",
              "components": {
                "activities": ["com.example.InternalActivity"],
                "exportedActivities": ["com.example.MissingActivity"]
              },
              "capabilities": ["activity"]
            }
        """.trimIndent()
        expectError(PackageErrorReason.INVALID_MANIFEST) {
            ArcPackageReader.read(buildZip(mapOf("manifest.json" to undeclaredExportJson.toByteArray())), devPolicy)
        }
    }

    @Test
    fun verifiesArchiveSignedByPythonArcPackerOpenSsl() {
        val packer = java.io.File("../tools/arc-packer.py").takeIf { it.isFile }
            ?: java.io.File("tools/arc-packer.py")
        assertTrue("arc-packer.py not found", packer.isFile)

        val tmpDir = java.nio.file.Files.createTempDirectory("arc-interop-").toFile()
        try {
            val privPem = java.io.File(tmpDir, "dev.key.pem")
            val pubPem = java.io.File(tmpDir, "dev.pub.pem")
            val srcDir = java.io.File(tmpDir, "src").apply { mkdirs() }
            java.io.File(srcDir, "assets").mkdirs()
            java.io.File(srcDir, "manifest.json").writeText(validManifest())
            java.io.File(srcDir, "classes.dex").writeBytes(fakeDex(version = "041", size = 256))
            java.io.File(srcDir, "assets/probe.json").writeText("""{"interop":true}""")
            val outArc = java.io.File(tmpDir, "interop.arc")

            fun runPython(vararg args: String) {
                val proc = ProcessBuilder(listOf("python3", packer.absolutePath) + args)
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader().readText()
                assertEquals("Command failed: $out", 0, proc.waitFor())
            }

            runPython("keygen", "--private-key", privPem.absolutePath, "--public-key", pubPem.absolutePath)
            runPython("pack", srcDir.absolutePath, "-o", outArc.absolutePath, "--private-key", privPem.absolutePath)

            val pubKey = Ed25519Verifier.publicKeyFromPem(pubPem.readText())
            val policy = TrustPolicy(trustedPublicKeys = listOf(pubKey), devMode = false)
            val pkg = ArcPackageReader.read(outArc, policy)
            assertEquals("com.novacain.arc.plugin.test", pkg.manifest.id)
            assertEquals(VerificationResult.Verified(devKey = false), pkg.verification)
            assertEquals("""{"interop":true}""", pkg.assets["probe.json"]?.toString(Charsets.UTF_8))

            val tampered = replaceZipEntry(outArc.readBytes(), "assets/probe.json", """{"interop":false}""".toByteArray())
            expectError(PackageErrorReason.SIGNATURE_INVALID) { ArcPackageReader.read(tampered, policy) }

            val installed = ArcPackageReader.readInstalled(outArc.readBytes())
            assertEquals("com.novacain.arc.plugin.test", installed.manifest.id)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private fun replaceZipEntry(zipBytes: ByteArray, targetName: String, newContent: ByteArray): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        java.util.zip.ZipInputStream(zipBytes.inputStream()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val data = zin.readAllBytes()
                entries[e.name] = if (e.name == targetName) newContent else data
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        return buildZip(entries, signWith = null)
    }

    private fun expectError(expected: PackageErrorReason, block: () -> Unit) {
        try {
            block()
            fail("Expected ArcPackageException($expected)")
        } catch (e: ArcPackageException) {
            assertEquals(expected, e.reason)
        }
    }
}
