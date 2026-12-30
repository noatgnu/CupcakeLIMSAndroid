package info.proteo.cupcakelims.bench.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.sqrt

class BenchWakeWordEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelStore: BenchWakeWordModelStore
) : WakeWordDetector {
    override val isAvailable: Boolean = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isArmed = MutableStateFlow(false)
    override val isArmed: StateFlow<Boolean> = _isArmed.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    override val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private var captureJob: Job? = null
    private var onDetectedCallback: ((String) -> Unit)? = null
    private var lastTriggerElapsedMs = 0L

    override fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun start(
        phrase: String,
        sensitivity: BenchWakeWordSensitivity,
        onDetected: (String) -> Unit
    ) {
        stop()
        _lastError.value = null
        onDetectedCallback = onDetected

        if (!hasRecordPermission()) {
            _lastError.value = "Microphone permission is required for wake-word detection."
            return
        }

        val paths = runCatching { modelStore.prepareModelPaths(phrase, sensitivity) }.getOrNull()
        if (paths == null) {
            _lastError.value = "Download the wake-word model in Settings -> Transcription first."
            return
        }

        runCatching {
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = paths.encoder.absolutePath,
                        decoder = paths.decoder.absolutePath,
                        joiner = paths.joiner.absolutePath
                    ),
                    tokens = paths.tokens.absolutePath,
                    numThreads = 2,
                    provider = "cpu",
                    modelType = "zipformer2"
                ),
                maxActivePaths = 4,
                keywordsFile = paths.keywordsFile.absolutePath,
                keywordsScore = sensitivity.keywordsScore,
                keywordsThreshold = sensitivity.keywordsThreshold,
                numTrailingBlanks = 2
            )
            val created = KeywordSpotter(assetManager = null, config = config)
            spotter = created
            stream = created.createStream()
            _isPaused.value = false
            startAudioCapture()
        }.onFailure { err ->
            _lastError.value = err.message ?: "Could not initialize wake-word engine."
            stop()
        }
    }

    override fun pause() {
        if (!_isArmed.value && captureJob == null) return
        _isPaused.value = true
        stopAudioCapture()
    }

    override fun resume() {
        if (!_isPaused.value || spotter == null || stream == null) return
        _isPaused.value = false
        runCatching { spotter?.reset(stream!!) }
        startAudioCapture()
    }

    override fun stop() {
        _isPaused.value = false
        stopAudioCapture()
        runCatching { stream?.release() }
        stream = null
        runCatching { spotter?.release() }
        spotter = null
        onDetectedCallback = null
        _audioLevel.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        stopAudioCapture()
        val activeSpotter = spotter ?: return
        val activeStream = stream ?: return
        if (!hasRecordPermission()) {
            _lastError.value = "Microphone permission is required for wake-word detection."
            return
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 2)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            record?.release()
            _lastError.value = "Could not open microphone for wake-word detection."
            return
        }

        _isArmed.value = true
        _lastError.value = null

        captureJob = scope.launch {
            val pcm = ShortArray(CHUNK_SAMPLES)
            val floats = FloatArray(CHUNK_SAMPLES)
            try {
                record.startRecording()
                while (isActive && !_isPaused.value) {
                    val read = record.read(pcm, 0, pcm.size)
                    if (read <= 0) continue
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = pcm[i] / 32768.0f
                        floats[i] = s
                        sumSq += s * s
                    }
                    val rms = (sqrt(sumSq / read).toFloat() * 6f).coerceIn(0f, 1f)
                    _audioLevel.value = rms

                    val chunk = if (read == floats.size) floats else floats.copyOf(read)
                    activeStream.acceptWaveform(chunk, SAMPLE_RATE)

                    while (activeSpotter.isReady(activeStream)) {
                        activeSpotter.decode(activeStream)
                        val keyword = activeSpotter.getResult(activeStream).keyword.trim()
                        if (keyword.isNotEmpty()) {
                            activeSpotter.reset(activeStream)
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastTriggerElapsedMs >= REFRACTORY_MS) {
                                lastTriggerElapsedMs = now
                                _isPaused.value = true
                                _isArmed.value = false
                                _audioLevel.value = 0f
                                withContext(Dispatchers.Main) {
                                    onDetectedCallback?.invoke(keyword)
                                }
                                return@launch
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                if (isActive && !_isPaused.value) {
                    _lastError.value = t.message ?: "Wake-word audio capture interrupted."
                }
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
                _isArmed.value = false
                _audioLevel.value = 0f
            }
        }
    }

    private fun stopAudioCapture() {
        captureJob?.cancel()
        captureJob = null
        _isArmed.value = false
        _audioLevel.value = 0f
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 1_600
        private const val REFRACTORY_MS = 1_500L
    }
}
