package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.metadata.ui.MetadataTableEditorViewModel
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineOntologyTermCheckTest {
    private val vocabulary = listOf(
        Triple("MS:1001911", "Q Exactive", "instrument"),
        Triple("MS:1001251", "Trypsin", "cleavage agent")
    )

    private val check = OfflineOntologyTermCheck(
        isImported = { it == "ms_unique_vocabularies" },
        search = { text, queries, _ ->
            queries.associateWith { query ->
                vocabulary
                    .filter { (_, name, type) ->
                        query.typeKey == "ms_unique_vocabularies" &&
                            (query.termType == null || query.termType == type) &&
                            name.startsWith(text, ignoreCase = true)
                    }
                    .map { (accession, name, _) -> OntologyTerm.Simple(accession, query.typeKey, name, accession, null) as OntologyTerm }
            }.filterValues { it.isNotEmpty() }
        }
    )

    @Test
    fun `an instrument column only accepts instrument terms`() = runBlocking {
        val verdicts = check.lookup(
            listOf(
                OntologyCandidate("Q Exactive", listOf("ms"), "comment[instrument]"),
                OntologyCandidate("Trypsin", listOf("ms"), "comment[instrument]")
            )
        )
        assertEquals(true, verdicts[OfflineOntologyTermCheck.cacheKey("Q Exactive", listOf("ms"))])
        assertEquals(false, verdicts[OfflineOntologyTermCheck.cacheKey("Trypsin", listOf("ms"))])
    }

    @Test
    fun `a cleavage agent column accepts trypsin`() = runBlocking {
        val verdicts = check.lookup(listOf(OntologyCandidate("trypsin", listOf("ms"), "comment[cleavage agent details]")))
        assertEquals(true, verdicts[OfflineOntologyTermCheck.cacheKey("trypsin", listOf("ms"))])
    }

    @Test
    fun `an ontology with nothing imported is never marked`() = runBlocking {
        val verdicts = check.lookup(listOf(OntologyCandidate("HeLa", listOf("cl"), "characteristics[cell type]")))
        assertTrue(verdicts.isEmpty())
    }

    @Test
    fun `share links use the web app hash route`() {
        assertEquals(
            "https://lab.example.org/#/shared/abc123",
            MetadataTableEditorViewModel.shareLinkFor("https://lab.example.org/api/v1/", "abc123")
        )
        assertEquals(
            "https://lab.example.org/cupcake/#/shared/t",
            MetadataTableEditorViewModel.shareLinkFor("https://lab.example.org/cupcake/api/v1", "t")
        )
    }
}
