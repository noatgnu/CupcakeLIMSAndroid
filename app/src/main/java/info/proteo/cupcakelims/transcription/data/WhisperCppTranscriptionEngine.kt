package info.proteo.cupcakelims.transcription.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt

@Singleton
class WhisperCppTranscriptionEngine @Inject constructor(
    private val modelStore: WhisperModelStore
) : TranscriptionEngine {

    override val kind: TranscriptionEngineKind = TranscriptionEngineKind.WHISPER

    override suspend fun supportsOnDeviceRecognition(languageCode: String): Boolean =
        WhisperNative.ensureLoaded() && modelStore.firstDownloadedFor(languageCode) != null

    override suspend fun transcribe(
        file: File,
        languageCode: String,
        vocabulary: List<String>
    ): TranscriptionResult = withContext(Dispatchers.Default) {
        if (!WhisperNative.ensureLoaded()) throw TranscriptionError.RecognizerUnavailable
        val variant = modelStore.firstDownloadedFor(languageCode)
            ?: throw TranscriptionError.LanguageUnavailable
        val modelFile = modelStore.fileFor(variant)
        if (!modelFile.exists()) throw TranscriptionError.RecognizerUnavailable

        val pcm = PcmAudioDecoder.decode(file)
        val samples = toMono16kFloat(pcm)
        if (samples.isEmpty()) throw TranscriptionError.Failed("The recording had no audio samples.")

        val contextPtr = WhisperNative.initContext(modelFile.absolutePath)
        if (contextPtr == 0L) throw TranscriptionError.Failed("Could not load the Whisper model.")

        try {
            val whisperLanguage = languageCode.substringBefore('-').lowercase()
            val prompt = vocabulary.takeIf { it.isNotEmpty() }
                ?.joinToString(", ")
                ?.take(MAX_PROMPT_CHARACTERS)
            val status = WhisperNative.transcribe(
                contextPtr,
                samples,
                if (variant.multilingual) whisperLanguage else "en",
                Runtime.getRuntime().availableProcessors().coerceIn(2, 8),
                prompt
            )
            if (status != 0) throw TranscriptionError.Failed("Whisper failed to process the recording.")

            val count = WhisperNative.segmentCount(contextPtr)
            val segments = (0 until count).mapNotNull { index ->
                val text = WhisperNative.segmentText(contextPtr, index).trim()
                if (text.isEmpty()) return@mapNotNull null
                val startMs = WhisperNative.segmentStartMs(contextPtr, index)
                val endMs = WhisperNative.segmentEndMs(contextPtr, index)
                TranscriptionSegment(
                    text = text,
                    timestamp = startMs / 1000.0,
                    duration = ((endMs - startMs).coerceAtLeast(0)) / 1000.0
                )
            }
            val text = segments.joinToString(" ") { it.text }.trim()
            if (text.isEmpty()) throw TranscriptionError.Failed("No speech was recognized.")

            TranscriptionResult(
                text = text,
                languageCode = languageCode,
                isOnDevice = true,
                segments = segments
            )
        } finally {
            WhisperNative.freeContext(contextPtr)
        }
    }

    private fun toMono16kFloat(pcm: PcmAudio): FloatArray {
        val shorts = ByteBuffer.wrap(pcm.bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val channels = pcm.channelCount.coerceAtLeast(1)
        val frameCount = shorts.limit() / channels
        if (frameCount <= 0) return FloatArray(0)

        val mono = FloatArray(frameCount)
        for (frame in 0 until frameCount) {
            var sum = 0f
            for (channel in 0 until channels) {
                sum += shorts.get(frame * channels + channel) / Short.MAX_VALUE.toFloat()
            }
            mono[frame] = sum / channels
        }

        if (pcm.sampleRate == TARGET_SAMPLE_RATE) return mono

        val ratio = TARGET_SAMPLE_RATE.toDouble() / pcm.sampleRate
        val outCount = (frameCount * ratio).roundToInt()
        if (outCount <= 0) return FloatArray(0)
        val resampled = FloatArray(outCount)
        for (i in 0 until outCount) {
            val sourcePosition = i / ratio
            val lower = sourcePosition.toInt()
            val upper = min(lower + 1, frameCount - 1)
            val fraction = (sourcePosition - lower).toFloat()
            resampled[i] = mono[lower] * (1f - fraction) + mono[upper] * fraction
        }
        return resampled
    }

    private companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        const val MAX_PROMPT_CHARACTERS = 800
    }
}
