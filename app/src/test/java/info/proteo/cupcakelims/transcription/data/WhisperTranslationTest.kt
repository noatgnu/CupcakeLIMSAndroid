package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperTranslationTest {
    private val englishOnly = WhisperModelVariant("base.en", "Base (English)", 1, multilingual = false)
    private val multilingual = WhisperModelVariant("base", "Base (multilingual)", 1, multilingual = true)

    @Test
    fun `translation needs a multilingual model`() {
        assertFalse(WhisperTranslation.canTranslate("fr-FR", listOf(englishOnly)))
        assertTrue(WhisperTranslation.canTranslate("fr-FR", listOf(englishOnly, multilingual)))
    }

    @Test
    fun `english speech is never translated`() {
        assertFalse(WhisperTranslation.canTranslate("en-US", listOf(multilingual)))
    }
}
