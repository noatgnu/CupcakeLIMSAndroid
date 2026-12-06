package info.proteo.cupcakelims.ontology

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.SDRF_SCHEMA_TYPE_KEY
import info.proteo.cupcakelims.ontology.data.SdrfSchemaStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SdrfSchemaStoreTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val bundleStore = OntologyBundleStore(context, OkHttpClient())
    private val store = SdrfSchemaStore(bundleStore)

    @After
    fun tearDown() {
        bundleStore.deleteBundle(SDRF_SCHEMA_TYPE_KEY)
    }

    private fun writeBundle() {
        val file = bundleStore.bundleFile(SDRF_SCHEMA_TYPE_KEY)
        file.parentFile?.mkdirs()
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                """CREATE TABLE "schema" (name TEXT, display_name TEXT, description TEXT,
                   version TEXT, extends TEXT, usable_alone INTEGER, layer TEXT,
                   requires TEXT, excludes TEXT, tags TEXT, columns_json TEXT)"""
            )
            db.execSQL("""INSERT INTO "schema" (name, display_name, description, version) VALUES ('base','base','Base schema','1.1.0')""")
            db.execSQL("""INSERT INTO "schema" (name, display_name, description, version) VALUES ('cell-lines','cell lines','Cell lines','1.1.0')""")
            db.execSQL("""INSERT INTO "schema" (name, display_name, description, version) VALUES ('nameless',NULL,NULL,'1.0.0')""")
        }
    }

    @Test
    fun reports_unavailable_when_the_bundle_has_not_been_imported() {
        bundleStore.deleteBundle(SDRF_SCHEMA_TYPE_KEY)
        assertFalse(store.isAvailable())
        assertTrue(runBlocking { store.schemas() }.isEmpty())
    }

    @Test
    fun reads_schemas_from_the_table_named_schema_not_sdrf() = runBlocking {
        writeBundle()
        assertTrue(store.isAvailable())
        val schemas = store.schemas()
        assertEquals(3, schemas.size)
        assertEquals(listOf("base", "cell-lines", "nameless"), schemas.map { it.name })
        assertEquals("cell lines", schemas[1].displayName)
        assertEquals("1.1.0", schemas[1].version)
    }

    @Test
    fun a_missing_display_name_falls_back_to_the_schema_name() = runBlocking {
        writeBundle()
        val nameless = store.schemas().single { it.name == "nameless" }
        assertEquals("nameless", nameless.label)
    }
}
