package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BenchSLMModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val transcriptionStore: TranscriptionStore
) {
    companion object {
        const val DEFAULT_MODEL_LABEL = "Qwen 2.5 1.5B Instruct (Q8, ~1.6 GB)"
        const val DEFAULT_MODEL_FILENAME = "Qwen2.5-1.5B-Instruct_seq128_q8_ekv1280.task"
        const val DEFAULT_MODEL_URL =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_seq128_q8_ekv1280.task"
        private const val APPROX_DEFAULT_BYTES = 1_650_000_000L
        private const val MIN_VALID_MODEL_BYTES = 1_024L
    }

    fun modelsDirectory(): File = File(context.filesDir, "cupcake_slm_models")

    fun defaultModelFile(): File = File(modelsDirectory(), DEFAULT_MODEL_FILENAME)

    fun activeModelFile(customPath: String? = null): File? {
        if (!customPath.isNullOrBlank()) {
            val custom = File(customPath)
            if (custom.exists() && custom.isFile && custom.length() >= MIN_VALID_MODEL_BYTES) {
                return custom
            }
        }
        val defaultFile = defaultModelFile()
        if (defaultFile.exists() && defaultFile.isFile && defaultFile.length() >= MIN_VALID_MODEL_BYTES) {
            return defaultFile
        }
        return modelsDirectory()
            .listFiles()
            ?.firstOrNull { file ->
                file.isFile &&
                    file.length() >= MIN_VALID_MODEL_BYTES &&
                    !file.name.endsWith(".part")
            }
    }

    suspend fun resolveActiveModelFile(): File? =
        activeModelFile(transcriptionStore.benchSlmModelPath.first())

    fun isModelReady(customPath: String? = null): Boolean = activeModelFile(customPath) != null

    fun activeModelSummary(customPath: String? = null): String {
        val active = activeModelFile(customPath)
        return if (active != null) {
            val mb = active.length() / (1024L * 1024L)
            "MediaPipe SLM Ready (${active.name}, $mb MB)"
        } else {
            "Structured Multi-Clause Parser active. Optional download: $DEFAULT_MODEL_LABEL (Wi-Fi recommended)."
        }
    }

    fun isActiveNetworkMetered(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        cm?.isActiveNetworkMetered == true
    }.getOrDefault(false)

    suspend fun downloadDefaultModel(onProgress: (Float) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.01f)
            val dir = modelsDirectory().apply { mkdirs() }
            val destination = File(dir, DEFAULT_MODEL_FILENAME)
            val partial = File(dir, "$DEFAULT_MODEL_FILENAME.part")
            try {
                val request = Request.Builder().url(DEFAULT_MODEL_URL).build()
                okHttpClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Download failed (HTTP ${response.code})." }
                    val body = response.body ?: error("Empty download response.")
                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: APPROX_DEFAULT_BYTES
                    var received = 0L
                    val buffer = ByteArray(65_536)
                    body.byteStream().use { input ->
                        FileOutputStream(partial).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                received += read
                                val fraction = (received.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                                onProgress(fraction)
                            }
                        }
                    }
                }
                if (destination.exists()) {
                    destination.delete()
                }
                check(partial.renameTo(destination)) { "Could not finalize downloaded model file." }
                transcriptionStore.setBenchSlmModelPath(destination.absolutePath)
                onProgress(1.0f)
                destination
            } catch (error: Throwable) {
                partial.delete()
                throw error
            }
        }
    }

    suspend fun importLocalModel(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri)?.takeIf { it.isNotBlank() }
                ?: "imported_slm_${System.currentTimeMillis()}.task"
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dir = modelsDirectory().apply { mkdirs() }
            val destination = File(dir, safeName)
            val partial = File(dir, "$safeName.part")
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Unable to open selected model file.")
                input.use { stream ->
                    FileOutputStream(partial).use { output ->
                        stream.copyTo(output, bufferSize = 65_536)
                    }
                }
                check(partial.length() >= MIN_VALID_MODEL_BYTES) { "Selected file is too small to be a valid model." }
                if (destination.exists()) {
                    destination.delete()
                }
                check(partial.renameTo(destination)) { "Could not store imported model file." }
                transcriptionStore.setBenchSlmModelPath(destination.absolutePath)
                destination
            } catch (error: Throwable) {
                partial.delete()
                throw error
            }
        }
    }

    suspend fun deleteModels() = withContext(Dispatchers.IO) {
        modelsDirectory().deleteRecursively()
        transcriptionStore.setBenchSlmModelPath(null)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
