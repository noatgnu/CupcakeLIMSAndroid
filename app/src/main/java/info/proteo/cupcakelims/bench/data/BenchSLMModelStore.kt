package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.downloads.DownloadKind
import info.proteo.cupcakelims.downloads.DownloadRequest
import info.proteo.cupcakelims.downloads.DownloadVerificationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BenchSLMModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transcriptionStore: TranscriptionStore
) {
    companion object {
        const val DOWNLOAD_KEY = "slm:default"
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

    fun downloadRequest() = DownloadRequest(
        key = DOWNLOAD_KEY,
        kind = DownloadKind.SLM_MODEL,
        label = DEFAULT_MODEL_LABEL,
        url = DEFAULT_MODEL_URL,
        target = DEFAULT_MODEL_FILENAME,
        expectedBytes = APPROX_DEFAULT_BYTES
    )

    suspend fun install(downloaded: File) = withContext(Dispatchers.IO) {
        if (downloaded.length() < MIN_VALID_MODEL_BYTES) {
            throw DownloadVerificationException("Downloaded file was too small to be a model")
        }
        val destination = defaultModelFile()
        destination.parentFile?.mkdirs()
        if (destination.exists()) destination.delete()
        check(downloaded.renameTo(destination)) { "Could not finalize downloaded model file." }
        transcriptionStore.setBenchSlmModelPath(destination.absolutePath)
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
