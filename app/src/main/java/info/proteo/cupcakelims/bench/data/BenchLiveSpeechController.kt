package info.proteo.cupcakelims.bench.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.transcription.data.TranscriptionHints
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

class BenchLiveSpeechController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var onFinalCallback: ((String) -> Unit)? = null
    private var deliveredFinal = false

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening(
        languageCode: String,
        vocabulary: List<String>,
        onFinal: (String) -> Unit
    ) {
        stopListening(deliverPartial = false)
        _lastError.value = null
        _partialTranscript.value = ""
        deliveredFinal = false
        onFinalCallback = onFinal

        if (!hasRecordPermission()) {
            _lastError.value = "Microphone permission is required for voice commands."
            return
        }

        val sr = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()

        if (sr == null) {
            _lastError.value = "On-device speech recognition is unavailable."
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && vocabulary.isNotEmpty()) {
                putStringArrayListExtra(
                    RecognizerIntent.EXTRA_BIASING_STRINGS,
                    ArrayList(TranscriptionHints.deviceBiasingStrings(vocabulary))
                )
            }
        }

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                _audioLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _isListening.value = false
            }

            override fun onError(error: Int) {
                val partial = _partialTranscript.value.trim()
                cleanup()
                if (partial.isNotEmpty()) {
                    deliverFinal(partial)
                } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                    _lastError.value = "Speech recognition stopped (code $error)."
                }
            }

            override fun onResults(results: Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                cleanup()
                if (text.isNotEmpty()) {
                    deliverFinal(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle) {
                val partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _partialTranscript.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        recognizer = sr
        _isListening.value = true
        runCatching { sr.startListening(intent) }.onFailure {
            _lastError.value = it.message ?: "Could not start speech recognition."
            cleanup()
        }
    }

    fun stopListening(deliverPartial: Boolean = true) {
        val current = _partialTranscript.value.trim()
        runCatching { recognizer?.stopListening() }
        cleanup()
        if (deliverPartial && current.isNotEmpty()) {
            deliverFinal(current)
        }
    }

    fun release() {
        stopListening(deliverPartial = false)
    }

    private fun deliverFinal(transcript: String) {
        if (deliveredFinal) return
        deliveredFinal = true
        val callback = onFinalCallback
        onFinalCallback = null
        callback?.invoke(transcript)
    }

    private fun cleanup() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        _isListening.value = false
        _audioLevel.value = 0f
    }
}
