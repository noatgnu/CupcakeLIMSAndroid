package info.proteo.cupcakelims.bench.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TesseractModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val downloadMutex = Mutex()

    fun dataPath(): File = File(context.filesDir, "tesseract")

    fun tessDataDirectory(): File = File(dataPath(), "tessdata")

    fun modelFile(): File = File(tessDataDirectory(), MODEL_FILENAME)

    fun isModelReady(): Boolean = modelFile().let { it.exists() && it.isFile && it.length() >= MIN_VALID_BYTES }

    suspend fun ensureModelReady(): File = withContext(Dispatchers.IO) {
        if (isModelReady()) return@withContext modelFile()
        downloadMutex.withLock {
            if (isModelReady()) return@withLock modelFile()
            val dir = tessDataDirectory().apply { mkdirs() }
            val destination = File(dir, MODEL_FILENAME)
            val partial = File(dir, "$MODEL_FILENAME.part")
            try {
                val request = Request.Builder().url(ENG_TRAINEDDATA_URL).build()
                val call = okHttpClient.newCall(request)
                val connected = try {
                    call.execute()
                } catch (error: IOException) {
                    throw IOException(DOWNLOAD_NEEDED_MESSAGE, error)
                }
                connected.use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Failed to download OCR language data (HTTP ${response.code}).")
                    }
                    val body = response.body ?: throw IOException("Empty response while downloading OCR language data.")
                    body.byteStream().use { input ->
                        FileOutputStream(partial).use { output ->
                            input.copyTo(output, bufferSize = 32_768)
                        }
                    }
                }
                if (partial.length() < MIN_VALID_BYTES) {
                    throw IOException("Downloaded OCR language data was incomplete.")
                }
                if (sha256Hex(partial) != ENG_TRAINEDDATA_SHA256) {
                    throw IOException("Downloaded OCR language data didn't match the expected checksum.")
                }
                if (destination.exists()) {
                    destination.delete()
                }
                if (!partial.renameTo(destination)) {
                    throw IOException("Could not save downloaded OCR language data.")
                }
                destination
            } catch (error: Throwable) {
                partial.delete()
                if (error is IOException) throw error
                throw IOException("Could not download OCR language data ($MODEL_FILENAME): ${error.message}", error)
            }
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32_768)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DOWNLOAD_NEEDED_MESSAGE =
            "Reading displays needs a one-time download of English text data (about 4 MB). Connect to the internet and try again."
        const val LANGUAGE_CODE = "eng"
        const val MODEL_FILENAME = "eng.traineddata"
        const val ENG_TRAINEDDATA_URL =
            "https://github.com/tesseract-ocr/tessdata_fast/raw/4.1.0/eng.traineddata"
        const val ENG_TRAINEDDATA_SHA256 = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"
        private const val MIN_VALID_BYTES = 100_000L
    }
}
