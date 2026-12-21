package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.accessibility.AccessibilityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BenchAudioFeedback internal constructor(
    private val context: Context?,
    private val isScreenReaderActiveProvider: () -> Boolean,
    private val hapticExecutor: (BenchEarconKind) -> Unit,
    private val audioEarconExecutor: (BenchEarconKind) -> Unit,
    private val customSpeechExecutor: ((String) -> Unit)?,
    val isSilenced: Boolean = false
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context = context,
        isScreenReaderActiveProvider = { defaultIsScreenReaderActive(context) },
        hapticExecutor = { kind -> defaultPlayHaptic(context, kind) },
        audioEarconExecutor = { kind -> defaultPlayAudioEarcon(kind) },
        customSpeechExecutor = null,
        isSilenced = System.getProperty(SILENCE_PROPERTY) == "true"
    )

    private var nextCueId = 1L
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastCue = MutableStateFlow<BenchEarconCue?>(null)
    val lastCue: StateFlow<BenchEarconCue?> = _lastCue.asStateFlow()

    @Volatile
    var hapticsEnabled: Boolean = true

    private val _screenReaderAnnouncement = MutableStateFlow<Pair<Long, String>?>(null)
    val screenReaderAnnouncement: StateFlow<Pair<Long, String>?> = _screenReaderAnnouncement.asStateFlow()

    val isScreenReaderActive: Boolean
        get() = isScreenReaderActiveProvider()

    fun ensureInitialized() {
        val ctx = context ?: return
        if (tts != null) return
        tts = TextToSpeech(ctx) { status ->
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

    fun playEarcon(
        kind: BenchEarconKind,
        verbosity: BenchFeedbackVerbosity,
        showsVisualCue: Boolean = true
    ) {
        if (showsVisualCue) {
            _lastCue.value = BenchEarconCue(kind, nextCueId++)
        }
        if (isSilenced) return
        if (hapticsEnabled) {
            hapticExecutor(kind)
        }
        if (verbosity == BenchFeedbackVerbosity.QUIET) return
        audioEarconExecutor(kind)
    }

    fun speak(
        text: String,
        verbosity: BenchFeedbackVerbosity,
        announceWhenScreenReaderActive: Boolean = false
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (isScreenReaderActiveProvider()) {
            if (announceWhenScreenReaderActive) {
                _screenReaderAnnouncement.value = System.nanoTime() to trimmed
            }
            return
        }
        if (verbosity != BenchFeedbackVerbosity.FULL_READBACK || isSilenced) return
        customSpeechExecutor?.let { executor ->
            _isSpeaking.value = true
            executor(trimmed)
            return
        }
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

    companion object {
        const val SILENCE_PROPERTY = "cupcake.bench.silenceAudio"

        private var sharedToneGenerator: ToneGenerator? = null

        private fun defaultIsScreenReaderActive(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            return manager.isEnabled && manager.isTouchExplorationEnabled
        }

        private fun defaultPlayHaptic(context: Context, kind: BenchEarconKind) {
            runCatching {
                val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator == null || !vibrator.hasVibrator()) return
                val timings = when (kind) {
                    BenchEarconKind.LISTENING -> longArrayOf(0, 35)
                    BenchEarconKind.CAPTURED -> longArrayOf(0, 45)
                    BenchEarconKind.CONFIRM_NEEDED -> longArrayOf(0, 40, 70, 40)
                    BenchEarconKind.TIMER_WARNING -> longArrayOf(0, 90, 90, 90)
                    BenchEarconKind.ERROR -> longArrayOf(0, 50, 50, 50, 50, 50)
                    BenchEarconKind.TIMER_DONE -> longArrayOf(0, 180, 120, 260)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
            }
        }

        private fun defaultPlayAudioEarcon(kind: BenchEarconKind) {
            runCatching {
                val generator = sharedToneGenerator ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75).also {
                    sharedToneGenerator = it
                }
                val (tone, durationMs) = when (kind) {
                    BenchEarconKind.LISTENING -> ToneGenerator.TONE_PROP_BEEP to 100
                    BenchEarconKind.CAPTURED -> ToneGenerator.TONE_PROP_ACK to 120
                    BenchEarconKind.CONFIRM_NEEDED -> ToneGenerator.TONE_PROP_PROMPT to 180
                    BenchEarconKind.TIMER_WARNING -> ToneGenerator.TONE_PROP_BEEP2 to 200
                    BenchEarconKind.ERROR -> ToneGenerator.TONE_PROP_NACK to 200
                    BenchEarconKind.TIMER_DONE -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD to 400
                }
                generator.startTone(tone, durationMs)
            }
        }
    }
}
