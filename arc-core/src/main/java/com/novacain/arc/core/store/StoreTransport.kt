package com.novacain.arc.core.store

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

interface StoreHttpClient {
    fun fetchBytes(url: String, maxBytes: Long): ByteArray
}

class HttpUrlConnectionStoreClient(
    private val allowInsecure: Boolean = false,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : StoreHttpClient {
    override fun fetchBytes(url: String, maxBytes: Long): ByteArray {
        var currentUrl = url
        for (hop in 0..MAX_REDIRECTS) {
            val parsed = try {
                URL(currentUrl)
            } catch (e: Exception) {
                throw StoreException(StoreErrorReason.INVALID_URL, "Invalid URL '$currentUrl'", e)
            }
            val protocol = parsed.protocol.lowercase()
            require(protocol == "https" || (allowInsecure && protocol == "http")) {
                "Disallowed URL protocol '$protocol' for $currentUrl"
            }
            val conn = try {
                (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                }
            } catch (e: Exception) {
                throw StoreException(StoreErrorReason.DOWNLOAD_FAILED, "Connection error fetching $currentUrl: ${e.message}", e)
            }
            try {
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")?.trim()
                        ?: throw StoreException(StoreErrorReason.DOWNLOAD_FAILED, "HTTP $code without Location for $currentUrl")
                    val resolved = URL(parsed, location).toString()
                    val nextProto = URL(resolved).protocol.lowercase()
                    if (protocol == "https" && nextProto != "https") {
                        throw StoreException(StoreErrorReason.INVALID_URL, "Blocked HTTPS->HTTP redirect to $resolved")
                    }
                    if (!RepoIndexParser.isValidFetchUrl(resolved, allowInsecure = allowInsecure)) {
                        throw StoreException(StoreErrorReason.INVALID_URL, "Blocked redirect to invalid URL '$resolved'")
                    }
                    currentUrl = resolved
                    continue
                }
                if (code !in 200..299) {
                    throw StoreException(
                        StoreErrorReason.DOWNLOAD_FAILED,
                        "HTTP $code fetching $currentUrl",
                    )
                }
                val contentLength = conn.contentLengthLong
                if (contentLength > maxBytes) {
                    throw StoreException(
                        StoreErrorReason.SIZE_MISMATCH,
                        "Payload from $currentUrl declares $contentLength bytes (max $maxBytes)",
                    )
                }
                return conn.inputStream.use { readBoundedBytes(it, maxBytes, currentUrl) }
            } catch (e: StoreException) {
                throw e
            } catch (e: Exception) {
                throw StoreException(StoreErrorReason.DOWNLOAD_FAILED, "Network error fetching $currentUrl: ${e.message}", e)
            } finally {
                conn.disconnect()
            }
        }
        throw StoreException(StoreErrorReason.DOWNLOAD_FAILED, "Too many redirects fetching $url")
    }

    companion object {
        private const val MAX_REDIRECTS = 5
    }
}

class StoreFetcher(
    private val httpClient: StoreHttpClient = HttpUrlConnectionStoreClient(),
    private val allowInsecure: Boolean = false,
) {
    fun fetchBytes(url: String, maxBytes: Long): ByteArray {
        require(RepoIndexParser.isValidFetchUrl(url, allowInsecure = allowInsecure)) {
            "Invalid fetch URL '$url'"
        }
        return httpClient.fetchBytes(url, maxBytes)
    }
}

internal fun readBoundedBytes(input: InputStream, maxBytes: Long, sourceLabel: String): ByteArray {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) {
            throw StoreException(
                StoreErrorReason.SIZE_MISMATCH,
                "Payload from $sourceLabel exceeds max limit of $maxBytes bytes",
            )
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
