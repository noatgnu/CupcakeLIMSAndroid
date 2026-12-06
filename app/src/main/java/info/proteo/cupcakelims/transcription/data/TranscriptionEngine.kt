package info.proteo.cupcakelims.transcription.data

import java.io.File

data class TranscriptionSegment(
    val text: String,
    val timestamp: Double,
    val duration: Double
)

data class TranscriptionResult(
    val text: String,
    val languageCode: String,
    val isOnDevice: Boolean,
    val segments: List<TranscriptionSegment>
)

sealed class TranscriptionError(message: String) : Exception(message) {
    object PermissionDenied : TranscriptionError("Microphone permission is required to transcribe on this device.")
    object RecognizerUnavailable : TranscriptionError("No on-device speech recognizer is available.")
    object LanguageUnavailable : TranscriptionError("This device has no on-device recognizer for that language.")
    data class Failed(val reason: String) : TranscriptionError(reason)
}

interface TranscriptionEngine {
    val kind: TranscriptionEngineKind
    suspend fun supportsOnDeviceRecognition(languageCode: String): Boolean
    suspend fun transcribe(file: File, languageCode: String, vocabulary: List<String>): TranscriptionResult
}

enum class TranscriptionEngineKind(val wireValue: String, val label: String) {
    DEVICE("device", "Device"),
    WHISPER("whisper", "Whisper"),
    SERVER("server", "Server only");

    companion object {
        fun fromWireValue(value: String?): TranscriptionEngineKind =
            entries.firstOrNull { it.wireValue == value } ?: DEVICE
    }
}

data class SpokenLanguage(val code: String, val label: String)

object SpokenLanguages {
    val supported: List<SpokenLanguage> = listOf(
        SpokenLanguage("en-US", "English (US)"),
        SpokenLanguage("es-ES", "Spanish (Spain)"),
        SpokenLanguage("fr-FR", "French (France)"),
        SpokenLanguage("de-DE", "German (Germany)"),
        SpokenLanguage("zh-Hans", "Chinese (Simplified)"),
        SpokenLanguage("ja-JP", "Japanese (Japan)")
    )

    fun defaultFor(deviceLanguageTag: String): String {
        supported.firstOrNull { it.code.equals(deviceLanguageTag, ignoreCase = true) }?.let { return it.code }
        val languageCode = deviceLanguageTag.substringBefore('-')
        supported.firstOrNull { it.code.substringBefore('-').equals(languageCode, ignoreCase = true) }
            ?.let { return it.code }
        return "en-US"
    }
}
