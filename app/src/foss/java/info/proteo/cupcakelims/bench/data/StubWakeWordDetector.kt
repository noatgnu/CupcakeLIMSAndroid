package info.proteo.cupcakelims.bench.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

class StubWakeWordDetector @Inject constructor() : WakeWordDetector {
    override val isAvailable: Boolean = false

    private val _isArmed = MutableStateFlow(false)
    override val isArmed: StateFlow<Boolean> = _isArmed.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    override val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = _lastError.asStateFlow()

    override fun hasRecordPermission(): Boolean = false

    override fun start(
        phrase: String,
        sensitivity: BenchWakeWordSensitivity,
        onDetected: (String) -> Unit
    ) {}

    override fun pause() {}

    override fun resume() {}

    override fun stop() {}
}
