package info.proteo.cupcakelims.ontology.data

import android.content.Context
import android.system.Os
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.downloads.DownloadKind
import info.proteo.cupcakelims.downloads.DownloadRequest
import info.proteo.cupcakelims.downloads.DownloadVerificationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

private const val RELEASE_URL = "https://api.github.com/repos/noatgnu/cupcake-webgui/releases/latest"
private const val BUNDLE_DIR = "ontology-bundles"

fun ontologyDownloadKey(typeKey: String) = "ontology:$typeKey"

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

    suspend fun downloadRequests(tables: List<OntologyManifestTable>): Result<List<DownloadRequest>> = runCatching {
        val assets = fetchAssets()
        tables.map { table ->
            val asset = assets.firstOrNull { it.name == table.file }
                ?: throw IOException("The release has no asset named ${table.file}.")
            DownloadRequest(
                key = ontologyDownloadKey(table.name),
                kind = DownloadKind.ONTOLOGY_BUNDLE,
                label = OntologyRegistry.displayName(table.name),
                url = asset.browserDownloadUrl,
                target = table.name,
                expectedBytes = table.compressedBytes,
                wifiOnly = false
            )
        }
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun install(typeKey: String, compressed: File) = withContext(Dispatchers.IO) {
        val target = bundleFile(typeKey)
        val partial = File.createTempFile("ontology-", ".part", target.parentFile)
        try {
            GZIPInputStream(compressed.inputStream().buffered()).use { input ->
                partial.outputStream().use { output -> input.copyTo(output) }
            }
            if (partial.length() == 0L) throw DownloadVerificationException("The downloaded ontology file was empty.")
            if (!isSqlite(partial)) throw DownloadVerificationException("The downloaded ontology file was not a database.")
            Os.rename(partial.path, target.path)
        } finally {
            partial.delete()
        }
    }

    private fun isSqlite(file: File): Boolean {
        val header = ByteArray(16)
        file.inputStream().use { if (it.read(header) != header.size) return false }
        return String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
    }
}
