package info.proteo.cupcakelims.transcription.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StubTranslator @Inject constructor() : Translator {
    override val isAvailable: Boolean = false

    override suspend fun translateToEnglish(text: String, sourceLanguageCode: String): Result<String> =
        Result.failure(UnsupportedOperationException(TRANSLATION_UNAVAILABLE_MESSAGE))
}
