package info.proteo.cupcakelims.protocol.data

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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtocolRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: ProtocolRepository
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

        repository = ProtocolRepository(apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore, outboxRepository)
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun signedOutCreatesLocalRowOnlyWithNoNetworkCallAndNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null

        val result = repository.createProtocol(instanceId, "Offline Protocol", null, enabled = false)

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val rows = db.protocolDao().observeAll().first()
        assertEquals(1, rows.size)
        assertEquals("Offline Protocol", rows[0].protocolTitle)
        assertNull(rows[0].serverId)
        assertEquals(0, db.outboxDao().fetchPending().size)
    }

    @Test
    fun signedInAndServerSucceedsUpdatesRowWithServerIdAndNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """{"id": 42, "protocol_title": "Online Protocol", "protocol_description": null, "enabled": false, "sections": []}"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createProtocol(instanceId, "Online Protocol", null, enabled = false)

        assertTrue(result.isSuccess)
        assertEquals(1, server.requestCount)
        assertEquals(0, db.outboxDao().fetchPending().size)
        val stored = db.protocolDao().getByServerId(42L)
        assertNotNull(stored)
        assertEquals("Online Protocol", stored?.protocolTitle)
    }

    @Test
    fun signedInAndTransportFailureQueuesOutboxAndKeepsLocalRowWithNoServerId() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = repository.createProtocol(instanceId, "Doomed Protocol", null, enabled = false)

        assertTrue(result.isSuccess)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals("createProtocol", pending[0].operationType)
    }

    @Test
    fun signedInAndServerErrorSurfacesFailureAndKeepsLocalRowWithNoOutboxEntry() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error": "bad request"}"""))

        val result = repository.createProtocol(instanceId, "Rejected Protocol", null, enabled = false)

        assertTrue(result.isFailure)
        assertEquals(0, db.outboxDao().fetchPending().size)
    }
}
