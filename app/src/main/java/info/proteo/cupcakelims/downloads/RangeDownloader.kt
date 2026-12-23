package info.proteo.cupcakelims.downloads

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject

class RangeDownloader @Inject constructor(private val okHttpClient: OkHttpClient) {

    suspend fun fetch(
        url: String,
        partial: File,
        expectedBytes: Long,
        onProgress: (received: Long, total: Long) -> Unit
    ): Long {
        partial.parentFile?.mkdirs()
        val existing = if (partial.exists()) partial.length() else 0L
        val builder = Request.Builder().url(url)
        if (existing > 0) builder.header("Range", "bytes=$existing-")
        okHttpClient.newCall(builder.build()).execute().use { response ->
            if (response.code == 416 && existing > 0) {
                partial.delete()
                throw IOException("The server refused to resume the download")
            }
            if (!response.isSuccessful) throw IOException("Download failed (HTTP ${response.code})")
            val body = response.body
            val resumed = response.code == 206 && existing > 0
            val start = if (resumed) existing else 0L
            val total = when {
                resumed -> totalFromContentRange(response.header("Content-Range"))
                    ?: (existing + body.contentLength()).takeIf { body.contentLength() > 0 }
                    ?: expectedBytes
                else -> body.contentLength().takeIf { it > 0 } ?: expectedBytes
            }
            var received = start
            onProgress(received, total)
            val buffer = ByteArray(BUFFER_BYTES)
            body.byteStream().use { input ->
                FileOutputStream(partial, resumed).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        received += read
                        onProgress(received, total)
                    }
                }
            }
            if (total > 0 && received != total) {
                throw IOException("The download ended early ($received of $total bytes)")
            }
            return received
        }
    }

    companion object {
        private const val BUFFER_BYTES = 64 * 1024

        fun totalFromContentRange(header: String?): Long? =
            header?.substringAfterLast('/', "")?.trim()?.toLongOrNull()

        fun verify(file: File, sha256: String?) {
            if (file.length() == 0L) throw DownloadVerificationException("The downloaded file was empty")
            if (sha256 != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(sha256, ignoreCase = true)) {
                    throw DownloadVerificationException("The downloaded file failed its checksum")
                }
            }
        }
    }
}
