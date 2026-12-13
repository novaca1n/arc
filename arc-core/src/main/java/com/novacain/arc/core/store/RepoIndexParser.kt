package com.novacain.arc.core.store

import com.novacain.arc.core.ipc.PrefsAccess
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

object RepoIndexParser {
    const val SUPPORTED_SCHEMA_VERSION = 1
    private val sha256Pattern = Regex("^[0-9a-f]{64}$")

    fun parse(rawJson: String): RepoIndex {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported repo.json schemaVersion: $schemaVersion (expected $SUPPORTED_SCHEMA_VERSION)"
        }

        val repoId = root.optString("repoId", "").trim()
        require(repoId.isNotEmpty()) { "repo.json 'repoId' must not be blank" }
        val name = root.optString("name", "").trim()
        require(name.isNotEmpty()) { "repo.json 'name' must not be blank" }
        val description = root.optString("description", "").trim()
        val signingPublicKey = root.optString("signingPublicKey", "").trim().takeIf { it.isNotEmpty() }

        val pluginsArr = root.optJSONArray("plugins")
            ?: throw IllegalArgumentException("repo.json 'plugins' must be an array")
        val seenIds = HashSet<String>()
        val plugins = ArrayList<RepoPluginEntry>(pluginsArr.length())
        for (i in 0 until pluginsArr.length()) {
            val obj = pluginsArr.optJSONObject(i)
                ?: throw IllegalArgumentException("plugins[$i] must be a JSON object")
            val entry = parsePluginEntry(obj)
            require(seenIds.add(entry.id)) { "Duplicate plugin id '${entry.id}' in repo.json" }
            plugins += entry
        }

        return RepoIndex(
            schemaVersion = schemaVersion,
            repoId = repoId,
            name = name,
            description = description,
            signingPublicKey = signingPublicKey,
            plugins = plugins,
        )
    }

    private fun parsePluginEntry(obj: JSONObject): RepoPluginEntry {
        val id = obj.optString("id", "").trim()
        require(PrefsAccess.isValidPluginId(id)) { "Invalid plugin id '$id' in repo.json" }
        val name = obj.optString("name", "").trim()
        require(name.isNotEmpty()) { "Plugin '$id' name must not be blank" }
        val description = obj.optString("description", "").trim()
        val author = obj.optString("author", "").trim()
        require(author.isNotEmpty()) { "Plugin '$id' author must not be blank" }
        val category = PluginCategory.parse(obj.optString("category", ""))
        val version = obj.optString("version", "").trim()
        require(version.isNotEmpty()) { "Plugin '$id' version must not be blank" }
        val versionCode = obj.optInt("versionCode", 0)
        require(versionCode >= 1) { "Plugin '$id' versionCode must be >= 1" }
        val apiVersion = obj.optInt("apiVersion", 0)
        require(apiVersion >= 1) { "Plugin '$id' apiVersion must be >= 1" }

        val targets = parseTargets(obj.optJSONArray("targets"), id)
        val allowSystemServer = obj.optBoolean("allowSystemServer", false)
        val hasScript = obj.optBoolean("hasScript", false)
        val hasDex = obj.optBoolean("hasDex", false)
        val sha256 = obj.optString("sha256", "").trim().lowercase()
        require(sha256Pattern.matches(sha256)) { "Plugin '$id' has invalid sha256 '$sha256'" }
        val sizeBytes = obj.optLong("sizeBytes", -1L)
        require(sizeBytes >= 0L) { "Plugin '$id' sizeBytes must be >= 0" }
        val downloadUrl = obj.optString("downloadUrl", "").trim()
        require(downloadUrl.isNotEmpty()) { "Plugin '$id' downloadUrl must not be blank" }
        val signingPublicKey = obj.optString("signingPublicKey", "").trim().takeIf { it.isNotEmpty() }
        val changelog = if (obj.isNull("changelog")) {
            null
        } else {
            obj.optString("changelog", "").trim().takeIf { it.isNotEmpty() }
        }

        return RepoPluginEntry(
            id = id,
            name = name,
            description = description,
            author = author,
            category = category,
            version = version,
            versionCode = versionCode,
            apiVersion = apiVersion,
            targets = targets,
            allowSystemServer = allowSystemServer,
            hasScript = hasScript,
            hasDex = hasDex,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            downloadUrl = downloadUrl,
            signingPublicKey = signingPublicKey,
            changelog = changelog,
        )
    }

    private fun parseTargets(arr: JSONArray?, pluginId: String): List<String> {
        require(arr != null && arr.length() > 0) { "Plugin '$pluginId' targets must be non-empty" }
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i, "").trim()
                require(pkg.isNotEmpty()) { "Plugin '$pluginId' target[$i] must not be blank" }
                add(pkg)
            }
        }
    }

    private val githubSlug = Regex(
        "([a-z0-9](?:[a-z0-9-]{0,37}[a-z0-9])?)/([a-z0-9_.-]{1,100})",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeIndexUrl(value: String, allowInsecure: Boolean = false): String {
        val input = value.trim()
        val slug = githubSlug.matchEntire(input)
        val url = if (slug != null) {
            val (owner, repo) = slug.destructured
            require(repo != "." && repo != ".." && !repo.endsWith(".git", ignoreCase = true)) {
                "Enter a GitHub owner/repo name"
            }
            "https://${owner.lowercase(Locale.ROOT)}.github.io/$repo/repo.json"
        } else input

        val uri = runCatching { URI(url).normalize() }.getOrNull()
        require(uri != null && isValidFetchUrl(uri, allowInsecure) &&
            uri.rawPath.endsWith("/repo.json") && uri.rawFragment == null
        ) { "Enter a GitHub owner/repo or an HTTPS URL ending in /repo.json" }

        val scheme = uri.scheme.lowercase(Locale.ROOT)
        val host = uri.host.lowercase(Locale.ROOT)
        val defaultPort = if (scheme == "https") 443 else 80
        val port = if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "$scheme://$host$port${uri.rawPath}$query"
    }

    internal fun isValidFetchUrl(url: String, allowInsecure: Boolean): Boolean =
        runCatching { isValidFetchUrl(URI(url), allowInsecure) }.getOrDefault(false)

    private fun isValidFetchUrl(uri: URI, allowInsecure: Boolean): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        return (scheme == "https" || (allowInsecure && scheme == "http")) &&
            !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            (uri.port == -1 || uri.port in 1..65535)
    }

    fun resolveDownloadUrl(
        indexUrl: String,
        downloadUrl: String,
        allowInsecure: Boolean = false,
    ): String {
        val cleanDownload = downloadUrl.trim()
        require(cleanDownload.isNotEmpty() && '\\' !in cleanDownload) {
            "Invalid downloadUrl '$downloadUrl'"
        }

        val parsedDownload = runCatching { URI(cleanDownload) }.getOrNull()
            ?: throw IllegalArgumentException("Malformed downloadUrl '$downloadUrl'")
        if (parsedDownload.scheme != null) {
            require(isValidFetchUrl(parsedDownload, allowInsecure)) {
                "Invalid HTTPS downloadUrl '$downloadUrl'"
            }
            return parsedDownload.toString()
        }

        require(!cleanDownload.startsWith("/") && cleanDownload.split('/').none { it == ".." || it.isEmpty() }) {
            "Unsafe relative downloadUrl '$downloadUrl'"
        }

        return URI(normalizeIndexUrl(indexUrl, allowInsecure)).resolve(parsedDownload).normalize().toString()
    }
}
