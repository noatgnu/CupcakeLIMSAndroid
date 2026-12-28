package info.proteo.cupcakelims.asynctask.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.metadata.data.MetadataImportScope
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class SdrfImportRequestTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: AsyncTaskRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        val client = OkHttpClient()
        val instances = mockk<KnownInstanceStore>()
        every { instances.instances } returns flowOf(listOf(KnownInstance("lab", "Lab", server.url("/api/v1/").toString())))
        val tokens = mockk<SecureTokenStore>()
        every { tokens.deviceToken("lab") } returns "device-token"
        repository = AsyncTaskRepository(ApiClientProvider(client, json), client, tokens, instances)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun parts(body: String): Map<String, String> =
        Regex("""name="([a-z_]+)"(?:; filename="[^"]*")?\r\n(?:[^\r\n]+\r\n)*\r\n([^\r]*)""")
            .findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun anImportSendsTheFileAndItsScopeAsABackgroundTask() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(202).setBody("""{"task_id": "task-7", "message": "queued"}"""))
        val tsv = "source name\tcharacteristics[organism]\nsample 1\thomo sapiens\n"

        val result = repository.queueSdrfImport(
            "lab", 42L, "hep3.sdrf.tsv", tsv.toByteArray(), replaceExisting = true,
            importType = MetadataImportScope.STAFF_METADATA.wireValue
        )

        assertEquals("task-7", result.getOrThrow().taskId)
        val request = server.takeRequest()
        assertEquals("/api/v1/async-import/sdrf_file/", request.path)
        assertEquals("DeviceToken device-token", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        val fields = parts(body)
        assertEquals("42", fields["metadata_table_id"])
        assertEquals("true", fields["replace_existing"])
        assertEquals("staff_metadata", fields["import_type"])
        assertEquals("true", fields["validate_ontologies"])
        assertEquals("false", fields["apply_schema_templates"])
        assertTrue(body.contains("filename=\"hep3.sdrf.tsv\""))
        assertTrue(body.contains("sample 1\thomo sapiens"))
    }

    @Test
    fun aMergeImportSaysSo() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(202).setBody("""{"task_id": "task-8"}"""))

        repository.queueSdrfImport("lab", 5L, "a.tsv", "x\n".toByteArray(), replaceExisting = false, importType = "user_metadata")

        val fields = parts(server.takeRequest().body.readUtf8())
        assertEquals("false", fields["replace_existing"])
        assertEquals("user_metadata", fields["import_type"])
    }

    @Test
    fun onlyPeopleWhoCanEditStaffColumnsChooseTheScope() {
        assertEquals(MetadataImportScope.BOTH, MetadataImportScope.effective(MetadataImportScope.BOTH, canImportStaffColumns = true))
        MetadataImportScope.entries.forEach { selected ->
            assertEquals(MetadataImportScope.USER_METADATA, MetadataImportScope.effective(selected, canImportStaffColumns = false))
        }
        assertEquals(
            listOf("user_metadata", "staff_metadata", "both"),
            MetadataImportScope.entries.map { it.wireValue }
        )
        assertEquals(
            listOf("User Columns Only", "Staff Columns Only", "All Columns"),
            MetadataImportScope.entries.map { it.label }
        )
    }
}
