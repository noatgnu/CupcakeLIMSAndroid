package info.proteo.cupcakelims.ontology.data

import android.content.Context
import android.system.Os
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext
import javax.inject.Inject
import javax.inject.Singleton

private const val RELEASE_URL = "https://api.github.com/repos/noatgnu/cupcake-webgui/releases/latest"
private const val BUNDLE_DIR = "ontology-bundles"

sealed interface OntologyBundleProgress {
    data class Downloading(val receivedBytes: Long, val totalBytes: Long) : OntologyBundleProgress
    data object Saving : OntologyBundleProgress
}

@Singleton
class OntologyBundleStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val bundleDir: File
        get() = File(context.filesDir, BUNDLE_DIR).apply { if (!exists()) mkdirs() }

    fun bundleFile(typeKey: String): File = File(bundleDir, "$typeKey.sqlite")

    fun stateFor(typeKey: String): OntologyBundleState {
        val file = bundleFile(typeKey)
        return if (file.exists() && file.length() > 0) {
            OntologyBundleState(typeKey, file.lastModified(), file.length())
        } else {
            OntologyBundleState(typeKey, null, 0)
        }
    }

    fun importedTypeKeys(): Set<String> =
        OntologyRegistry.termTypeKeys.filter { stateFor(it).isImported }.toSet()

    fun deleteBundle(typeKey: String): Boolean = bundleFile(typeKey).delete()

    private suspend fun fetchAssets(): List<GitHubReleaseAsset> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub returned HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("Empty release response")
            json.decodeFromString<GitHubRelease>(body).assets
        }
    }

    suspend fun fetchManifest(): Result<OntologyManifest> = runCatching {
        val assets = fetchAssets()
        val manifestAsset = assets.firstOrNull { it.name.startsWith("manifest-") }
            ?: throw IOException("No manifest published in the latest release.")
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(manifestAsset.browserDownloadUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Manifest download failed (HTTP ${response.code})")
                val body = response.body?.string() ?: throw IOException("Empty manifest")
                json.decodeFromString<OntologyManifest>(body)
            }
        }
    }

    suspend fun downloadBundle(
        table: OntologyManifestTable,
        onProgress: (OntologyBundleProgress) -> Unit = {}
    ): Result<File> = runCatching {
        onProgress(OntologyBundleProgress.Downloading(0, table.compressedBytes))
        val assets = fetchAssets()
        val asset = assets.firstOrNull { it.name == table.file }
            ?: throw IOException("The release has no asset named ${table.file}.")

        withContext(Dispatchers.IO) {
            val downloadContext = coroutineContext
            val target = bundleFile(table.name)
            val partial = File.createTempFile("ontology-", ".part", target.parentFile)
            try {
                val request = Request.Builder().url(asset.browserDownloadUrl).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Download failed (HTTP ${response.code})")
                    val body = response.body ?: throw IOException("Download returned no content.")
                    val total = body.contentLength().takeIf { it > 0 } ?: table.compressedBytes
                    var received = 0L
                    var reported = 0L
                    val source = object : ForwardingSource(body.source()) {
                        override fun read(sink: Buffer, byteCount: Long): Long {
                            downloadContext.ensureActive()
                            val read = super.read(sink, byteCount)
                            if (read > 0) {
                                received += read
                                if (received - reported >= 256 * 1024) {
                                    onProgress(OntologyBundleProgress.Downloading(received, total))
                                    reported = received
                                }
                            }
                            return read
                        }
                    }
                    GZIPInputStream(source.buffer().inputStream()).use { input ->
                        partial.outputStream().use { output -> input.copyTo(output) }
                    }
                    onProgress(OntologyBundleProgress.Downloading(received, received))
                }

                downloadContext.ensureActive()
                onProgress(OntologyBundleProgress.Saving)
                if (partial.length() == 0L) throw IOException("The downloaded ontology file was empty.")
                if (!isSqlite(partial)) throw IOException("The downloaded ontology file was not a database.")
                Os.rename(partial.path, target.path)
                target
            } finally {
                partial.delete()
            }
        }
    }.onFailure { if (it is CancellationException) throw it }

    private fun isSqlite(file: File): Boolean {
        val header = ByteArray(16)
        file.inputStream().use { if (it.read(header) != header.size) return false }
        return String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
    }
}
