package info.proteo.cupcakelims.job.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.project.data.ProjectEntity
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: JobRepository
    private val knownInstanceStore = mockk<KnownInstanceStore>()
    private val secureTokenStore = mockk<SecureTokenStore>()

    private val instanceId = "test-instance"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CupcakeDatabase::class.java
        ).allowMainThreadQueries().build()

        val databaseProvider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        every { knownInstanceStore.instances } returns flowOf(
            listOf(KnownInstance(id = instanceId, label = "Test", baseUrl = server.url("/").toString()))
        )

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        val apiClientProvider = ApiClientProvider(OkHttpClient(), json)
        val outboxRepository = OutboxRepository(databaseProvider)

        repository = JobRepository(
            apiClientProvider,
            databaseProvider,
            secureTokenStore,
            knownInstanceStore,
            outboxRepository,
            mockk(relaxed = true)
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun signedOutCreateJobCreatesLocalRowOnlyWithNoNetworkCallAndNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null

        val result = repository.createJob(instanceId, "Offline Job", "analysis")

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val rows = db.jobDao().observeAll().first()
        assertEquals(1, rows.size)
        assertEquals("Offline Job", rows[0].jobName)
        assertNull(rows[0].serverId)
        assertEquals(0, db.outboxDao().fetchPending().size)
    }

    @Test
    fun signedInAndServerSucceedsUpdatesRowWithServerIdAndNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody("""{"id": 55, "job_name": "Online Job", "job_type": "analysis", "status": "draft"}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createJob(instanceId, "Online Job", "analysis")

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        assertEquals(0, db.outboxDao().fetchPending().size)
        val stored = db.jobDao().getByServerId(55L)
        assertNotNull(stored)
        assertEquals("Online Job", stored?.jobName)
    }

    @Test
    fun signedInAndTransportFailureQueuesOutboxAndKeepsLocalRowWithNoServerId() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = repository.createJob(instanceId, "Doomed Job", "analysis")

        assertTrue(result.isSuccess)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals("createJob", pending[0].operationType)
    }

    @Test
    fun signedOutCreateJobLinksAnUnsyncedLocalProjectByClientId() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null
        db.projectDao().upsert(ProjectEntity(clientId = "local-project", projectName = "Local", createdAt = 1))

        val result = repository.createJob(instanceId, "Offline Job", "analysis", projectClientId = "local-project")

        assertTrue(result.isSuccess)
        val job = db.jobDao().observeAll().first().single()
        assertEquals("local-project", job.projectClientId)
        assertNull(job.projectId)
    }

    @Test
    fun jobLinkedToUnsyncedProjectQueuesAndSyncsWithTheProjectServerIdOnceAvailable() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.projectDao().upsert(ProjectEntity(clientId = "local-project", projectName = "Local", createdAt = 1))

        val result = repository.createJob(instanceId, "Queued Job", "analysis", projectClientId = "local-project")

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        val jobClientId = pending[0].relatedClientId

        assertThrows(SyncDependencyException::class.java) {
            runBlocking { repository.syncLocallyCreatedJob(instanceId, jobClientId) }
        }
        assertEquals(0, server.requestCount)

        db.projectDao().upsert(ProjectEntity(clientId = "local-project", serverId = 12L, projectName = "Local", createdAt = 1))
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody("""{"id": 77, "job_name": "Queued Job", "job_type": "analysis", "status": "draft", "project": 12}""")
                .setHeader("Content-Type", "application/json")
        )

        repository.syncLocallyCreatedJob(instanceId, jobClientId)

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("\"project\":12"))
        val stored = db.jobDao().getByClientId(jobClientId)
        assertEquals(77L, stored?.serverId)
        assertEquals(12L, stored?.projectId)
        assertEquals("local-project", stored?.projectClientId)
    }

    private suspend fun insertSyncedJob(clientId: String, serverId: Long): JobEntity {
        val entity = JobEntity(
            clientId = clientId,
            serverId = serverId,
            jobName = "Job $clientId",
            isLocallyAuthored = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        db.jobDao().upsert(entity)
        return entity
    }

    @Test
    fun createMetadataTableCreatesBlankTemplateThenCreatesTableFromIt() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        insertSyncedJob("client-1", serverId = 10L)
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 900, "name": "Blank Template", "column_count": 0}""")
                .setHeader("Content-Type", "application/json")
        )
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"job_id": 10, "metadata_table": {"id": 500, "name": "Blank Template", "sample_count": 2, "columns": [], "can_edit": true}}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createMetadataTable(instanceId, "client-1", "Blank Table", sampleCount = 2)

        assertTrue(result.isSuccess)
        assertEquals(2, server.requestCount)
        val firstRequest = server.takeRequest()
        assertEquals("/metadata-table-templates/", firstRequest.path)
        val stored = db.jobDao().getByClientId("client-1")
        assertEquals(500L, stored?.metadataTableId)
        assertEquals("Blank Template", stored?.metadataTableName)
    }

    @Test
    fun createMetadataTableFromExistingTemplateSkipsBlankTemplateCreation() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        insertSyncedJob("client-2", serverId = 20L)
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"job_id": 20, "metadata_table": {"id": 700, "name": "Reused Template", "sample_count": 3, "columns": [], "can_edit": true}}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createMetadataTableFromExistingTemplate(instanceId, "client-2", templateId = 42L, sampleCount = 3)

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("/instrument-jobs/20/create_metadata_from_template/", request.path)
        assertTrue(request.body.readUtf8().contains("\"template_id\":42"))
        val stored = db.jobDao().getByClientId("client-2")
        assertEquals(700L, stored?.metadataTableId)
        assertEquals("Reused Template", stored?.metadataTableName)
    }

    @Test
    fun listMetadataTableTemplatesParsesResultsFromPaginatedResponse() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """{"count": 1, "next": null, "previous": null, "results": [
                        {"id": 1, "name": "Existing Template", "column_count": 5, "schema_names": ["human"], "visibility": "private"}
                    ]}"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.listMetadataTableTemplates(instanceId, search = null)

        assertTrue(result.isSuccess)
        val templates = result.getOrThrow()
        assertEquals(1, templates.size)
        assertEquals("Existing Template", templates[0].name)
        assertEquals(5, templates[0].columnCount)
        assertEquals(listOf("human"), templates[0].schemaNames)
    }

    @Test
    fun listColumnTemplatesParsesResultsFromPaginatedResponse() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """{"count": 1, "next": null, "previous": null, "results": [
                        {"id": 1001, "name": "assay name", "column_name": "assay name", "column_type": "special", "schema_name": "base"}
                    ]}"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.listColumnTemplates(instanceId, search = "assay")

        assertTrue(result.isSuccess)
        val templates = result.getOrThrow()
        assertEquals(1, templates.size)
        assertEquals("assay name", templates[0].columnName)
        assertEquals("special", templates[0].columnType)
        assertEquals("base", templates[0].schemaName)
        val request = server.takeRequest()
        assertTrue(request.path?.contains("search=assay") == true)
    }
}
