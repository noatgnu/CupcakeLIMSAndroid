package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationTermCasingTest {
    @Test
    fun geneSymbolsKeepTheSpellingFromTheSourceText() {
        assertEquals(
            "The RAB8A band is weaker in the knockout cells, so repeat the Western blot.",
            TranslationTermCasing.restore(
                "Die RAB8A-Bande ist in den Knockout-Zellen schwächer, deshalb den Western Blot wiederholen.",
                "The Rab8a band is weaker in the knockout cells, so repeat the Western blot."
            )
        )
        assertEquals(
            "Run SDS-PAGE with pET28a and BL21 cells.",
            TranslationTermCasing.restore("SDS-PAGEでpET28aとBL21細胞を使う。", "Run sds-page with Pet28a and bl21 cells.")
        )
    }

    @Test
    fun ordinaryWordsAndNumbersAreLeftAlone() {
        assertEquals(
            "Centrifuge at 14,000 g for 10 minutes. Le surnageant.",
            TranslationTermCasing.restore("Centrifuger à 14 000 g pendant 10 minutes. Le surnageant.", "Centrifuge at 14,000 g for 10 minutes. Le surnageant.")
        )
        assertEquals("rab8ab is a different word", TranslationTermCasing.restore("RAB8A", "rab8ab is a different word"))
    }
}
