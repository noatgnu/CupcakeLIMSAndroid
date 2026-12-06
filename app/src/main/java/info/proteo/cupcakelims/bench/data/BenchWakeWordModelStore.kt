package info.proteo.cupcakelims.bench.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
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
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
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

    suspend fun download(onProgress: (Float) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.01f)
            val tempArchive = File(context.cacheDir, "cupcake_kws_${System.currentTimeMillis()}.tar.bz2")
            try {
                val request = Request.Builder().url(MODEL_ARCHIVE_URL).build()
                okHttpClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Download failed (HTTP ${response.code})." }
                    val body = response.body ?: error("Empty download response.")
                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: 15_700_000L
                    var received = 0L
                    val buffer = ByteArray(65_536)
                    body.byteStream().use { input ->
                        FileOutputStream(tempArchive).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                received += read
                                val fraction = (received.toFloat() / totalBytes.toFloat() * 0.85f).coerceIn(0.01f, 0.85f)
                                onProgress(fraction)
                            }
                        }
                    }
                }
                onProgress(0.90f)
                BenchWakeWordTarBz2Extractor.extractFilesFromTarBz2(
                    archiveFile = tempArchive,
                    matchingBasenames = REQUIRED_FILES,
                    destinationDir = modelDirectory()
                )
                prepareModelPaths(DEFAULT_PHRASE, BenchWakeWordSensitivity.NORMAL_LAB)
                onProgress(1.0f)
            } finally {
                tempArchive.delete()
            }
        }
    }

    fun deleteModel() {
        modelDirectory().deleteRecursively()
    }
}
