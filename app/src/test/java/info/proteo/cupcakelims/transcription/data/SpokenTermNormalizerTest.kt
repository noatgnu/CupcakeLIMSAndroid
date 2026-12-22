package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTermNormalizerTest {
    private val terms = listOf("RAB32", "RAB8A", "RAB10", "LRRK2", "Phos-tag", "lysate")

    @Test
    fun spacedHyphenatedAndSpelledOutGeneNamesBecomeTheExactHintTerm() {
        assertEquals("We knocked down RAB32 and RAB8A.", SpokenTermNormalizer.normalize("We knocked down Rab 32 and Rab 8a.", terms))
        assertEquals("Load RAB32 and RAB8A.", SpokenTermNormalizer.normalize("Load rab thirty two and rab eight a.", terms))
        assertEquals("RAB10 and RAB10 lysate", SpokenTermNormalizer.normalize("RAB-10 and Rab10 lysate", terms))
        assertEquals("LRRK2 phosphorylates it", SpokenTermNormalizer.normalize("L R R K two phosphorylates it", terms))
        assertEquals("on a Phos-tag gel", SpokenTermNormalizer.normalize("on a phos tag gel", terms))
    }

    @Test
    fun spokenFormsMapArbitraryPhrasingToTheTerm() {
        assertEquals(
            "the LRRK2 inhibitor",
            SpokenTermNormalizer.normalize("the lark two inhibitor", terms, mapOf("lark two" to "LRRK2"))
        )
    }

    @Test
    fun ordinaryTextPunctuationBoundariesAndPlainWordsAreLeftAlone() {
        assertEquals("Step 3 then Lysate.", SpokenTermNormalizer.normalize("Step 3 then Lysate.", terms))
        assertEquals("Add rab, 32 more", SpokenTermNormalizer.normalize("Add rab, 32 more", terms))
        assertEquals("round 32 and rub 8", SpokenTermNormalizer.normalize("round 32 and rub 8", terms))
        assertEquals("thirty two samples", SpokenTermNormalizer.normalize("thirty two samples", terms))
        assertEquals("anything", SpokenTermNormalizer.normalize("anything", emptyList()))
    }
}
