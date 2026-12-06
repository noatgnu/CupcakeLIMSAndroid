package info.proteo.cupcakelims.ontology

import info.proteo.cupcakelims.ontology.data.GitHubRelease
import info.proteo.cupcakelims.ontology.data.OntologyBundleSchema
import info.proteo.cupcakelims.ontology.data.OntologyManifest
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OntologyBundleSchemaTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the real published manifest decodes`() {
        val payload = javaClass.classLoader!!
            .getResourceAsStream("ontology-manifest.json")!!
            .bufferedReader().readText()

        val manifest = json.decodeFromString<OntologyManifest>(payload)

        assertEquals(1, manifest.formatVersion)
        assertEquals(16, manifest.tables.size)
        val species = manifest.tables.single { it.name == "species" }
        assertEquals("ontology-species.sqlite.gz", species.file)
        assertTrue(species.rowCount > 20_000)
        assertTrue(species.compressedBytes > 0)
    }

    @Test
    fun `every searchable type in the registry has a column mapping`() {
        val mapped = OntologyBundleSchema.searchableTypeKeys()
        val offlineBundleTypeKeys = OntologyRegistry.termTypeKeys.toSet() - OntologyRegistry.onlineOnlySearchTypeKeys
        assertEquals(offlineBundleTypeKeys, mapped)
    }

    @Test
    fun `a github release payload decodes to its assets`() {
        val payload = """
            {"tag_name":"v0.0.3","assets":[
              {"name":"manifest-v0.0.3.json","browser_download_url":"https://example/manifest","size":3410},
              {"name":"ontology-tissue.sqlite.gz","browser_download_url":"https://example/tissue","size":28382}
            ]}
        """.trimIndent()

        val release = json.decodeFromString<GitHubRelease>(payload)

        assertEquals("v0.0.3", release.tagName)
        assertEquals(2, release.assets.size)
        assertEquals("https://example/tissue", release.assets[1].browserDownloadUrl)
    }

    @Test
    fun `like patterns wrap for contains and anchor for starts with`() {
        assertEquals("%cell%", OntologyBundleSchema.likePattern("cell", OntologyMatchType.CONTAINS))
        assertEquals("cell%", OntologyBundleSchema.likePattern("cell", OntologyMatchType.STARTS_WITH))
    }

    @Test
    fun `wildcards typed by the user are escaped rather than treated as wildcards`() {
        val pattern = OntologyBundleSchema.likePattern("50%_x", OntologyMatchType.CONTAINS)
        assertEquals("%50\\%\\_x%", pattern)
    }

    @Test
    fun `a generated query binds one parameter per searched column`() {
        val spec = OntologyBundleSchema.columnsFor("tissue")!!
        val sql = OntologyBundleSchema.buildQuery("tissue", "tissue", 25)!!
        assertEquals(spec.searchColumns.size, sql.count { it == '?' })
        assertTrue(sql.contains("FROM \"tissue\""))
        assertTrue(sql.contains("ESCAPE"))
        assertTrue(sql.contains("LIMIT 25"))
    }

    @Test
    fun `species searches its own column names not the generic ones`() {
        val spec = OntologyBundleSchema.columnsFor("species")!!
        assertTrue("official_name" in spec.searchColumns)
        assertTrue("common_name" in spec.searchColumns)
        assertEquals("official_name", spec.titleColumn)
        assertEquals("synonym", spec.synonymsColumn)
    }

    @Test
    fun `the two large bundles use the column names their real schemas declare`() {
        val taxonomy = OntologyBundleSchema.columnsFor("ncbi_taxonomy")!!
        assertEquals("scientific_name", taxonomy.titleColumn)
        assertEquals("tax_id", taxonomy.accessionColumn)
        assertTrue("common_name" in taxonomy.searchColumns)

        val chebi = OntologyBundleSchema.columnsFor("chebi")!!
        assertEquals("name", chebi.titleColumn)
        assertEquals("identifier", chebi.accessionColumn)
        assertTrue("formula" in chebi.searchColumns)
    }

    @Test
    fun `an unknown type key yields no columns and no query`() {
        assertNull(OntologyBundleSchema.columnsFor("not_a_real_ontology"))
        assertNull(OntologyBundleSchema.buildQuery("x", "not_a_real_ontology", 10))
    }

    @Test
    fun `subcellular location keeps its prefixed identifier column`() {
        val spec = OntologyBundleSchema.columnsFor("subcellular_location")
        assertNotNull(spec)
        assertEquals("location_identifier", spec!!.titleColumn)
        assertTrue("keyword" in spec.searchColumns)
    }
}
