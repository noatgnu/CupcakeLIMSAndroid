package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SdrfColumnOntologyMappingTest {
    @Test
    fun instrumentColumnMapsToMsUniqueVocabulariesInstrument() {
        val config = SdrfColumnOntologyMapping.defaultConfig("comment[instrument]")
        assertEquals("ms_unique_vocabularies", config?.ontologyType)
        assertEquals("""{"ms_unique_vocabularies":{"term_type":"instrument"}}""", config?.customFiltersJson)
    }

    @Test
    fun lookupIsCaseInsensitiveAndTrimmed() {
        val config = SdrfColumnOntologyMapping.defaultConfig("  Characteristics[Organism] ")
        assertEquals("species", config?.ontologyType)
        assertNull(config?.customFiltersJson)
    }

    @Test
    fun unknownColumnReturnsNull() {
        assertNull(SdrfColumnOntologyMapping.defaultConfig("comment[custom_note]"))
    }

    @Test
    fun formatsNameAndAccessionAsSdrfNtAc() {
        assertEquals(
            "NT=LTQ Orbitrap Velos;AC=MS:1001742",
            SdrfColumnOntologyMapping.formatSuggestionValue(
                displayName = "LTQ Orbitrap Velos",
                name = "LTQ Orbitrap Velos",
                accession = "MS:1001742"
            )
        )
    }

    @Test
    fun formatsWithoutAccessionAsPlainName() {
        assertEquals(
            "Homo sapiens",
            SdrfColumnOntologyMapping.formatSuggestionValue(
                displayName = "Homo sapiens",
                name = null,
                accession = null
            )
        )
    }
}
