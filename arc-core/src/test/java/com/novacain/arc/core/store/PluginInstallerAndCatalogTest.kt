package com.novacain.arc.core.store

import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.runtime.pkg.Ed25519Verifier
import com.novacain.arc.runtime.pkg.TrustLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginInstallerAndCatalogTest {
    private fun generatePair() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    private fun buildArc(
        id: String = "com.example.mod",
        version: String = "1.0.0",
        versionCode: Int = 1,
        targets: List<String> = listOf("com.android.systemui"),
        signWith: PrivateKey? = null,
        signingPublicKey: String? = null,
    ): ByteArray {
        val targetsJson = targets.joinToString(",") { pkg ->
            if (pkg == "android") """{"package":"android","allowSystemServer":true}""" else """{"package":"$pkg"}"""
        }
        val capsJson = if ("android" in targets) """["system_server"]""" else """["hooks"]"""
        val keyField = if (signingPublicKey != null) """"signingPublicKey":"$signingPublicKey",""" else ""
        val manifest = """
            {
              "formatVersion": 2,
              "id": "$id",
              "version": "$version",
              "versionCode": $versionCode,
              "apiVersion": 1,
              "name": "Example Mod",
              $keyField
              "targets": [$targetsJson],
              "classLoader": "isolated",
              "entryClass": "com.example.Entry",
              "capabilities": $capsJson
            }
        """.trimIndent()
        val entries = LinkedHashMap<String, ByteArray>()
        entries["manifest.json"] = manifest.toByteArray()
        if (signWith != null) {
            val digests = entries.mapValues { (_, d) -> Ed25519Verifier.sha256Hex(d) }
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

    private fun buildRepoJson(
        repoId: String,
        pluginId: String,
        version: String,
        versionCode: Int,
        arcBytes: ByteArray,
        pubKeyBase64: String,
    ): String {
        val sha = Ed25519Verifier.sha256Hex(arcBytes)
        return """
            {
              "schemaVersion": 1,
              "repoId": "$repoId",
              "name": "Test Repo",
              "description": "Test",
              "signingPublicKey": "$pubKeyBase64",
              "plugins": [
                {
                  "id": "$pluginId",
                  "name": "Example Mod",
                  "description": "Test",
                  "author": "Tester",
                  "category": "tools",
                  "version": "$version",
                  "versionCode": $versionCode,
                  "apiVersion": 1,
                  "targets": ["com.android.systemui"],
                  "allowSystemServer": false,
                  "hasScript": false,
                  "hasDex": false,
                  "sha256": "$sha",
                  "sizeBytes": ${arcBytes.size},
                  "downloadUrl": "plugins/$pluginId-$version.arc"
                }
              ]
            }
        """.trimIndent()
    }

    @Test
    fun installsFromRepoValidatesSha256AndFindsUpdates() {
        val dir = Files.createTempDirectory("installer-repo-").toFile()
        try {
            val thirdPartyKp = generatePair()
            val pubB64 = Base64.getEncoder().encodeToString(thirdPartyKp.public.encoded)
            val v1Bytes = buildArc(version = "1.0.0", versionCode = 1, signWith = thirdPartyKp.private)
            val v2Bytes = buildArc(version = "2.0.0", versionCode = 2, signWith = thirdPartyKp.private)

            val repoV1Json = buildRepoJson("community", "com.example.mod", "1.0.0", 1, v1Bytes, pubB64)
            val repoV2Json = buildRepoJson("community", "com.example.mod", "2.0.0", 2, v2Bytes, pubB64)

            val responses = mutableMapOf(
                "https://repo.example.com/repo.json" to repoV1Json.toByteArray(),
                "https://repo.example.com/plugins/com.example.mod-1.0.0.arc" to v1Bytes,
                "https://repo.example.com/plugins/com.example.mod-2.0.0.arc" to v2Bytes,
            )
            val fetcher = StoreFetcher(
                httpClient = object : StoreHttpClient {
                    override fun fetchBytes(url: String, maxBytes: Long): ByteArray =
                        responses[url] ?: throw StoreException(StoreErrorReason.DOWNLOAD_FAILED, "404 $url")
                },
            )
            val registry = RepositoryRegistry(File(dir, "store"))
            val source = registry.addSource("Community", "https://repo.example.com/repo.json")
            val backend = FilePluginBackend(File(dir, "plugins"))
            val trustStore = PluginTrustStore(File(dir, "trust.json"))
            val installer = PluginInstaller(backend, trustStore, fetcher)
            val catalog = StoreCatalogService(registry, backend, fetcher)

            val indexV1 = catalog.refreshRepository(source.id)
            val resultV1 = installer.installFromRepo(indexV1, source.indexUrl, indexV1.plugins.single())
            assertEquals(TrustLevel.TOFU, resultV1.trustLevel)
            assertEquals(listOf("com.android.systemui"), resultV1.restartPlan.hostPackagesToRestart)
            assertFalse(resultV1.restartPlan.requiresDeviceReboot)
            assertTrue(catalog.findAvailableUpdates().isEmpty())

            // Publish v2 in repo -> available update detected
            responses["https://repo.example.com/repo.json"] = repoV2Json.toByteArray()
            catalog.refreshRepository(source.id)
            val updates = catalog.findAvailableUpdates()
            assertEquals(1, updates.size)
            assertEquals(2, updates.single().availableVersionCode)

            val indexV2 = registry.loadCachedIndex(source.id)!!.index
            val v2Entry = updates.single().entry
            for (mismatched in listOf(v2Entry.copy(versionCode = 3), v2Entry.copy(id = "com.example.other"))) {
                try {
                    installer.installFromRepo(indexV2, source.indexUrl, mismatched)
                    fail("Expected INVALID_PACKAGE for mismatched catalog entry")
                } catch (e: StoreException) {
                    assertEquals(StoreErrorReason.INVALID_PACKAGE, e.reason)
                }
                assertEquals(1, backend.getInstalled(v2Entry.id)?.arcPackage?.manifest?.versionCode)
                assertEquals(null, backend.getInstalled("com.example.other"))
            }

            // Tampered bytes fail SHA-256 check
            responses["https://repo.example.com/plugins/com.example.mod-2.0.0.arc"] =
                v2Bytes.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
            try {
                installer.installFromRepo(
                    registry.loadCachedIndex(source.id)!!.index,
                    source.indexUrl,
                    updates.single().entry,
                )
                fail("Expected SHA256_MISMATCH")
            } catch (e: StoreException) {
                assertEquals(StoreErrorReason.SHA256_MISMATCH, e.reason)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun inspectBeforeInstallDetectsSystemServerUpdateDowngradeAndUninstallCleansTofu() {
        val dir = Files.createTempDirectory("installer-inspect-").toFile()
        try {
            val kp = generatePair()
            val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
            val backend = FilePluginBackend(File(dir, "plugins"))
            val trustStore = PluginTrustStore(File(dir, "trust.json"))
            val installer = PluginInstaller(backend, trustStore)

            val v2Sys = buildArc(
                id = "com.example.sys",
                version = "2.0.0",
                versionCode = 2,
                targets = listOf("android", "com.android.systemui", "com.novacain.arc"),
                signWith = kp.private,
                signingPublicKey = pubB64,
            )
            val inspectNew = installer.inspectBeforeInstall(ByteArrayInputStream(v2Sys))
            assertTrue(inspectNew.requiresSystemServer)
            assertTrue(inspectNew.restartPlan.requiresDeviceReboot)
            assertEquals(listOf("com.android.systemui"), inspectNew.restartPlan.hostPackagesToRestart)
            assertFalse(inspectNew.isUpdate)
            assertFalse(inspectNew.isDowngrade)
            assertEquals(TrustLevel.TOFU, inspectNew.trustLevel)

            installer.installFromStream(ByteArrayInputStream(v2Sys))
            assertNotNull(trustStore.getPinnedFingerprint("com.example.sys"))

            val v1Downgrade = buildArc(
                id = "com.example.sys",
                version = "1.0.0",
                versionCode = 1,
                targets = listOf("android", "com.android.systemui"),
                signWith = kp.private,
                signingPublicKey = pubB64,
            )
            val inspectDowngrade = installer.inspectBeforeInstall(v1Downgrade)
            assertTrue(inspectDowngrade.isDowngrade)
            assertFalse(inspectDowngrade.isUpdate)
            assertEquals(2, inspectDowngrade.installedVersionCode)

            val togglePlan = installer.setPluginEnabled("com.example.sys", false)
            assertTrue(togglePlan.requiresDeviceReboot)
            assertEquals(false, backend.getInstalled("com.example.sys")?.enabled)

            val uninstallPlan = installer.uninstallPlugin("com.example.sys", clearPrefs = true, clearBlobs = true)
            assertTrue(uninstallPlan.requiresDeviceReboot)
            assertNull(backend.getInstalled("com.example.sys"))
            assertNull(trustStore.getPinnedFingerprint("com.example.sys"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun affectedHostPackagesSeparatesAndroidRebootFromRegularHosts() {
        val plan = PluginInstaller.affectedHostPackages(
            listOf("com.nothing.launcher", "android", "com.android.systemui", "com.novacain.arc", "com.android.systemui"),
        )
        assertTrue(plan.requiresDeviceReboot)
        assertEquals(listOf("com.android.systemui", "com.nothing.launcher"), plan.hostPackagesToRestart)
    }

    @Test
    fun officialDownloadsRejectUnsignedAndThirdPartyPackagesEvenInDevMode() {
        val dir = Files.createTempDirectory("installer-official-").toFile()
        try {
            val signer = generatePair()
            val thirdPartyKey = Base64.getEncoder().encodeToString(signer.public.encoded)
            val signed = buildArc(signWith = signer.private, signingPublicKey = thirdPartyKey)
            val unsigned = buildArc()
            val backend = FilePluginBackend(File(dir, "plugins"))
            val installer = PluginInstaller(backend, PluginTrustStore(File(dir, "trust.json")))
            for (bytes in listOf(signed, unsigned)) {
                val error = org.junit.Assert.assertThrows(StoreException::class.java) {
                    installer.inspectBeforeInstall(bytes, thirdPartyKey, devMode = true, requireOfficialSignature = true)
                }
                assertEquals(StoreErrorReason.INVALID_PACKAGE, error.reason)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
