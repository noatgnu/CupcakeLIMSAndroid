package info.proteo.cupcakelims.downloads

import kotlinx.serialization.Serializable

enum class DownloadKind { WHISPER_MODEL, SLM_MODEL, WAKE_WORD_MODEL, ONTOLOGY_BUNDLE }

@Serializable
data class DownloadRequest(
    val key: String,
    val kind: DownloadKind,
    val label: String,
    val url: String,
    val target: String,
    val expectedBytes: Long = 0,
    val sha256: String? = null,
    val wifiOnly: Boolean = expectedBytes > WIFI_ONLY_THRESHOLD_BYTES,
    val paused: Boolean = false
) {
    companion object {
        const val WIFI_ONLY_THRESHOLD_BYTES = 100L * 1024 * 1024
    }
}

enum class DeviceDownloadState { QUEUED, RUNNING, PAUSED, FAILED }

data class DeviceDownload(
    val request: DownloadRequest,
    val state: DeviceDownloadState,
    val receivedBytes: Long,
    val totalBytes: Long,
    val error: String?
) {
    val key: String get() = request.key
    val fraction: Float?
        get() = if (totalBytes > 0) (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    val isActive: Boolean get() = state == DeviceDownloadState.QUEUED || state == DeviceDownloadState.RUNNING
}

class DownloadVerificationException(message: String) : Exception(message)

object DownloadRetryPolicy {
    const val MAX_ATTEMPTS = 3

    fun shouldRetry(runAttemptCount: Int, error: Throwable): Boolean =
        error is java.io.IOException && runAttemptCount + 1 < MAX_ATTEMPTS
}
