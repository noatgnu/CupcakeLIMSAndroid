package info.proteo.cupcakelims.transcription.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val TRANSLATION_UNAVAILABLE_MESSAGE = "Translation couldn't complete on this device right now."

object TranslateGating {
    fun shouldOfferTranslation(baseLanguageCode: String, transcript: String, translatedText: String): Boolean =
        baseLanguageCode.substringBefore('-').lowercase() != "en" &&
            transcript.isNotEmpty() &&
            translatedText.isEmpty()
}

@Singleton
class OnDeviceTranslator @Inject constructor() {

    suspend fun translateToEnglish(text: String, sourceLanguageCode: String): Result<String> {
        val source = TranslateLanguage.fromLanguageTag(sourceLanguageCode.substringBefore('-'))
            ?: return Result.failure(IllegalArgumentException("Unsupported source language"))

        val translator = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(TranslateLanguage.ENGLISH)
                .build()
        )
        return try {
            translator.await { downloadModelIfNeeded(DownloadConditions.Builder().build()) }
            Result.success(TranslationTermCasing.restore(text, translator.await { translate(text) }))
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            translator.close()
        }
    }

    private suspend fun <T, R> T.await(block: T.() -> com.google.android.gms.tasks.Task<R>): R =
        suspendCancellableCoroutine { continuation ->
            block()
                .addOnSuccessListener { value -> if (continuation.isActive) continuation.resume(value) }
                .addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
        }
}
