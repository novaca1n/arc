package com.novacain.arc.update

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

fun interface ReleaseSource {
    fun fetchReleasesJson(): String
}

enum class UpdateErrorKind {
    NETWORK,
    RATE_LIMITED,
    HTTP,
    PARSE,
}

class UpdateCheckException(
    val kind: UpdateErrorKind,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class GitHubReleaseClient(
    private val userAgent: String,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : ReleaseSource {

    override fun fetchReleasesJson(): String {
        val conn = try {
            (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", userAgent)
            }
        } catch (e: IOException) {
            throw UpdateCheckException(UpdateErrorKind.NETWORK, "Network error: ${e.message}", e)
        }

        try {
            val code = conn.responseCode
            if (code == 403 || code == 429) {
                throw UpdateCheckException(UpdateErrorKind.RATE_LIMITED, "GitHub API rate limit reached (HTTP $code)")
            }
            if (code !in 200..299) {
                throw UpdateCheckException(UpdateErrorKind.HTTP, "GitHub API returned HTTP $code")
            }
            val bytes = conn.inputStream.use { readBounded(it, MAX_RESPONSE_BYTES) }
            return String(bytes, StandardCharsets.UTF_8)
        } catch (e: UpdateCheckException) {
            throw e
        } catch (e: IOException) {
            throw UpdateCheckException(UpdateErrorKind.NETWORK, "Network error: ${e.message}", e)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw UpdateCheckException(UpdateErrorKind.PARSE, "GitHub releases response exceeds $maxBytes bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        const val RELEASES_URL = "https://api.github.com/repos/novaca1n/arc/releases?per_page=10"
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    }
}
