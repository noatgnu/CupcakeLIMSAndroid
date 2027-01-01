package info.proteo.cupcakelims.transcription.data

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.downloads.DownloadQueue
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed class TranscriptionOutcome {
    data class OnDevice(
        val webVtt: String,
        val plainText: String,
        val languageCode: String,
        val usedUnprimedFallback: Boolean = false
    ) : TranscriptionOutcome()

    data class DeferredToServer(val reason: String) : TranscriptionOutcome()

    data object WaitingForModel : TranscriptionOutcome()
}

data class TranscriptionSnapshot(
    val engineKind: TranscriptionEngineKind,
    val languageCode: String,
    val vocabulary: List<String>,
    val spokenForms: Map<String, String>
)

const val UNPRIMED_FALLBACK_NOTE =
    "Nothing was recognized with your lab vocabulary, so this was transcribed without it."

suspend fun transcribeWithUnprimedRetry(
    engine: TranscriptionEngine,
    file: File,
    languageCode: String,
    vocabulary: List<String>,
    clipDuration: Double,
    normalize: (String) -> String = { it }
): TranscriptionOutcome {
    val primed = attemptTranscription(engine, file, languageCode, vocabulary, clipDuration, false, normalize)
    if (primed is TranscriptionOutcome.OnDevice || vocabulary.isEmpty()) return primed
    return attemptTranscription(engine, file, languageCode, emptyList(), clipDuration, true, normalize)
}

private suspend fun attemptTranscription(
    engine: TranscriptionEngine,
    file: File,
    languageCode: String,
    vocabulary: List<String>,
    clipDuration: Double,
    usedUnprimedFallback: Boolean,
    normalize: (String) -> String
): TranscriptionOutcome = try {
    val result = engine.transcribe(file, languageCode, vocabulary)
    if (result.text.isBlank()) {
        TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
    } else {
        val text = normalize(result.text)
        val segments = result.segments.map { it.copy(text = normalize(it.text)) }
        val webVtt = if (segments.isNotEmpty()) {
            WebVTTFormatter.format(segments)
        } else {
            WebVTTFormatter.formatSingleCue(text, clipDuration)
        }
        TranscriptionOutcome.OnDevice(webVtt, text, result.languageCode, usedUnprimedFallback)
    }
} catch (error: TranscriptionError) {
    TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
}

const val SERVER_FALLBACK_MESSAGE =
    "This device couldn't transcribe the recording. It'll be transcribed automatically once uploaded."

@Singleton
class TranscriptionCoordinator @Inject constructor(
    private val transcriptionStore: TranscriptionStore,
    private val instanceRepository: InstanceRepository,
    private val deviceEngine: DeviceSpeechTranscriptionEngine,
    private val whisperEngine: WhisperCppTranscriptionEngine,
    private val transcriptionTermRepository: TranscriptionTermRepository,
    private val whisperModelStore: WhisperModelStore,
    private val downloadQueue: DownloadQueue
) {
    suspend fun isAwaitingModelDownload(kind: TranscriptionEngineKind, languageCode: String): Boolean {
        if (kind != TranscriptionEngineKind.WHISPER || whisperModelStore.firstDownloadedFor(languageCode) != null) return false
        val suitable = whisperModelStore.variantsFor(languageCode).map { whisperModelStore.downloadRequest(it).key }.toSet()
        return downloadQueue.activeKeys().any { it in suitable }
    }

    private suspend fun activeEngineKind(): TranscriptionEngineKind =
        transcriptionStore.effectiveEngineKind(instanceRepository.activeContext.first()).first()

    suspend fun engineFor(kind: TranscriptionEngineKind): TranscriptionEngine? = when (kind) {
        TranscriptionEngineKind.DEVICE -> deviceEngine
        TranscriptionEngineKind.WHISPER -> whisperEngine
        TranscriptionEngineKind.SERVER -> null
    }

    suspend fun transcribe(
        file: File,
        contextVocabulary: List<String>,
        clipDuration: Double,
        termContext: DictationTermContext = DictationTermContext()
    ): TranscriptionOutcome {
        val kind = activeEngineKind()
        val languageCode = transcriptionStore.spokenLanguage.first()
        val engine = engineFor(kind)
            ?: return TranscriptionOutcome.DeferredToServer(
                when (kind) {
                    TranscriptionEngineKind.SERVER -> "Set to transcribe on the server. It'll be transcribed once uploaded."
                    else -> SERVER_FALLBACK_MESSAGE
                }
            )

        val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
        val vocabulary = transcriptionTermRepository.vocabulary(instanceId, termContext, contextVocabulary)
        val spokenForms = transcriptionTermRepository.spokenForms(instanceId)

        return transcribeWithUnprimedRetry(engine, file, languageCode, vocabulary, clipDuration) { text ->
            SpokenTermNormalizer.normalize(text, vocabulary, spokenForms)
        }
    }

    suspend fun snapshot(
        contextVocabulary: List<String>,
        termContext: DictationTermContext = DictationTermContext()
    ): TranscriptionSnapshot? {
        val kind = activeEngineKind()
        val engine = engineFor(kind) ?: return null
        val languageCode = transcriptionStore.spokenLanguage.first()
        if (!engine.supportsOnDeviceRecognition(languageCode) && !isAwaitingModelDownload(kind, languageCode)) return null
        val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
        return TranscriptionSnapshot(
            engineKind = kind,
            languageCode = languageCode,
            vocabulary = transcriptionTermRepository.vocabulary(instanceId, termContext, contextVocabulary),
            spokenForms = transcriptionTermRepository.spokenForms(instanceId)
        )
    }

    suspend fun transcribe(file: File, snapshot: TranscriptionSnapshot, clipDuration: Double): TranscriptionOutcome {
        val engine = engineFor(snapshot.engineKind)
            ?: return TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
        if (!engine.supportsOnDeviceRecognition(snapshot.languageCode)) {
            return if (isAwaitingModelDownload(snapshot.engineKind, snapshot.languageCode)) {
                TranscriptionOutcome.WaitingForModel
            } else {
                TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
            }
        }
        return transcribeWithUnprimedRetry(engine, file, snapshot.languageCode, snapshot.vocabulary, clipDuration) { text ->
            SpokenTermNormalizer.normalize(text, snapshot.vocabulary, snapshot.spokenForms)
        }
    }

    suspend fun translateRecordingToEnglish(file: File, languageCode: String, clipDuration: Double): String? {
        val result = runCatching { whisperEngine.translateToEnglish(file, languageCode) }.getOrNull() ?: return null
        return if (result.segments.isNotEmpty()) {
            WebVTTFormatter.format(result.segments)
        } else {
            WebVTTFormatter.formatSingleCue(result.text, clipDuration)
        }
    }

    suspend fun <T> withEnginesWarm(block: suspend () -> T): T = whisperEngine.withModelRetained(block)

    suspend fun supportsSelectedLanguageOnDevice(): Boolean {
        val engine = engineFor(activeEngineKind()) ?: return false
        return engine.supportsOnDeviceRecognition(transcriptionStore.spokenLanguage.first())
    }
}
