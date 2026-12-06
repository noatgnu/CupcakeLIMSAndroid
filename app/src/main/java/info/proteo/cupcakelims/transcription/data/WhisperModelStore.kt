package info.proteo.cupcakelims.transcription.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class WhisperModelVariant(
    val id: String,
    val label: String,
    val approximateBytes: Long,
    val multilingual: Boolean
) {
    val fileName: String get() = "ggml-$id.bin"
    val downloadUrl: String
        get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$fileName"
}

@Singleton
class WhisperModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    val variants: List<WhisperModelVariant> = listOf(
        WhisperModelVariant("tiny.en", "Tiny (English)", 77_700_000, multilingual = false),
        WhisperModelVariant("tiny", "Tiny (multilingual)", 77_700_000, multilingual = true),
        WhisperModelVariant("base.en", "Base (English)", 148_000_000, multilingual = false),
        WhisperModelVariant("base", "Base (multilingual)", 148_000_000, multilingual = true),
        WhisperModelVariant("small.en", "Small (English)", 488_000_000, multilingual = false),
        WhisperModelVariant("small", "Small (multilingual)", 488_000_000, multilingual = true)
    )

    private val modelsDir: File
        get() = File(context.filesDir, "whisper-models").also { it.mkdirs() }

    fun fileFor(variant: WhisperModelVariant): File = File(modelsDir, variant.fileName)

    fun isDownloaded(variant: WhisperModelVariant): Boolean {
        val file = fileFor(variant)
        return file.exists() && file.length() > MIN_PLAUSIBLE_MODEL_BYTES
    }

    fun downloadedVariants(): List<WhisperModelVariant> = variants.filter { isDownloaded(it) }

    fun firstDownloadedFor(languageCode: String): WhisperModelVariant? {
        val english = languageCode.substringBefore('-').equals("en", ignoreCase = true)
        val downloaded = downloadedVariants()
        return downloaded.firstOrNull { it.multilingual || english }
    }

    suspend fun download(
        variant: WhisperModelVariant,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val target = fileFor(variant)
        val partial = File(target.absolutePath + ".part")
        runCatching {
            val request = Request.Builder().url(variant.downloadUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty response body")
                val total = body.contentLength().takeIf { it > 0 } ?: variant.approximateBytes
                partial.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (partial.length() <= MIN_PLAUSIBLE_MODEL_BYTES) {
                throw IOException("Downloaded file was too small to be a model")
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) throw IOException("Could not finalize the downloaded model")
            target
        }.onFailure { partial.delete() }
    }

    fun delete(variant: WhisperModelVariant): Boolean = fileFor(variant).delete()

    private companion object {
        const val MIN_PLAUSIBLE_MODEL_BYTES = 1_000_000L
        const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
    }
}
