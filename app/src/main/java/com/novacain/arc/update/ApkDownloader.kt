package com.novacain.arc.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ApkDownloader(
    cacheDir: File,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) {
    val dir = File(cacheDir, "updates")

    suspend fun download(
        release: AppRelease,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Cannot create updates cache directory")
        }
        val safeTag = release.tag.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(dir, "arc-$safeTag.apk")
        val partFile = File(dir, "arc-$safeTag.apk.part")
        partFile.delete()

        try {
            downloadWithRedirects(
                initialUrl = release.apkUrl,
                expectedSize = release.apkSizeBytes,
                partFile = partFile,
                onProgress = onProgress,
            )
            if (release.apkSizeBytes > 0L && partFile.length() != release.apkSizeBytes) {
                throw IOException(
                    "Downloaded APK size mismatch: ${partFile.length()} != ${release.apkSizeBytes}",
                )
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!partFile.renameTo(targetFile)) {
                throw IOException("Failed to finalize downloaded APK")
            }
            targetFile
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        }
    }

    fun cleanup() {
        val files = dir.listFiles() ?: return
        for (file in files) {
            runCatching { file.delete() }
        }
    }

    private suspend fun downloadWithRedirects(
        initialUrl: String,
        expectedSize: Long,
        partFile: File,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ) {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            currentCoroutineContext().ensureActive()
            val parsed = URL(currentUrl)
            require(parsed.protocol.equals("https", ignoreCase = true)) {
                "Only HTTPS download URLs are allowed"
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
            }
            try {
                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    val location = conn.getHeaderField("Location")?.trim()
                        ?: throw IOException("HTTP $code without Location header")
                    val resolved = URL(parsed, location)
                    if (!resolved.protocol.equals("https", ignoreCase = true)) {
                        throw IOException("Blocked non-HTTPS redirect to $resolved")
                    }
                    currentUrl = resolved.toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("Download failed with HTTP $code")
                }

                val totalBytes = when {
                    expectedSize > 0L -> expectedSize
                    conn.contentLengthLong > 0L -> conn.contentLengthLong
                    else -> -1L
                }

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var downloaded = 0L
                        var lastReportedPct = -1
                        onProgress(0L, totalBytes)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    onProgress(downloaded, totalBytes)
                                }
                            } else {
                                onProgress(downloaded, -1L)
                            }
                        }
                        output.fd.sync()
                        onProgress(downloaded, totalBytes)
                    }
                }
                return
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Too many redirects downloading APK")
    }

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val BUFFER_SIZE = 64 * 1024
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
