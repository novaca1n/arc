package com.novacain.arc.core.store

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * DE-storage registry for official and custom HTTPS repositories
 * plus cached `repo.json` snapshots.
 */
class RepositoryRegistry(
    private val storeDir: File,
    private val writer: AtomicFileWriter = JvmAtomicFileWriter,
    private val defaultSources: List<RepoSource> = DEFAULT_SOURCES,
) {
    constructor(context: Context) : this(
        storeDir = File(
            (context.applicationContext ?: context).createDeviceProtectedStorageContext().filesDir,
            "arc-store",
        ),
        writer = AndroidAtomicFileWriter,
    )

    private val registryFile = File(storeDir, "repos.json")
    private val cacheDir = File(storeDir, "cache")
    private val sources = LinkedHashMap<String, RepoSource>()
    private var loaded = false

    @Synchronized
    fun listSources(): List<RepoSource> {
        ensureLoaded()
        return sources.values.map(::withVerification)
    }

    @Synchronized
    fun getSource(id: String): RepoSource? {
        ensureLoaded()
        return sources[id]?.let(::withVerification)
    }

    @Synchronized
    fun addSource(
        name: String,
        indexUrl: String,
        allowInsecure: Boolean = false,
        id: String? = null,
    ): RepoSource {
        ensureLoaded()
        val cleanUrl = RepoIndexParser.normalizeIndexUrl(indexUrl, allowInsecure)
        val cleanName = name.trim().ifEmpty { indexUrl.trim() }
        require(sources.values.none { it.indexUrl == cleanUrl }) {
            "Repository URL already exists: '$cleanUrl'"
        }

        val resolvedId = (id?.trim()?.takeIf { it.isNotEmpty() } ?: slugify(cleanName))
        require(sourceIdPattern.matches(resolvedId) && resolvedId != LEGACY_BUNDLED_ID) {
            "Invalid repository id"
        }
        require(resolvedId !in sources) { "Repository id '$resolvedId' already exists" }
        val source = RepoSource(
            id = resolvedId,
            name = cleanName,
            indexUrl = cleanUrl,
            enabled = true,
            builtIn = false,
        )
        sources[resolvedId] = source
        persist()
        return source
    }

    @Synchronized
    fun removeSource(id: String): Boolean {
        ensureLoaded()
        val existing = sources[id] ?: return false
        require(!existing.builtIn) { "Cannot remove built-in repository '$id'" }
        sources.remove(id)
        File(cacheDir, "$id.json").delete()
        persist()
        return true
    }

    @Synchronized
    fun setSourceEnabled(id: String, enabled: Boolean): RepoSource {
        ensureLoaded()
        val existing = sources[id] ?: throw IllegalArgumentException("Unknown repository '$id'")
        val updated = existing.copy(enabled = enabled)
        sources[id] = updated
        persist()
        return withVerification(updated)
    }

    @Synchronized
    fun saveCachedIndex(
        sourceId: String,
        rawJson: String,
        fetchedAtMs: Long = System.currentTimeMillis(),
    ): CachedRepoIndex {
        ensureLoaded()
        val source = sources[sourceId] ?: error("Unknown repository '$sourceId'")
        val index = RepoIndexParser.parse(rawJson)
        if (OfficialRepository.isOfficialUrl(source.indexUrl) &&
            !OfficialRepository.isOfficialVerified(source.indexUrl, index)
        ) {
            File(cacheDir, "$sourceId.json").delete()
            OfficialRepository.requirePinnedKey(source.indexUrl, index)
        }
        val payload = JSONObject().apply {
            put("sourceId", sourceId)
            put("indexUrl", source.indexUrl)
            put("fetchedAtMs", fetchedAtMs)
            put("rawJson", rawJson)
        }
        writer.write(File(cacheDir, "$sourceId.json"), payload.toString().toByteArray(StandardCharsets.UTF_8))
        return CachedRepoIndex(sourceId = sourceId, fetchedAtMs = fetchedAtMs, index = index)
    }

    @Synchronized
    fun loadCachedIndex(sourceId: String): CachedRepoIndex? {
        ensureLoaded()
        val source = sources[sourceId] ?: return null
        val file = File(cacheDir, "$sourceId.json")
        if (!file.isFile) return null
        return runCatching {
            val wrapper = JSONObject(file.readText(StandardCharsets.UTF_8))
            val cachedUrl = wrapper.optString("indexUrl")
            // Older custom caches are still usable. The old official endpoint must be refreshed.
            if (cachedUrl != source.indexUrl &&
                (cachedUrl.isNotEmpty() || OfficialRepository.isOfficialUrl(source.indexUrl))
            ) return null
            val fetchedAtMs = wrapper.optLong("fetchedAtMs", 0L)
            val rawJson = wrapper.optString("rawJson", "")
            val index = RepoIndexParser.parse(rawJson)
            OfficialRepository.requirePinnedKey(source.indexUrl, index)
            CachedRepoIndex(sourceId = sourceId, fetchedAtMs = fetchedAtMs, index = index)
        }.getOrNull()
    }

    private fun withVerification(source: RepoSource): RepoSource {
        if (!OfficialRepository.isOfficialUrl(source.indexUrl)) return source
        return source.copy(
            isOfficialVerified = OfficialRepository.isOfficialVerified(source.indexUrl, loadCachedIndex(source.id)?.index),
        )
    }

    private fun ensureLoaded() {
        if (loaded) return
        val next = LinkedHashMap<String, RepoSource>()
        for (def in defaultSources) {
            next[def.id] = def
        }
        if (registryFile.isFile) {
            val raw = registryFile.readText(StandardCharsets.UTF_8)
            if (raw.isNotBlank()) {
                val root = runCatching { JSONObject(raw) }.getOrNull()
                val arr = root?.optJSONArray("sources")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val name = obj.optString("name", "").trim()
                        val indexUrl = obj.optString("indexUrl", "").trim()
                        if (!sourceIdPattern.matches(id) || id == LEGACY_BUNDLED_ID || name.isEmpty()) continue
                        val enabled = obj.optBoolean("enabled", true)
                        val existing = next[id]
                        if (existing != null && existing.builtIn) {
                            next[id] = existing.copy(enabled = enabled)
                        } else {
                            val normalized = runCatching { RepoIndexParser.normalizeIndexUrl(indexUrl) }.getOrNull() ?: continue
                            if (next.values.any { it.indexUrl == normalized }) continue
                            next[id] = RepoSource(id = id, name = name, indexUrl = normalized, enabled = enabled)
                        }
                    }
                }
            }
        }
        sources.clear()
        sources.putAll(next)
        loaded = true
    }

    private fun persist() {
        val arr = JSONArray()
        for (source in sources.values) {
            arr.put(
                JSONObject().apply {
                    put("id", source.id)
                    put("name", source.name)
                    put("indexUrl", source.indexUrl)
                    put("enabled", source.enabled)
                    put("builtIn", source.builtIn)
                },
            )
        }
        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("sources", arr)
        }
        writer.write(registryFile, root.toString(2).toByteArray(StandardCharsets.UTF_8))
    }

    private fun slugify(name: String): String {
        val base = name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "repo" }
        if (base !in sources) return base
        var idx = 2
        while ("$base-$idx" in sources) idx++
        return "$base-$idx"
    }

    companion object {
        const val OFFICIAL_REPO_ID = "official"
        private const val LEGACY_BUNDLED_ID = "bundled"
        private val sourceIdPattern = Regex("[a-z0-9][a-z0-9-]*")

        val DEFAULT_SOURCES = listOf(
            RepoSource(
                id = OFFICIAL_REPO_ID,
                name = OfficialRepository.NAME,
                indexUrl = OfficialRepository.INDEX_URL,
                builtIn = true,
            ),
        )
    }
}
