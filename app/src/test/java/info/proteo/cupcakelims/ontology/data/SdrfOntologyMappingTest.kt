package info.proteo.cupcakelims.ontology.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SdrfOntologyMappingTest {
    @Test
    fun `SDRF ontology names map to the offline store with term types from the column name`() {
        assertEquals(
            listOf(OfflineOntologyQuery("species"), OfflineOntologyQuery("ncbi_taxonomy")),
            SdrfOntologyMapping.queries("ncbitaxon", "characteristics[organism]")
        )
        assertEquals(listOf(OfflineOntologyQuery("cell_ontology")), SdrfOntologyMapping.queries("cl", "characteristics[cell type]"))
        assertEquals(
            listOf(OfflineOntologyQuery("ms_unique_vocabularies", "instrument")),
            SdrfOntologyMapping.queries("ms", "comment[instrument]")
        )
        assertEquals(
            listOf(OfflineOntologyQuery("ms_unique_vocabularies", "cleavage agent")),
            SdrfOntologyMapping.queries("ms", "comment[cleavage agent details]")
        )
        assertEquals(
            listOf(OfflineOntologyQuery("ms_unique_vocabularies", "developmental stage")),
            SdrfOntologyMapping.queries("efo", "characteristics[developmental stage]")
        )
        assertEquals(listOf(OfflineOntologyQuery("ms_unique_vocabularies", "sex")), SdrfOntologyMapping.queries("pato", "characteristics[sex]"))
        assertEquals(listOf(OfflineOntologyQuery("uberon")), SdrfOntologyMapping.queries("uberon", "characteristics[organism part]"))
        assertEquals(listOf(OfflineOntologyQuery("species")), SdrfOntologyMapping.queries("species", "anything"))
        assertTrue(SdrfOntologyMapping.queries("ncit", "characteristics[disease]").isEmpty())
    }

    @Test
    fun `term type is read from custom filters for the matching ontology only`() {
        val filters = """{"ms_unique_vocabularies":{"term_type":"instrument"}}"""
        assertEquals("instrument", SdrfOntologyMapping.termType(filters, "ms_unique_vocabularies"))
        assertNull(SdrfOntologyMapping.termType(filters, "species"))
        assertNull(SdrfOntologyMapping.termType(null, "ms_unique_vocabularies"))
        assertNull(SdrfOntologyMapping.termType("not json", "ms_unique_vocabularies"))
    }

    @Test
    fun `a term type filter adds a term_type condition to the bundle query`() {
        val filtered = OntologyBundleSchema.buildQuery("ms_unique_vocabularies", "ms_unique_vocabularies", 10, filterTermType = true)!!
        val plain = OntologyBundleSchema.buildQuery("ms_unique_vocabularies", "ms_unique_vocabularies", 10)!!
        assertTrue(filtered.contains("AND \"term_type\" = ? COLLATE NOCASE"))
        assertTrue(!plain.contains("term_type"))
        assertEquals(filtered.count { it == '?' }, plain.count { it == '?' } + 1)
    }
}
