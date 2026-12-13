package com.novacain.arc.update

import org.json.JSONArray
import org.json.JSONObject

data class AppRelease(
    val tag: String,
    val name: String,
    val body: String,
    val prerelease: Boolean,
    val publishedAt: String,
    val htmlUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val version: SemVer,
)

object GitHubReleaseParser {

    fun parseReleases(json: String): List<AppRelease> {
        val array = JSONArray(json)
        val result = ArrayList<AppRelease>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue

            val tag = obj.optString("tag_name", "").trim()
            val version = SemVer.parse(tag) ?: continue

            val assets = obj.optJSONArray("assets") ?: continue
            val apkAsset = findFirstApkAsset(assets) ?: continue

            val name = obj.optString("name", "").trim().ifEmpty { tag }
            val body = if (obj.isNull("body")) "" else obj.optString("body", "")
            val prerelease = obj.optBoolean("prerelease", false)
            val publishedAt = obj.optString("published_at", "")
            val htmlUrl = obj.optString("html_url", "")

            result += AppRelease(
                tag = tag,
                name = name,
                body = body,
                prerelease = prerelease,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                apkName = apkAsset.first,
                apkUrl = apkAsset.second,
                apkSizeBytes = apkAsset.third,
                version = version,
            )
        }
        return result
    }

    fun pickLatestNewer(releases: List<AppRelease>, currentVersion: String): AppRelease? {
        val current = SemVer.parse(currentVersion) ?: return null
        return releases
            .filter { it.version > current }
            .maxByOrNull { it.version }
    }

    fun toJson(release: AppRelease): String {
        return JSONObject().apply {
            put("tag", release.tag)
            put("name", release.name)
            put("body", release.body)
            put("prerelease", release.prerelease)
            put("publishedAt", release.publishedAt)
            put("htmlUrl", release.htmlUrl)
            put("apkName", release.apkName)
            put("apkUrl", release.apkUrl)
            put("apkSizeBytes", release.apkSizeBytes)
        }.toString()
    }

    fun fromJson(raw: String): AppRelease? = runCatching {
        val obj = JSONObject(raw)
        val tag = obj.optString("tag", "").trim()
        val version = SemVer.parse(tag) ?: return@runCatching null
        val apkUrl = obj.optString("apkUrl", "").trim()
        if (!apkUrl.startsWith("https://", ignoreCase = true)) return@runCatching null
        val apkName = obj.optString("apkName", "").trim()
        if (apkName.isEmpty()) return@runCatching null

        AppRelease(
            tag = tag,
            name = obj.optString("name", "").trim().ifEmpty { tag },
            body = if (obj.isNull("body")) "" else obj.optString("body", ""),
            prerelease = obj.optBoolean("prerelease", false),
            publishedAt = obj.optString("publishedAt", ""),
            htmlUrl = obj.optString("htmlUrl", ""),
            apkName = apkName,
            apkUrl = apkUrl,
            apkSizeBytes = obj.optLong("apkSizeBytes", -1L),
            version = version,
        )
    }.getOrNull()

    private fun findFirstApkAsset(assets: JSONArray): Triple<String, String, Long>? {
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val assetName = asset.optString("name", "").trim()
            if (!assetName.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url", "").trim()
            if (!url.startsWith("https://", ignoreCase = true)) continue
            val size = asset.optLong("size", -1L)
            return Triple(assetName, url, size)
        }
        return null
    }
}
