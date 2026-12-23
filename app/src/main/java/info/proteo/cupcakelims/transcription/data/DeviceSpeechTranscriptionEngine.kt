package info.proteo.cupcakelims.transcription.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class DeviceSpeechTranscriptionEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : TranscriptionEngine {

    override val kind: TranscriptionEngineKind = TranscriptionEngineKind.DEVICE

    override suspend fun supportsOnDeviceRecognition(languageCode: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return false
        return withTimeoutOrNull(SUPPORT_CHECK_TIMEOUT_MS) {
            checkLanguageSupport(languageCode)
        } ?: false
    }

    private suspend fun checkLanguageSupport(languageCode: String): Boolean =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
                recognizer.checkRecognitionSupport(
                    intent,
                    Executors.newSingleThreadExecutor(),
                    object : RecognitionSupportCallback {
                        override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                            val supported = recognitionSupport.installedOnDeviceLanguages.any {
                                it.equalsLanguage(languageCode)
                            }
                            recognizer.destroySafely()
                            if (continuation.isActive) continuation.resume(supported)
                        }

                        override fun onError(error: Int) {
                            recognizer.destroySafely()
                            if (continuation.isActive) continuation.resume(false)
                        }
                    }
                )
                continuation.invokeOnCancellation { recognizer.destroySafely() }
            }
        }

    override suspend fun transcribe(
        file: File,
        languageCode: String,
        vocabulary: List<String>
    ): TranscriptionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) throw TranscriptionError.RecognizerUnavailable
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw TranscriptionError.PermissionDenied
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) throw TranscriptionError.RecognizerUnavailable

        val pcm = withContext(Dispatchers.IO) { PcmAudioDecoder.decode(file) }
        val pipeFile = withContext(Dispatchers.IO) {
            File.createTempFile("transcribe_", ".pcm", context.cacheDir).also { it.writeBytes(pcm.bytes) }
        }

        try {
            return withContext(Dispatchers.Main) { recognize(pipeFile, pcm, languageCode, vocabulary) }
        } finally {
            withContext(Dispatchers.IO) { pipeFile.delete() }
        }
    }

    private suspend fun recognize(
        pcmFile: File,
        pcm: PcmAudio,
        languageCode: String,
        vocabulary: List<String>
    ): TranscriptionResult = suspendCancellableCoroutine { continuation ->
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val descriptor = ParcelFileDescriptor.open(pcmFile, ParcelFileDescriptor.MODE_READ_ONLY)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, descriptor)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, pcm.channelCount)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, pcm.sampleRate)
            val biasingStrings = TranscriptionHints.deviceBiasingStrings(vocabulary)
            if (biasingStrings.isNotEmpty()) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(biasingStrings))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true)
            }
        }

        fun finish(cleanup: () -> Unit = {}) {
            cleanup()
            recognizer.destroySafely()
            runCatching { descriptor.close() }
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                val segments = extractSegments(results, text, pcm)
                finish()
                if (!continuation.isActive) return
                if (text.isBlank()) {
                    continuation.resumeWithException(TranscriptionError.Failed("No speech was recognized."))
                } else {
                    continuation.resume(
                        TranscriptionResult(
                            text = text,
                            languageCode = languageCode,
                            isOnDevice = true,
                            segments = segments
                        )
                    )
                }
            }

            override fun onError(error: Int) {
                if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) {
                    runCatching { recognizer.triggerModelDownload(intent) }
                }
                finish()
                if (continuation.isActive) {
                    continuation.resumeWithException(TranscriptionError.Failed(describeRecognizerError(error)))
                }
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        continuation.invokeOnCancellation { finish { runCatching { recognizer.cancel() } } }
        recognizer.startListening(intent)
    }

    private fun extractSegments(results: Bundle, text: String, pcm: PcmAudio): List<TranscriptionSegment> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val parts = results.getParcelableArrayList(
                SpeechRecognizer.RECOGNITION_PARTS,
                android.speech.RecognitionPart::class.java
            )
            if (!parts.isNullOrEmpty()) {
                return parts.map { part ->
                    TranscriptionSegment(
                        text = part.rawText ?: part.formattedText.orEmpty(),
                        timestamp = part.timestampMillis / 1000.0,
                        duration = 0.0
                    )
                }
            }
        }
        return emptyList()
    }

    private fun SpeechRecognizer.destroySafely() {
        runCatching { destroy() }
    }

    private fun String.equalsLanguage(other: String): Boolean =
        replace('_', '-').equals(other.replace('_', '-'), ignoreCase = true) ||
            substringBefore('-').equals(other.substringBefore('-'), ignoreCase = true)

    private fun describeRecognizerError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech was recognized."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was detected in the recording."
        SpeechRecognizer.ERROR_AUDIO -> "The recording could not be read for transcription."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Transcription permission was denied."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "That language is not available on this device."
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "This device could not confirm transcription support."
        SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "On-device transcription is unavailable right now."
        else -> "This device couldn't transcribe the recording."
    }

    private companion object {
        const val SUPPORT_CHECK_TIMEOUT_MS = 5_000L
    }
}
