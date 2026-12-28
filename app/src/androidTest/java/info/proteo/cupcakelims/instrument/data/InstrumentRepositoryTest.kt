package info.proteo.cupcakelims.instrument.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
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
class InstrumentRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: InstrumentRepository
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

        repository = InstrumentRepository(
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
    fun signedOutCreateInstrumentFailsWithNoOfflineFallback() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null

        val result = repository.createInstrument(instanceId, "New Instrument", null, enabled = true, acceptsBookings = true, allowOverlappingBookings = false)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ApiError.Transport)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun signedInCreateInstrumentSucceedsAndUpsertsEntity() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 1, "instrument_name": "Test Centrifuge", "enabled": true, "accepts_bookings": true}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createInstrument(instanceId, "Test Centrifuge", null, enabled = true, acceptsBookings = true, allowOverlappingBookings = false)

        assertTrue(result.isSuccess)
        assertEquals("Test Centrifuge", db.instrumentDao().getByServerId(1L)?.name)
    }

    private suspend fun seedInstrument(serverId: Long) {
        db.instrumentDao().upsert(InstrumentEntity(serverId = serverId, name = "Instrument $serverId"))
    }

    @Test
    fun signedOutCreateBookingCreatesLocalRowOnlyWithNoNetworkCall() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null
        seedInstrument(1L)

        val result = repository.createBooking(instanceId, instrumentServerId = 1L, timeStarted = 1_700_000_000_000L, timeEnded = null, description = "Offline booking", maintenance = false)

        assertTrue(result.isSuccess)
        assertEquals(0, server.requestCount)
        assertEquals(0, db.outboxDao().fetchPending().size)
    }

    @Test
    fun signedInCreateBookingSucceedsWithCorrectIso8601RoundTrip() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedInstrument(1L)
        val startedMillis = 1_700_000_000_000L
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 55, "instrument": 1, "time_started": "2023-11-14T22:13:20Z", "description": "Booked", "maintenance": false, "approved": false}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createBooking(instanceId, instrumentServerId = 1L, timeStarted = startedMillis, timeEnded = null, description = "Booked", maintenance = false)

        assertTrue(result.isSuccess)
        assertEquals(0, db.outboxDao().fetchPending().size)
        val request = server.takeRequest()
        val requestBody = request.body.readUtf8()
        assertTrue("expected formatted UTC timestamp in request, got: $requestBody", requestBody.contains("2023-11-14T22:13:20Z"))
        val stored = db.bookingDao().getByServerId(55L)
        assertNotNull(stored)
        assertEquals(startedMillis, stored?.timeStarted)
    }

    @Test
    fun signedInCreateBookingTransportFailureQueuesOutboxAndKeepsLocalRowWithNoServerId() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        seedInstrument(1L)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = repository.createBooking(instanceId, instrumentServerId = 1L, timeStarted = 1_700_000_000_000L, timeEnded = null, description = "Doomed booking", maintenance = false)

        assertTrue(result.isSuccess)
        val pending = db.outboxDao().fetchPending()
        assertEquals(1, pending.size)
        assertEquals("createBooking", pending[0].operationType)
        val rows = db.bookingDao().observeForInstrument(1L)
        assertNull(rows.first().first { it.description == "Doomed booking" }.serverId)
    }

    @Test
    fun fetchMaintenanceLogsParsesResultsFromPaginatedResponse() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """{"count": 1, "next": null, "previous": null, "results": [
                        {"id": 1, "instrument": 1, "maintenance_type": "routine", "status": "pending"}
                    ]}"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.fetchMaintenanceLogs(instanceId, 1L)

        assertTrue(result.isSuccess)
        val logs = result.getOrThrow()
        assertEquals(1, logs.size)
        assertEquals("pending", logs[0].status)
    }

    private fun jsonResponse(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setBody(body).setHeader("Content-Type", "application/json")

    @Test
    fun refetchFlagsOnlyInstrumentsWhoseOwnRequestReturns404AndKeepsTheirNames() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.instrumentDao().upsert(InstrumentEntity(serverId = 1L, name = "Listed Exploris"))
        db.instrumentDao().upsert(InstrumentEntity(serverId = 2L, name = "Retired Q Exactive"))
        db.instrumentDao().upsert(InstrumentEntity(serverId = 3L, name = "Booked Orbitrap"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/instruments/2/") -> jsonResponse("""{"detail": "Not found."}""", 404)
                    path.startsWith("/instruments/3/") -> jsonResponse("""{"id": 3, "instrument_name": "Booked Orbitrap (renamed)"}""")
                    path.startsWith("/instruments/") -> jsonResponse(
                        """{"count": 1, "next": null, "previous": null, "results": [{"id": 1, "instrument_name": "Listed Exploris"}]}"""
                    )
                    else -> jsonResponse("{}", 500)
                }
            }
        }

        repository.refetchAll(instanceId)

        assertNull(db.instrumentDao().getByServerId(1L)?.missingSince)
        val retired = db.instrumentDao().getByServerId(2L)
        assertNotNull(retired?.missingSince)
        assertEquals("Retired Q Exactive", retired?.name)
        val booked = db.instrumentDao().getByServerId(3L)
        assertNull(booked?.missingSince)
        assertEquals("Booked Orbitrap (renamed)", booked?.name)
        assertEquals(setOf(1L, 3L), db.instrumentDao().observeAvailable().first().map { it.serverId }.toSet())
    }

    @Test
    fun aFlaggedInstrumentBackInTheListIsAvailableAgain() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        db.instrumentDao().upsert(InstrumentEntity(serverId = 5L, name = "Astral", missingSince = 1_700_000_000_000L))
        server.enqueue(jsonResponse("""{"count": 1, "next": null, "previous": null, "results": [{"id": 5, "instrument_name": "Astral"}]}"""))

        repository.refetchAll(instanceId)

        assertNull(db.instrumentDao().getByServerId(5L)?.missingSince)
    }
}
