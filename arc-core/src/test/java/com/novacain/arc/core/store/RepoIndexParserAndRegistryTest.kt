package com.novacain.arc.core.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import com.novacain.arc.runtime.pkg.OfficialSigningKey
import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files

class RepoIndexParserAndRegistryTest {
    private fun sampleRepoJson(
        downloadUrl: String = "plugins/dev.novacain.arc.glass-1.0.0.arc",
        sha256: String = "a".repeat(64),
        changelogField: String? = null,
    ): String {
        val extraChangelog = if (changelogField != null) ",\n              \"changelog\": $changelogField" else ""
        return """
        {
          "schemaVersion": 1,
          "repoId": "official",
          "name": "Official arc Repository",
          "description": "Curated plugins for arc",
          "signingPublicKey": "MCowBQYDK2VwAyEA65Ar1zbeYa8CVfm/8SiLGUYJv524qh/l+BLQLKB/y/0=",
          "plugins": [
            {
              "id": "dev.novacain.arc.glass",
              "name": "Glass Shade & Drawer",
              "description": "Frosted glass blur for QS and launcher drawer.",
              "author": "NovaCain",
              "category": "visual",
              "version": "1.0.0",
              "versionCode": 1,
              "apiVersion": 1,
              "targets": ["com.android.systemui", "com.nothing.launcher"],
              "allowSystemServer": false,
              "hasScript": false,
              "hasDex": true,
              "sha256": "$sha256",
              "sizeBytes": 12345,
              "downloadUrl": "$downloadUrl"$extraChangelog
            }
          ]
        }
    """.trimIndent()
    }

    @Test
    fun parsesValidRepoJsonAndRejectsInvalidSchemaOrSha() {
        val index = RepoIndexParser.parse(sampleRepoJson())
        assertEquals(1, index.schemaVersion)
        assertEquals("official", index.repoId)
        assertEquals(1, index.plugins.size)
        val entry = index.plugins.single()
        assertEquals(PluginCategory.VISUAL, entry.category)
        assertEquals(listOf("com.android.systemui", "com.nothing.launcher"), entry.targets)
        assertTrue(entry.hasDex)
        assertFalse(entry.allowSystemServer)

        try {
            RepoIndexParser.parse(sampleRepoJson().replace("\"schemaVersion\": 1", "\"schemaVersion\": 99"))
            fail("Expected schemaVersion error")
        } catch (_: IllegalArgumentException) {
        }

        try {
            RepoIndexParser.parse(sampleRepoJson(sha256 = "not-a-sha"))
            fail("Expected sha256 validation error")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun resolvesRelativeAndAbsoluteUrlsAndRejectsUnsafePaths() {
        assertEquals(
            "https://novacain.dev/arc/plugins/glass.arc",
            RepoIndexParser.resolveDownloadUrl(
                "https://novacain.dev/arc/repo.json",
                "plugins/glass.arc",
            ),
        )
        assertEquals(
            "https://cdn.example.com/glass.arc",
            RepoIndexParser.resolveDownloadUrl(
                "https://novacain.dev/arc/repo.json",
                "https://cdn.example.com/glass.arc",
            ),
        )
        for (bad in listOf("../escape.arc", "/etc/passwd", "http://insecure.example/a.arc", "file:///data/a.arc")) {
            try {
                RepoIndexParser.resolveDownloadUrl("https://novacain.dev/arc/repo.json", bad)
                fail("Expected rejection for '$bad'")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun registryManagesSourcesValidatesHttpsAndPersistsCache() {
        val dir = Files.createTempDirectory("repo-registry-").toFile()
        try {
            val registry = RepositoryRegistry(dir)
            assertEquals(listOf("official"), registry.listSources().map { it.id })

            try {
                registry.addSource("Insecure", "http://example.com/repo.json", allowInsecure = false)
                fail("Expected HTTP URL rejection")
            } catch (_: IllegalArgumentException) {
            }

            val custom = registry.addSource("Community Repo", "https://community.example.com/arc/repo.json")
            assertEquals("community-repo", custom.id)
            assertTrue(custom.enabled)

            val cached = registry.saveCachedIndex(custom.id, sampleRepoJson(), fetchedAtMs = 42_000L)
            assertEquals(1, cached.index.plugins.size)

            val reloaded = RepositoryRegistry(dir)
            assertEquals(2, reloaded.listSources().size)
            val loadedCache = reloaded.loadCachedIndex(custom.id)
            assertNotNull(loadedCache)
            assertEquals(42_000L, loadedCache?.fetchedAtMs)

            try {
                reloaded.removeSource("official")
                fail("Expected built-in removal rejection")
            } catch (_: IllegalArgumentException) {
            }

            assertTrue(reloaded.removeSource(custom.id))
            assertNull(reloaded.getSource(custom.id))
            assertNull(reloaded.loadCachedIndex(custom.id))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun normalizesGithubPagesShorthandAndRejectsDuplicateOrInvalidUrls() {
        val dir = Files.createTempDirectory("repo-normalize-").toFile()
        try {
            val registry = RepositoryRegistry(dir)
            val added = registry.addSource("", "  Community/Plugins  ")
            assertEquals("https://community.github.io/Plugins/repo.json", added.indexUrl)
            assertThrows(IllegalArgumentException::class.java) {
                registry.addSource("Duplicate", "HTTPS://COMMUNITY.github.io:443/Plugins/repo.json")
            }
            assertThrows(IllegalArgumentException::class.java) {
                registry.addSource("Duplicate official", "NOVACA1N/arc-repo")
            }
            for (bad in listOf("owner/..", "owner/repo.git", "https://example.com", "https://u@example.com/repo.json",
                "https://example.com/repo.json#fragment", "bundled://arc-repo/repo.json")) {
                assertThrows(IllegalArgumentException::class.java) { RepoIndexParser.normalizeIndexUrl(bad) }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun officialVerificationRequiresBothUrlAndKeyAndInvalidatesMismatchedCache() {
        val dir = Files.createTempDirectory("repo-verify-").toFile()
        try {
            val registry = RepositoryRegistry(dir)
            val impostor = registry.addSource(OfficialRepository.NAME, "mirror/arc-repo")
            val officialJson = sampleRepoJson().replace(
                RepoIndexParser.parse(sampleRepoJson()).signingPublicKey!!,
                OfficialSigningKey.SPKI_BASE64,
            )
            assertFalse(registry.getSource("official")!!.isOfficialVerified)
            registry.saveCachedIndex(impostor.id, officialJson)
            assertFalse(registry.getSource(impostor.id)!!.isOfficialVerified)
            val official = registry.saveCachedIndex("official", officialJson).index
            assertTrue(RepositoryRegistry(dir).getSource("official")!!.isOfficialVerified)
            val spoofedEntry = official.plugins.single().copy(signingPublicKey = "invalid")
            assertThrows(IllegalArgumentException::class.java) {
                OfficialRepository.sourceKey(OfficialRepository.INDEX_URL, official, spoofedEntry)
            }
            assertThrows(IllegalArgumentException::class.java) { registry.saveCachedIndex("official", sampleRepoJson()) }
            assertFalse(registry.getSource("official")!!.isOfficialVerified)
            assertNull(registry.loadCachedIndex("official"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun migratesLegacySourcesWithoutReusingOldOfficialCache() {
        val dir = Files.createTempDirectory("repo-migration-").toFile()
        try {
            dir.resolve("repos.json").writeText("""
                {"sources":[
                  {"id":"official","name":"Old Official","indexUrl":"https://old.example/repo.json","enabled":false},
                  {"id":"bundled","name":"Bundled","indexUrl":"bundled://arc-repo/repo.json"},
                  {"id":"community","name":"Community","indexUrl":"https://community.example/repo.json"}
                ]}
            """.trimIndent())
            val cacheDir = dir.resolve("cache").apply { mkdir() }
            cacheDir.resolve("official.json").writeText(org.json.JSONObject().put("rawJson", sampleRepoJson()).toString())
            val registry = RepositoryRegistry(dir)
            assertEquals(listOf("official", "community"), registry.listSources().map { it.id })
            assertEquals(OfficialRepository.INDEX_URL, registry.getSource("official")!!.indexUrl)
            assertFalse(registry.getSource("official")!!.enabled)
            assertNull(registry.loadCachedIndex("official"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun parsesOptionalChangelogWithBackwardCompatibility() {
        val withoutChangelog = RepoIndexParser.parse(sampleRepoJson())
        assertNull(withoutChangelog.plugins.single().changelog)

        val withChangelog = RepoIndexParser.parse(sampleRepoJson(changelogField = "\"Fixed blur flicker\""))
        assertEquals("Fixed blur flicker", withChangelog.plugins.single().changelog)

        val withNullChangelog = RepoIndexParser.parse(sampleRepoJson(changelogField = "null"))
        assertNull(withNullChangelog.plugins.single().changelog)

        val withBlankChangelog = RepoIndexParser.parse(sampleRepoJson(changelogField = "\"   \""))
        assertNull(withBlankChangelog.plugins.single().changelog)
    }
}
