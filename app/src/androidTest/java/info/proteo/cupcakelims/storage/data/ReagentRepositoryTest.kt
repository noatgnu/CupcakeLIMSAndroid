package info.proteo.cupcakelims.storage.data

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
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
class ReagentRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: ReagentRepository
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

        repository = ReagentRepository(
            apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore, outboxRepository,
            StorageLocationRepository(apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore, outboxRepository),
            mockk(relaxed = true)
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun createStoredReagentReusesExistingReagentWhenExactNameAndUnitMatchIsFound() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.storageLocationDao().upsert(StorageLocationEntity(serverId = 1L, name = "Shelf"))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"count": 1, "next": null, "previous": null, "results": [{"id": 5, "name": "Ethanol", "unit": "mL"}]}""")
                .setHeader("Content-Type", "application/json")
        )
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 100, "reagent": 5, "storage_object": 1, "quantity": 10.0, "current_quantity": 10.0}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createStoredReagent(
            instanceId, locationServerId = 1L, name = "Ethanol", unit = "mL", quantity = 10.0,
            molecularWeight = null, notes = null, barcode = null, shareable = true,
            expirationDate = null, lowStockThreshold = null, notifyOnLowStock = false
        )

        assertTrue(result.isSuccess)
        assertEquals(2, server.requestCount)
        val findRequest = server.takeRequest()
        assertEquals("/reagents/?name=Ethanol&unit=mL", findRequest.path)
        val stored = db.storedReagentDao().getByServerId(100L)
        assertEquals(5L, stored?.reagentServerId)
    }

    @Test
    fun createStoredReagentCreatesNewReagentWhenNoExactMatchIsFound() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.storageLocationDao().upsert(StorageLocationEntity(serverId = 1L, name = "Shelf"))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"count": 0, "next": null, "previous": null, "results": []}""")
                .setHeader("Content-Type", "application/json")
        )
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 6, "name": "Methanol", "unit": "mL"}""")
                .setHeader("Content-Type", "application/json")
        )
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 101, "reagent": 6, "storage_object": 1, "quantity": 5.0, "current_quantity": 5.0}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createStoredReagent(
            instanceId, locationServerId = 1L, name = "Methanol", unit = "mL", quantity = 5.0,
            molecularWeight = null, notes = null, barcode = null, shareable = true,
            expirationDate = null, lowStockThreshold = null, notifyOnLowStock = false
        )

        assertTrue(result.isSuccess)
        assertEquals(3, server.requestCount)
        server.takeRequest()
        val createReagentRequest = server.takeRequest()
        assertEquals("/reagents/", createReagentRequest.path)
        val stored = db.storedReagentDao().getByServerId(101L)
        assertEquals(6L, stored?.reagentServerId)
    }

    private suspend fun seedStoredReagent(clientId: String, serverId: Long?, currentQuantity: Double) {
        db.storageLocationDao().upsert(StorageLocationEntity(serverId = 1L, name = "Shelf"))
        db.storedReagentDao().upsert(
            StoredReagentEntity(
                clientId = clientId,
                serverId = serverId,
                storageLocationServerId = 1L,
                reagentName = "Ethanol",
                reagentUnit = "mL",
                quantity = 10.0,
                currentQuantity = currentQuantity,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    @Test
    fun recordActionAddIncrementsCurrentQuantity() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedStoredReagent("client-1", serverId = 50L, currentQuantity = 10.0)
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 200, "reagent": 50, "action_type": "add", "quantity": 3.0}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.recordAction(instanceId, "client-1", actionType = "add", quantity = 3.0, notes = null)

        assertTrue(result.isSuccess)
        assertEquals(13.0, db.storedReagentDao().getByClientId("client-1")?.currentQuantity)
    }

    @Test
    fun recordActionRemoveDecrementsCurrentQuantity() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedStoredReagent("client-2", serverId = 51L, currentQuantity = 10.0)
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 201, "reagent": 51, "action_type": "remove", "quantity": 4.0}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.recordAction(instanceId, "client-2", actionType = "remove", quantity = 4.0, notes = null)

        assertTrue(result.isSuccess)
        assertEquals(6.0, db.storedReagentDao().getByClientId("client-2")?.currentQuantity)
    }

    @Test
    fun recordActionOnUnsyncedStoredReagentQueuesOutboxWithoutAnyNetworkCall() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedStoredReagent("client-3", serverId = null, currentQuantity = 10.0)

        val result = repository.recordAction(instanceId, "client-3", actionType = "add", quantity = 2.0, notes = null)

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals("createReagentAction", pending[0].operationType)
        assertEquals(12.0, db.storedReagentDao().getByClientId("client-3")?.currentQuantity)
    }

    @Test
    fun recordActionTransportFailureQueuesOutboxButKeepsOptimisticQuantityUpdate() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedStoredReagent("client-4", serverId = 52L, currentQuantity = 10.0)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = repository.recordAction(instanceId, "client-4", actionType = "add", quantity = 5.0, notes = null)

        assertTrue(result.isSuccess)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals(15.0, db.storedReagentDao().getByClientId("client-4")?.currentQuantity)
    }

    private fun jsonResponse(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setBody(body).setHeader("Content-Type", "application/json")

    @Test
    fun refetchFlagsDeletedStoredReagentsAndFollowsOnesMovedToAnotherCachedLocation() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.storageLocationDao().upsert(StorageLocationEntity(serverId = 1L, name = "Shelf"))
        db.storageLocationDao().upsert(StorageLocationEntity(serverId = 2L, name = "Freezer"))
        fun stock(clientId: String, serverId: Long) = StoredReagentEntity(
            clientId = clientId, serverId = serverId, storageLocationServerId = 1L,
            reagentName = "Trypsin Gold", reagentUnit = "ug", quantity = 100.0, createdAt = 1L
        )
        db.storedReagentDao().upsert(stock("deleted", 55L))
        db.storedReagentDao().upsert(stock("moved", 56L))
        db.storedReagentDao().upsert(stock("moved-away", 57L))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/stored-reagents/55/") -> jsonResponse("""{"detail": "Not found."}""", 404)
                    path.startsWith("/stored-reagents/56/") -> jsonResponse(
                        """{"id": 56, "reagent_name": "Trypsin Gold", "reagent_unit": "ug", "storage_object": 2, "quantity": 100.0}"""
                    )
                    path.startsWith("/stored-reagents/57/") -> jsonResponse(
                        """{"id": 57, "reagent_name": "Trypsin Gold", "reagent_unit": "ug", "storage_object": 99, "quantity": 100.0}"""
                    )
                    path.startsWith("/stored-reagents/") -> jsonResponse("""{"count": 0, "next": null, "previous": null, "results": []}""")
                    else -> jsonResponse("{}", 500)
                }
            }
        }

        repository.refetchStoredReagents(instanceId, 1L)

        val deleted = db.storedReagentDao().getByServerId(55L)
        assertNotNull(deleted?.missingSince)
        assertEquals("Trypsin Gold", deleted?.reagentName)
        val moved = db.storedReagentDao().getByServerId(56L)
        assertNull(moved?.missingSince)
        assertEquals(2L, moved?.storageLocationServerId)
        assertNull(db.storedReagentDao().getByServerId(57L))
        assertTrue(db.storedReagentDao().observeAvailableForLocation(1L).first().isEmpty())
    }
}
