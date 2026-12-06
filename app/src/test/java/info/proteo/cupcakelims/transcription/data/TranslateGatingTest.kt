package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslateGatingTest {

    @Test
    fun `offered for a non-english transcript that has no translation yet`() {
        assertTrue(TranslateGating.shouldOfferTranslation("ja-JP", "こんにちは", ""))
        assertTrue(TranslateGating.shouldOfferTranslation("fr-FR", "bonjour", ""))
    }

    @Test
    fun `never offered for english`() {
        assertFalse(TranslateGating.shouldOfferTranslation("en-US", "hello", ""))
        assertFalse(TranslateGating.shouldOfferTranslation("en-GB", "hello", ""))
    }

    @Test
    fun `bare language codes are handled like their regional variants`() {
        assertFalse(TranslateGating.shouldOfferTranslation("en", "hello", ""))
        assertTrue(TranslateGating.shouldOfferTranslation("de", "hallo", ""))
    }

    @Test
    fun `not offered without a transcript`() {
        assertFalse(TranslateGating.shouldOfferTranslation("ja-JP", "", ""))
    }

    @Test
    fun `not offered once a translation exists`() {
        assertFalse(TranslateGating.shouldOfferTranslation("ja-JP", "こんにちは", "hello"))
    }

    @Test
    fun `the unavailable message is the exact iOS wording`() {
        assertEquals(
            "Translation couldn't complete on this device right now.",
            TRANSLATION_UNAVAILABLE_MESSAGE
        )
    }
}
