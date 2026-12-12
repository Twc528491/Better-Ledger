package io.github.twc528491.betterledger.data.update

import io.github.twc528491.betterledger.BuildConfig
import io.github.twc528491.betterledger.domain.update.UpdateRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub Releases 轻量客户端：
 * - 复用标准库 [HttpURLConnection]，不引入第三方网络库；
 * - 仅访问 GitHub 官方接口与资产链接，手动跟随重定向并逐跳校验域名，严禁第三方镜像。
 */
class GitHubUpdateClient(
    private val releasesApiUrl: String = UpdateRules.RELEASES_API_URL,
    private val userAgent: String = "BetterLedger/${BuildConfig.VERSION_NAME} (Android)",
) {

    suspend fun fetchReleases(): List<GitHubReleaseDto> = withContext(Dispatchers.IO) {
        val body = fetchText(
            url = releasesApiUrl,
            accept = "application/vnd.github+json",
            maxBytes = MAX_RELEASES_JSON_BYTES,
        )
        UpdateManifestParser.parseReleases(body)
    }

    suspend fun fetchManifest(manifestUrl: String): UpdateManifest = withContext(Dispatchers.IO) {
        val body = fetchText(
            url = manifestUrl,
            accept = "application/json",
            maxBytes = MAX_MANIFEST_JSON_BYTES,
        )
        UpdateManifestParser.parseManifest(body)
    }

    suspend fun downloadApk(
        downloadUrl: String,
        destination: File,
        expectedSizeBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        require(expectedSizeBytes > 0L) { "expectedSizeBytes must be positive" }
        val parent = destination.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val partFile = File(parent, "${destination.name}.part")
        if (partFile.exists()) partFile.delete()

        val connection = openValidatedConnection(
            initialUrl = downloadUrl,
            accept = "application/octet-stream",
            readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
        )
        try {
            val remoteLength = connection.contentLengthLong
            if (remoteLength > 0L && remoteLength != expectedSizeBytes) {
                throw IOException(
                    "Remote Content-Length ($remoteLength) does not match manifest size ($expectedSizeBytes)",
                )
            }
            val maxAllowedBytes = expectedSizeBytes
            var downloaded = 0L
            var lastReportedBytes = -1L

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > maxAllowedBytes) {
                            throw IOException("Downloaded APK exceeds manifest expected size ($maxAllowedBytes)")
                        }
                        output.write(buffer, 0, read)
                        if (downloaded - lastReportedBytes >= PROGRESS_STEP_BYTES || downloaded >= expectedSizeBytes) {
                            lastReportedBytes = downloaded
                            onProgress(downloaded, expectedSizeBytes)
                        }
                    }
                    output.fd.sync()
                }
            }

            if (downloaded != expectedSizeBytes) {
                throw IOException("Downloaded APK size ($downloaded) does not match manifest size ($expectedSizeBytes)")
            }
            if (destination.exists() && !destination.delete()) {
                throw IOException("Could not replace previous cached APK")
            }
            if (!partFile.renameTo(destination)) {
                throw IOException("Could not finalize downloaded APK")
            }
            onProgress(downloaded, expectedSizeBytes)
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun fetchText(
        url: String,
        accept: String,
        maxBytes: Int,
    ): String {
        val connection = openValidatedConnection(
            initialUrl = url,
            accept = accept,
            readTimeoutMs = API_READ_TIMEOUT_MS,
        )
        try {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            connection.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (out.size() + read > maxBytes) {
                        throw IOException("Response exceeds size limit ($maxBytes bytes)")
                    }
                    out.write(buffer, 0, read)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            connection.disconnect()
        }
    }

    private fun openValidatedConnection(
        initialUrl: String,
        accept: String,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            if (!UpdateRules.isAllowedGitHubUrl(currentUrl)) {
                throw SecurityException("Disallowed update URL: $currentUrl")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in REDIRECT_CODES) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("HTTP $code redirect missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IOException("HTTP $code while requesting GitHub release data")
            }
        }
        throw IOException("Too many redirects while requesting GitHub release data")
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val API_READ_TIMEOUT_MS = 20_000
        const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
        const val MAX_REDIRECTS = 5
        const val MAX_RELEASES_JSON_BYTES = 1024 * 1024
        const val MAX_MANIFEST_JSON_BYTES = 256 * 1024
        const val PROGRESS_STEP_BYTES = 32 * 1024L
        val REDIRECT_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308,
        )
    }
}
