package info.proteo.cupcakelims.bench.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.downloads.DownloadKind
import info.proteo.cupcakelims.downloads.DownloadRequest
import info.proteo.cupcakelims.downloads.DownloadVerificationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class BenchWakeWordModelPaths(
    val encoder: File,
    val decoder: File,
    val joiner: File,
    val tokens: File,
    val keywordsFile: File
)

@Singleton
class BenchWakeWordModelStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val MODEL_ARCHIVE_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile.tar.bz2"
        const val MODEL_ID = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile"
        const val ENCODER_FILE_NAME = "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        const val DECODER_FILE_NAME = "decoder-epoch-12-avg-2-chunk-16-left-64.onnx"
        const val JOINER_FILE_NAME = "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        const val TOKENS_FILE_NAME = "tokens.txt"
        const val KEYWORDS_FILE_NAME = "cupcake_keywords.txt"
        const val DEFAULT_PHRASE = "Hey Cupcake"
        const val DOWNLOAD_KEY = "wakeword:default"
        private const val APPROX_ARCHIVE_BYTES = 15_700_000L

        val REQUIRED_FILES = setOf(
            ENCODER_FILE_NAME,
            DECODER_FILE_NAME,
            JOINER_FILE_NAME,
            TOKENS_FILE_NAME
        )
    }

    fun modelDirectory(): File =
        File(File(context.filesDir, "cupcake_wake_word"), MODEL_ID)

    fun isDownloaded(): Boolean {
        val dir = modelDirectory()
        return REQUIRED_FILES.all { File(dir, it).let { f -> f.exists() && f.length() > 0L } }
    }

    fun prepareModelPaths(
        phrase: String,
        sensitivity: BenchWakeWordSensitivity
    ): BenchWakeWordModelPaths? {
        if (!isDownloaded()) return null
        val dir = modelDirectory()
        val tokensFile = File(dir, TOKENS_FILE_NAME)
        val vocab = BenchWakeWordTokenizer.loadVocab(tokensFile.readText(Charsets.UTF_8))
        val phrases = phrase.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        var content = BenchWakeWordTokenizer.buildKeywordsFileContent(phrases, vocab, sensitivity)
        if (content.isEmpty()) {
            content = BenchWakeWordTokenizer.buildKeywordsFileContent(listOf(DEFAULT_PHRASE), vocab, sensitivity)
        }
        val keywordsFile = File(dir, KEYWORDS_FILE_NAME)
        keywordsFile.writeText(content, Charsets.UTF_8)
        return BenchWakeWordModelPaths(
            encoder = File(dir, ENCODER_FILE_NAME),
            decoder = File(dir, DECODER_FILE_NAME),
            joiner = File(dir, JOINER_FILE_NAME),
            tokens = tokensFile,
            keywordsFile = keywordsFile
        )
    }

    fun downloadRequest() = DownloadRequest(
        key = DOWNLOAD_KEY,
        kind = DownloadKind.WAKE_WORD_MODEL,
        label = "Wake-word model",
        url = MODEL_ARCHIVE_URL,
        target = MODEL_ID,
        expectedBytes = APPROX_ARCHIVE_BYTES
    )

    suspend fun install(archive: File) = withContext(Dispatchers.IO) {
        BenchWakeWordTarBz2Extractor.extractFilesFromTarBz2(
            archiveFile = archive,
            matchingBasenames = REQUIRED_FILES,
            destinationDir = modelDirectory()
        )
        if (!isDownloaded()) throw DownloadVerificationException("The wake-word archive was missing model files")
        prepareModelPaths(DEFAULT_PHRASE, BenchWakeWordSensitivity.NORMAL_LAB)
    }

    fun deleteModel() {
        modelDirectory().deleteRecursively()
    }
}
