package info.proteo.cupcakelims.transcription.data

const val TRANSLATION_UNAVAILABLE_MESSAGE = "Translation couldn't complete on this device right now."

object TranslateGating {
    fun shouldOfferTranslation(baseLanguageCode: String, transcript: String, translatedText: String): Boolean =
        baseLanguageCode.substringBefore('-').lowercase() != "en" &&
            transcript.isNotEmpty() &&
            translatedText.isEmpty()
}

interface Translator {
    val isAvailable: Boolean
    suspend fun translateToEnglish(text: String, sourceLanguageCode: String): Result<String>
}
