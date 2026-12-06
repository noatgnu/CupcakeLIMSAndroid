package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BenchAudioFeedback @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var toneGenerator: ToneGenerator? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    fun ensureInitialized() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                runCatching { tts?.language = Locale.getDefault() }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                    }
                })
            }
        }
    }

    fun playEarcon(kind: BenchEarconKind, verbosity: BenchFeedbackVerbosity) {
        if (verbosity == BenchFeedbackVerbosity.QUIET) return
        runCatching {
            val generator = toneGenerator ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75).also {
                toneGenerator = it
            }
            val (tone, durationMs) = when (kind) {
                BenchEarconKind.LISTENING -> ToneGenerator.TONE_PROP_BEEP to 100
                BenchEarconKind.CAPTURED -> ToneGenerator.TONE_PROP_ACK to 120
                BenchEarconKind.CONFIRM_NEEDED -> ToneGenerator.TONE_PROP_PROMPT to 180
                BenchEarconKind.ERROR -> ToneGenerator.TONE_PROP_NACK to 200
                BenchEarconKind.TIMER_DONE -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD to 400
            }
            generator.startTone(tone, durationMs)
        }
    }

    fun speak(text: String, verbosity: BenchFeedbackVerbosity) {
        if (verbosity != BenchFeedbackVerbosity.FULL_READBACK) return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        ensureInitialized()
        if (ttsReady) {
            runCatching {
                _isSpeaking.value = true
                val result = tts?.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, "bench_${System.currentTimeMillis()}")
                if (result != TextToSpeech.SUCCESS) {
                    _isSpeaking.value = false
                }
            }.onFailure {
                _isSpeaking.value = false
            }
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }
}
