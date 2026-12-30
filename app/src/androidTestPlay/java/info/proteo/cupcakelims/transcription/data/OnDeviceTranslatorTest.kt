package info.proteo.cupcakelims.transcription.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnDeviceTranslatorTest {

    private val translator = OnDeviceTranslator()

    @Test
    fun translatesFrenchToEnglishOnDevice() = runBlocking {
        val result = translator.translateToEnglish("Bonjour, ajoutez le tampon.", "fr-FR")

        val translated = result.getOrNull()
        assertTrue("translation failed: ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue("unexpectedly empty translation", !translated.isNullOrBlank())
        assertTrue(
            "expected English output, got: $translated",
            translated!!.lowercase().contains("hello") || translated.lowercase().contains("add")
        )
    }

    @Test
    fun anUnsupportedSourceLanguageFailsInsteadOfHanging() = runBlocking {
        val result = translator.translateToEnglish("whatever", "zz-ZZ")
        assertTrue("expected failure for an unsupported language", result.isFailure)
    }
}
