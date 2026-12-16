package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class BenchSLMResult(
    val proposal: BenchSLMToolProposal,
    val engineLabel: String,
    val rawJSON: String,
    val fallbackReason: String? = null
)

@Singleton
class BenchSLMEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelStore: BenchSLMModelStore
) {
    private val inferenceMutex = Mutex()
    private var loadedModelPath: String? = null
    private var llmInference: LlmInference? = null

    suspend fun parseNarration(
        transcript: String,
        slmContext: BenchSLMContext
    ): BenchSLMResult {
        var fallbackReason: String? = null
        val modelFile = modelStore.resolveActiveModelFile()
        if (modelFile != null) {
            val outcome = runMediaPipeInference(modelFile, transcript, slmContext)
            if (outcome.isSuccess) {
                return outcome.getOrThrow()
            } else {
                val err = outcome.exceptionOrNull()
                fallbackReason = "MediaPipe SLM failed: ${err?.message ?: "invalid output"}"
                Log.w(TAG, "MediaPipe SLM inference failed; falling back to multi-clause parser.", err)
            }
        }
        val fallback = BenchNarrationGuards.apply(BenchSLMNarrationExtractor.extractFallback(transcript, slmContext), transcript)
        return BenchSLMResult(
            proposal = fallback,
            engineLabel = "Structured Multi-Clause Parser",
            rawJSON = BenchSLMProposalCodec.encodeJSON(fallback),
            fallbackReason = fallbackReason
        )
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            runCatching { llmInference?.close() }
            llmInference = null
            loadedModelPath = null
        }
    }

    private suspend fun runMediaPipeInference(
        modelFile: File,
        transcript: String,
        slmContext: BenchSLMContext
    ): Result<BenchSLMResult> = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            runCatching {
                val engine = ensureLoaded(modelFile)
                val prompt = BenchSLMProposalCodec.buildFullPrompt(transcript, slmContext)
                val rawResponse = engine.generateResponse(prompt).orEmpty()
                val decoded = BenchNarrationGuards.apply(BenchSLMProposalCodec.decodeJSON(rawResponse), transcript)
                if (decoded.isEmpty) {
                    error("MediaPipe SLM returned an empty proposal.")
                }
                BenchSLMResult(
                    proposal = decoded,
                    engineLabel = "MediaPipe On-Device SLM",
                    rawJSON = BenchSLMProposalCodec.encodeJSON(decoded)
                )
            }
        }
    }

    private fun ensureLoaded(modelFile: File): LlmInference {
        val existing = llmInference
        if (existing != null && loadedModelPath == modelFile.absolutePath) {
            return existing
        }
        runCatching { existing?.close() }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile.absolutePath)
            .setMaxTokens(512)
            .build()
        val created = LlmInference.createFromOptions(context, options)
        llmInference = created
        loadedModelPath = modelFile.absolutePath
        return created
    }

    companion object {
        private const val TAG = "BenchSLMEngine"
    }
}
