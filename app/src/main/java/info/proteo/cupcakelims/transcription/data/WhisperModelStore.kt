package info.proteo.cupcakelims.transcription.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.downloads.DownloadKind
import info.proteo.cupcakelims.downloads.DownloadRequest
import info.proteo.cupcakelims.downloads.DownloadVerificationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    @ApplicationContext private val context: Context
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

    fun variantsFor(languageCode: String): List<WhisperModelVariant> {
        val english = languageCode.substringBefore('-').equals("en", ignoreCase = true)
        return variants.filter { it.multilingual || english }
    }

    fun firstDownloadedFor(languageCode: String): WhisperModelVariant? {
        val english = languageCode.substringBefore('-').equals("en", ignoreCase = true)
        val downloaded = downloadedVariants()
        return downloaded.firstOrNull { it.multilingual || english }
    }

    fun downloadRequest(variant: WhisperModelVariant) = DownloadRequest(
        key = "whisper:${variant.id}",
        kind = DownloadKind.WHISPER_MODEL,
        label = "Whisper ${variant.label}",
        url = variant.downloadUrl,
        target = variant.id,
        expectedBytes = variant.approximateBytes
    )

    suspend fun install(variantId: String, downloaded: File) = withContext(Dispatchers.IO) {
        val variant = variants.firstOrNull { it.id == variantId }
            ?: throw DownloadVerificationException("Unknown Whisper model $variantId")
        if (downloaded.length() <= MIN_PLAUSIBLE_MODEL_BYTES) {
            throw DownloadVerificationException("Downloaded file was too small to be a model")
        }
        val target = fileFor(variant)
        if (target.exists()) target.delete()
        if (!downloaded.renameTo(target)) throw IOException("Could not finalize the downloaded model")
    }

    fun delete(variant: WhisperModelVariant): Boolean = fileFor(variant).delete()

    private companion object {
        const val MIN_PLAUSIBLE_MODEL_BYTES = 1_000_000L
    }
}
