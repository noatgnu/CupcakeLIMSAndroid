package info.proteo.cupcakelims.bench.data

import kotlinx.coroutines.flow.StateFlow

interface WakeWordDetector {
    val isAvailable: Boolean
    val isArmed: StateFlow<Boolean>
    val isPaused: StateFlow<Boolean>
    val audioLevel: StateFlow<Float>
    val lastError: StateFlow<String?>
    fun hasRecordPermission(): Boolean
    fun start(
        phrase: String,
        sensitivity: BenchWakeWordSensitivity,
        onDetected: (String) -> Unit
    )
    fun pause()
    fun resume()
    fun stop()
}
