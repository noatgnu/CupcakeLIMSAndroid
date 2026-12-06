package info.proteo.cupcakelims.ontology

import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import info.proteo.cupcakelims.ontology.data.OntologySuggestionDto
import info.proteo.cupcakelims.ontology.data.OntologySuggestionsResponse
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import info.proteo.cupcakelims.ontology.data.toTerm
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OntologyTermMappingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun decode(payload: String): OntologySuggestionDto =
        json.decodeFromString<OntologySuggestionsResponse>(payload).suggestions.single()

    @Test
    fun `a below-minimum query returns the results shape with no suggestions key`() {
        val response = json.decodeFromString<OntologySuggestionsResponse>("""{"results": []}""")
        assertTrue(response.suggestions.isEmpty())
    }

    @Test
    fun `species maps official_name and common_name from full_data`() {
        val dto = decode(
            """
            {"ontology_type":"species","suggestions":[{
              "id":"46687","value":"Acropora humilis","display_name":"Acropora humilis",
              "description":"Acropora humilis","ontology_type":"species",
              "full_data":{"code":"ACRHU","taxon":46687,"official_name":"Acropora humilis",
                           "common_name":"Finger staghorn coral","synonym":null}
            }],"count":1}
            """.trimIndent()
        )

        val term = dto.toTerm("species")
        assertTrue(term is OntologyTerm.Taxonomy)
        term as OntologyTerm.Taxonomy
        assertEquals("species:46687", term.id)
        assertEquals("Acropora humilis", term.scientificName)
        assertEquals("Finger staghorn coral", term.commonName)
        assertNull(term.synonyms)
    }

    @Test
    fun `subcellular location maps its identifier topology and orientation`() {
        val dto = decode(
            """
            {"ontology_type":"subcellular_location","suggestions":[{
              "id":"SL-0007","value":"Acrosome","display_name":"Acrosome",
              "description":"The acrosome is a large lysosome-like vesicle.",
              "ontology_type":"subcellular_location",
              "full_data":{"location_identifier":"Acrosome","topology_identifier":null,
                           "orientation_identifier":null,"accession":"SL-0007",
                           "definition":"The acrosome is a large lysosome-like vesicle.",
                           "synonyms":"Acrosomal vesicle.; "}
            }],"count":1}
            """.trimIndent()
        )

        val term = dto.toTerm("subcellular_location")
        assertTrue(term is OntologyTerm.SubcellularLocation)
        term as OntologyTerm.SubcellularLocation
        assertEquals("Acrosome", term.title)
        assertEquals("SL-0007", term.accession)
        assertEquals("Acrosomal vesicle.; ", term.synonyms)
        assertNull(term.topology)
        assertNull(term.orientation)
    }

    @Test
    fun `ms vocabularies fall back to the simple term and surface term_type as a badge`() {
        val dto = decode(
            """
            {"ontology_type":"ms_unique_vocabularies","suggestions":[{
              "id":"EFO:0005500","value":"EFO:0005500","display_name":"4-cell embryo Ce",
              "description":"C. elegans 20-40min after first cleavage.",
              "ontology_type":"ms_unique_vocabularies",
              "full_data":{"accession":"EFO:0005500","name":"4-cell embryo Ce",
                           "definition":"C. elegans 20-40min after first cleavage.",
                           "term_type":"developmental stage"}
            }],"count":1}
            """.trimIndent()
        )

        val term = dto.toTerm("ms_unique_vocabularies")
        assertTrue(term is OntologyTerm.Simple)
        term as OntologyTerm.Simple
        assertEquals("4-cell embryo Ce", term.title)
        assertEquals("EFO:0005500", term.accession)
        assertEquals("developmental stage", term.badge)
    }

    @Test
    fun `tissue keeps its synonyms and accession`() {
        val dto = decode(
            """
            {"ontology_type":"tissue","suggestions":[{
              "id":"TS-1235","value":"Adrenal gland cortical cell",
              "display_name":"Adrenal gland cortical cell","description":"Adrenal cortex cell.; ",
              "ontology_type":"tissue",
              "full_data":{"identifier":"Adrenal gland cortical cell","accession":"TS-1235",
                           "synonyms":"Adrenal cortex cell.; ","cross_references":null}
            }],"count":1}
            """.trimIndent()
        )

        val term = dto.toTerm("tissue") as OntologyTerm.Simple
        assertEquals("Adrenal gland cortical cell", term.title)
        assertEquals("TS-1235", term.accession)
        assertEquals("Adrenal cortex cell.; ", term.synonyms)
    }

    @Test
    fun `a missing full_data still yields a usable term`() {
        val dto = OntologySuggestionDto(
            id = "X:1",
            value = "ACC-1",
            displayName = "Bare Term",
            description = "No full data here"
        )
        val term = dto.toTerm("mondo") as OntologyTerm.Simple
        assertEquals("mondo:X:1", term.id)
        assertEquals("Bare Term", term.title)
        assertEquals("ACC-1", term.accession)
        assertNull(term.badge)
    }

    @Test
    fun `match types carry the wire values the endpoint expects`() {
        assertEquals("contains", OntologyMatchType.CONTAINS.wireValue)
        assertEquals("startswith", OntologyMatchType.STARTS_WITH.wireValue)
    }

    @Test
    fun `the registry covers every documented database and disables the two heavy ones`() {
        assertEquals(16, OntologyRegistry.termTypeKeys.size)
        assertTrue(OntologyRegistry.termTypeKeys.all { OntologyRegistry.displayNames.containsKey(it) })
        assertTrue("ncbi_taxonomy" !in OntologyRegistry.defaultEnabled)
        assertTrue("chebi" !in OntologyRegistry.defaultEnabled)
        assertTrue("species" in OntologyRegistry.defaultEnabled)
    }
}
