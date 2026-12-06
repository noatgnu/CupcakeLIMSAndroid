package info.proteo.cupcakelims.ontology

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineOntologySearchTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var store: OntologyBundleStore
    private lateinit var search: OfflineOntologySearch

    @Before
    fun setUp() {
        store = OntologyBundleStore(context, OkHttpClient())
        search = OfflineOntologySearch(store)
        writeTissueBundle()
        writeSpeciesBundle()
    }

    @After
    fun tearDown() {
        store.deleteBundle("tissue")
        store.deleteBundle("species")
    }

    private fun writeTissueBundle() {
        val file = store.bundleFile("tissue")
        file.parentFile?.mkdirs()
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                """CREATE TABLE "tissue" ("identifier" TEXT, "accession" TEXT,
                   "synonyms" TEXT, "cross_references" TEXT)"""
            )
            db.execSQL("""INSERT INTO tissue VALUES ('Adrenal gland cortical cell','TS-1235','Adrenal cortex cell.; ',NULL)""")
            db.execSQL("""INSERT INTO tissue VALUES ('Cell membrane','TS-9001','Plasma membrane',NULL)""")
            db.execSQL("""INSERT INTO tissue VALUES ('Abdomen','TS-0001',NULL,NULL)""")
            db.execSQL("""INSERT INTO tissue VALUES ('100% pure sample','TS-7777',NULL,NULL)""")
        }
    }

    private fun writeSpeciesBundle() {
        val file = store.bundleFile("species")
        file.parentFile?.mkdirs()
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                """CREATE TABLE "species" ("id" INTEGER, "code" TEXT, "taxon" INTEGER,
                   "official_name" TEXT, "common_name" TEXT, "synonym" TEXT)"""
            )
            db.execSQL("""INSERT INTO species VALUES (1,'ACRHU',46687,'Acropora humilis','Finger staghorn coral',NULL)""")
            db.execSQL("""INSERT INTO species VALUES (2,'HUMAN',9606,'Homo sapiens','Human',NULL)""")
        }
    }

    @Test
    fun contains_search_matches_anywhere_in_the_row() = runBlocking {
        val buckets = search.search("cell", setOf("tissue"), OntologyMatchType.CONTAINS)
        val titles = buckets.single().terms.map { it.title }
        assertTrue(titles.contains("Cell membrane"))
        assertTrue(titles.contains("Adrenal gland cortical cell"))
    }

    @Test
    fun starts_with_search_anchors_to_the_beginning() = runBlocking {
        val buckets = search.search("cell", setOf("tissue"), OntologyMatchType.STARTS_WITH)
        val titles = buckets.single().terms.map { it.title }
        assertTrue(titles.contains("Cell membrane"))
        assertTrue(!titles.contains("Adrenal gland cortical cell"))
    }

    @Test
    fun accession_comes_from_the_bundle_column_not_the_title() = runBlocking {
        val buckets = search.search("Abdomen", setOf("tissue"), OntologyMatchType.CONTAINS)
        val term = buckets.single().terms.single() as OntologyTerm.Simple
        assertEquals("Abdomen", term.title)
        assertEquals("TS-0001", term.accession)
        assertEquals("tissue:TS-0001", term.id)
    }

    @Test
    fun a_percent_sign_typed_by_the_user_is_a_literal_not_a_wildcard() = runBlocking {
        val matching = search.search("100%", setOf("tissue"), OntologyMatchType.CONTAINS)
        assertEquals("100% pure sample", matching.single().terms.single().title)

        val nonMatching = search.search("zz%", setOf("tissue"), OntologyMatchType.CONTAINS)
        assertTrue(nonMatching.isEmpty())
    }

    @Test
    fun species_uses_its_own_column_names() = runBlocking {
        val buckets = search.search("Homo", setOf("species"), OntologyMatchType.CONTAINS)
        val term = buckets.single().terms.single() as OntologyTerm.Simple
        assertEquals("Homo sapiens", term.title)
        assertEquals("HUMAN", term.accession)
    }

    @Test
    fun a_type_that_is_not_downloaded_is_skipped_rather_than_failing() = runBlocking {
        val buckets = search.search("cell", setOf("tissue", "mondo"), OntologyMatchType.CONTAINS)
        assertEquals(listOf("tissue"), buckets.map { it.typeKey })
    }

    @Test
    fun a_below_minimum_query_returns_nothing() = runBlocking {
        assertTrue(search.search("c", setOf("tissue"), OntologyMatchType.CONTAINS).isEmpty())
    }
}
