package info.proteo.cupcakelims.session.data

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
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: SessionRepository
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
        val okHttpClient = OkHttpClient()
        val apiClientProvider = ApiClientProvider(okHttpClient, json)
        val outboxRepository = OutboxRepository(databaseProvider)
        val protocolRepository = ProtocolRepository(apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore, outboxRepository)
        val pendingAnnotationFileStorage = PendingAnnotationFileStorage(ApplicationProvider.getApplicationContext())

        repository = SessionRepository(
            apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore, outboxRepository, protocolRepository,
            pendingAnnotationFileStorage, okHttpClient, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun protocol(clientId: String, serverId: Long?) = ProtocolEntity(
        clientId = clientId,
        serverId = serverId,
        protocolTitle = "Protocol $clientId",
        isLocallyAuthored = serverId == null,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis()
    )

    @Test
    fun signedOutCreatesLocalRowOnlyWithNoNetworkCallAndNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null

        val result = repository.createSession(instanceId, "Offline Session", enabled = false, protocolClientIds = emptyList())

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val rows = db.sessionDao().observeAll().first()
        assertEquals(1, rows.size)
        assertNull(rows[0].serverId)
        assertEquals(0, db.outboxDao().fetchPending().size)
    }

    @Test
    fun signedInWithNoAttachedProtocolsCreatesOnServerImmediately() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 10, "name": "Session A", "enabled": false, "protocols": [], "status": "draft"}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createSession(instanceId, "Session A", enabled = false, protocolClientIds = emptyList())

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        assertEquals(0, db.outboxDao().fetchPending().size)
        assertNotNull(db.sessionDao().getByServerId(10L))
    }

    @Test
    fun signedInWithUnresolvedAttachedProtocolQueuesOutboxWithoutAnyNetworkCall() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.protocolDao().upsert(protocol("proto-unsynced", serverId = null))

        val result = repository.createSession(instanceId, "Blocked Session", enabled = false, protocolClientIds = listOf("proto-unsynced"))

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals("createSession", pending[0].operationType)
        assertNull(db.sessionDao().observeAll().first().first().serverId)
    }

    @Test
    fun signedInWithAllProtocolsResolvedCreatesOnServerWithResolvedProtocolServerIds() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.protocolDao().upsert(protocol("proto-synced", serverId = 5L))
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 20, "name": "Ready Session", "enabled": false, "protocols": [5], "status": "draft"}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createSession(instanceId, "Ready Session", enabled = false, protocolClientIds = listOf("proto-synced"))

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        assertEquals(0, db.outboxDao().fetchPending().size)
        val request = server.takeRequest()
        assertTrue(request.body.readUtf8().contains("\"protocols\":[5]"))
    }

    @Test
    fun deleteSessionLocalOnlyRemovesRowAndCancelsPendingOutboxWithNoNetworkCall() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.sessionDao().upsert(SessionEntity(clientId = "client-x", serverId = null, name = "Local", isLocallyAuthored = true, createdAt = 0L))

        val result = repository.deleteSession(instanceId, "client-x")

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        assertNull(db.sessionDao().getByClientId("client-x"))
    }

    @Test
    fun deleteSessionSyncedCallsServerThenRemovesRow() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.sessionDao().upsert(SessionEntity(clientId = "client-y", serverId = 30L, name = "Synced", isLocallyAuthored = false, createdAt = 0L))
        server.enqueue(MockResponse().setResponseCode(204))

        val result = repository.deleteSession(instanceId, "client-y")

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        assertNull(db.sessionDao().getByClientId("client-y"))
    }

    @Test
    fun refreshingAnnotationsLinksOlderBookingsAndKeepsExistingLinks() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.sessionDao().upsert(SessionEntity(clientId = "session", serverId = 8L, name = "Rab10", isLocallyAuthored = false, createdAt = 0L))
        db.protocolDao().upsert(protocol("protocol", 42L))
        db.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = "section", serverId = 91L, protocolClientId = "protocol"))
        db.protocolStepDao().upsert(ProtocolStepEntity(clientId = "step", serverId = 911L, sectionClientId = "section", stepDescription = "Run"))
        db.stepAnnotationDao().upsert(
            StepAnnotationEntity(
                clientId = "linked", serverId = 62L, sessionClientId = "session", stepClientId = "step",
                annotationText = "Instrument booking: Exploris 480", annotationType = "booking", createdAt = 1L, instrumentUsageServerId = 71L
            )
        )
        val served = java.util.Collections.synchronizedList(mutableListOf<String>())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path.also { served += it.orEmpty() }) {
                "/step-annotations/?session=8" -> MockResponse().setBody(
                    """{"count": 2, "results": [
                        {"id": 61, "session": 8, "step": 911, "annotation_type": "booking", "annotation_text": "Instrument booking: Retired Q Exactive"},
                        {"id": 62, "session": 8, "step": 911, "annotation_type": "booking", "annotation_text": "Instrument booking: Exploris 480"}
                    ]}"""
                )
                "/instrument-usage-step-annotations/?step_annotation=61" -> MockResponse().setBody(
                    """{"count": 1, "results": [{"id": 5, "step_annotation": 61, "instrument_usage": 70}]}"""
                )
                "/instruments/4/" -> MockResponse().setBody(
                    """{"id": 4, "instrument_name": "Retired Q Exactive", "enabled": true, "accepts_bookings": true}"""
                )
                "/instrument-usage/70/" -> MockResponse().setBody(
                    """{"id": 70, "instrument": 4, "time_started": "2026-12-20T09:00:00Z", "time_ended": "2026-12-20T11:00:00Z", "description": "LC-MS run"}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        repository.refetchStepAnnotations(instanceId, "session", 8L)

        val annotations = db.stepAnnotationDao().allSyncedForSession("session").associateBy { it.serverId }
        assertEquals(served.toString(), 70L, annotations.getValue(61L).instrumentUsageServerId)
        assertEquals(71L, annotations.getValue(62L).instrumentUsageServerId)
        assertEquals(4L, db.bookingDao().getByServerId(70L)?.instrumentServerId)
        assertEquals("Retired Q Exactive", db.instrumentDao().getByServerId(4L)?.name)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun aBookingWithNoServerLinkStaysUnlinkedAndTheRefreshStillSucceeds() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.sessionDao().upsert(SessionEntity(clientId = "session", serverId = 8L, name = "Rab10", isLocallyAuthored = false, createdAt = 0L))
        db.protocolDao().upsert(protocol("protocol", 42L))
        db.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = "section", serverId = 91L, protocolClientId = "protocol"))
        db.protocolStepDao().upsert(ProtocolStepEntity(clientId = "step", serverId = 911L, sectionClientId = "section", stepDescription = "Run"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/step-annotations/?session=8" -> MockResponse().setBody(
                    """{"count": 2, "results": [
                        {"id": 61, "session": 8, "step": 911, "annotation_type": "booking", "annotation_text": "Instrument booking: Retired Q Exactive"},
                        {"id": 63, "session": 8, "step": 911, "annotation_type": "booking", "annotation_text": "Instrument booking: Orbitrap"}
                    ]}"""
                )
                "/instrument-usage-step-annotations/?step_annotation=61" -> MockResponse().setBody("""{"count": 0, "results": []}""")
                else -> MockResponse().setResponseCode(500)
            }
        }

        repository.refetchStepAnnotations(instanceId, "session", 8L)

        val annotations = db.stepAnnotationDao().allSyncedForSession("session")
        assertEquals(2, annotations.size)
        assertTrue(annotations.all { it.instrumentUsageServerId == null })
    }
}
