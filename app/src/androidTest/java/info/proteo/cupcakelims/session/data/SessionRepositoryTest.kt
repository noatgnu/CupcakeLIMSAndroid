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
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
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
}
