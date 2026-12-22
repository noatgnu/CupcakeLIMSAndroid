package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTranscriptionContextTest {
    @Test
    fun `current step terms come first, then reagents, then the rest of the protocol`() {
        val terms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = listOf("Expression and purification of Rab10 (1-181)"),
            sectionDescriptions = listOf("Preparation of cell lysate"),
            reagentNames = listOf("Superdex 75 Increase", "Ni-agarose resin (50% slurry)"),
            stepDescriptions = listOf("Bind His-Rab10 to Ni-agarose and wash with Ni-Wash buffer."),
            currentStepText = "Run on a Superdex 75 column and check monomeric Rab10 on a Phos-tag gel."
        )
        assertEquals(listOf("Superdex 75", "monomeric", "Rab10", "Phos-tag"), terms.take(4))
        assertTrue(terms.indexOf("Superdex 75 increase") < terms.indexOf("Ni-agarose resin"))
        assertTrue(terms.indexOf("Ni-agarose resin") < terms.indexOf("Ni-Wash"))
        assertTrue("His-Rab10" in terms)
        assertFalse(terms.any { it.equals("buffer", true) || it.equals("column", true) || it.startsWith("Expression") })
    }

    @Test
    fun `empty input gives an empty vocabulary`() {
        assertTrue(ProtocolTranscriptionContext.vocabulary(emptyList(), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `every term is at most four words and the list is capped`() {
        val words = (0 until 300).joinToString(" ") { "Zqx${it}ab" }
        val terms = ProtocolTranscriptionContext.focusedTerms(words, listOf("A very long reagent name that keeps going (1 M)"), emptyList())
        assertEquals(ProtocolTranscriptionContext.MAX_TERMS, terms.size)
        assertTrue(terms.all { SpecialistTermExtractor.wordCount(it) <= SpecialistTermExtractor.MAX_TERM_WORDS })
    }

    @Test
    fun `protocol terms are ranked by frequency and prefer the lowercase spelling`() {
        val terms = ProtocolTranscriptionContext.focusedTerms(
            null,
            emptyList(),
            listOf("Thrombin cleavage first.", "Add kanamycin, then thrombin.", "Dialyse after thrombin cleavage.")
        )
        assertEquals("thrombin", terms.first())
        assertTrue("kanamycin" in terms)
        assertFalse("Thrombin" in terms)
    }

    @Test
    fun `specialist tokens are kept and everyday words, units and numbers are dropped`() {
        listOf("Rab10", "HiPrep", "IPTG", "Phos-tag", "Tris-HCl", "Ni-agarose", "unphosphorylated", "kanamycin", "sonicated", "lysate", "BL21(DE3)", "MST3")
            .forEach { assertTrue(it, SpecialistTermExtractor.isSpecialist(it)) }
        listOf("the", "Load", "overnight", "shaking", "purified", "buffer", "column", "mL", "µL", "pH", "rpm", "50", "1.2", "well-mixed", "washes")
            .forEach { assertFalse(it, SpecialistTermExtractor.isSpecialist(it)) }
    }

    @Test
    fun `extracts terms from HTML and template text, keeping numbered product names together`() {
        assertEquals(
            listOf("Source 15S", "Superdex 75"),
            SpecialistTermExtractor.terms("<p>Load onto the <b>Source 15S</b> column, then {{reagent:12}} Superdex 75 (GE).</p>")
        )
        assertEquals(listOf("Decant", "Superdex 75"), SpecialistTermExtractor.terms("Decant 12 L of culture into Superdex 75 tubes."))
    }

    @Test
    fun `reagent names lose bracketed concentrations and title-case common words`() {
        assertEquals("Tris-HCl", SpecialistTermExtractor.cleanedReagentName("Tris-HCl (1 M, pH 8.0)"))
        assertEquals("pET28a-Rab10(1-181) plasmid", SpecialistTermExtractor.cleanedReagentName("pET28a-Rab10(1-181) plasmid"))
        assertEquals("Source 15S resin", SpecialistTermExtractor.cleanedReagentName("Source 15S Resin"))
    }

    @Test
    fun `device biasing strings are deduplicated and capped at 100`() {
        val strings = TranscriptionHints.deviceBiasingStrings(listOf("Rab10", "rab10") + (0 until 150).map { "term$it" })
        assertEquals(100, strings.size)
        assertEquals("Rab10", strings.first())
    }

    @Test
    fun `whisper prompt adds whole terms in rank order within the character budget`() {
        assertEquals("Glossary: Rab10, MST3", TranscriptionHints.whisperPrompt(listOf("Rab10", "Superdex 75 Increase", "MST3"), 22))
        assertEquals(null, TranscriptionHints.whisperPrompt(emptyList(), 560))
    }
}
