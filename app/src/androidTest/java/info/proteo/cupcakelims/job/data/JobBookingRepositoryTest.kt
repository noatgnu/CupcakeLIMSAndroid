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
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import io.mockk.every
import io.mockk.mockk
import java.util.Collections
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobBookingRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: JobBookingRepository
    private val knownInstanceStore = mockk<KnownInstanceStore>()
    private val secureTokenStore = mockk<SecureTokenStore>()
    private val instanceId = "test-instance"
    private val requests = Collections.synchronizedList(mutableListOf<RecordedRequest>())

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CupcakeDatabase::class.java)
            .allowMainThreadQueries().build()
        val databaseProvider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }
        every { knownInstanceStore.instances } returns flowOf(
            listOf(KnownInstance(id = instanceId, label = "Test", baseUrl = server.url("/").toString()))
        )
        every { secureTokenStore.deviceToken(instanceId) } returns "token"
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; namingStrategy = JsonNamingStrategy.SnakeCase }
        repository = JobBookingRepository(ApiClientProvider(OkHttpClient(), json), databaseProvider, secureTokenStore, knownInstanceStore)
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun respond(handler: (RecordedRequest) -> MockResponse?) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return handler(request) ?: MockResponse().setResponseCode(500)
            }
        }
    }

    private fun ok(body: String) = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun refreshKeepsBookingsOnlyAndLinksUnlinkedOnesToTheirUsageAndInstrument() = runTest {
        db.jobDao().upsert(JobEntity(clientId = "job-1", serverId = 12L, createdAt = 1, updatedAt = 1))
        db.jobBookingDao().upsert(JobBookingEntity("kept", 82L, "job-1", "Instrument booking for Exploris", 1, 71L))
        db.jobBookingDao().upsert(JobBookingEntity("gone", 99L, "job-1", "Deleted on server", 2, null))
        respond { request ->
            val path = request.path.orEmpty()
            when {
                path.startsWith("/instrument-job-annotations/") -> ok(
                    """{"count":3,"next":null,"previous":null,"results":[
                    {"id":81,"instrument_job":12,"annotation_text":"Instrument booking for Retired Q Exactive","annotation_type":"booking","order":0},
                    {"id":82,"instrument_job":12,"annotation_text":"Instrument booking for Exploris","annotation_type":"booking","order":1},
                    {"id":83,"instrument_job":12,"annotation_text":"A plain note","annotation_type":"text","order":2}]}"""
                )
                path.startsWith("/instrument-usage-job-annotations/?instrument_job_annotation=81") -> ok(
                    """{"count":1,"next":null,"previous":null,"results":[{"id":9,"instrument_job_annotation":81,"instrument_usage":70}]}"""
                )
                path == "/instrument-usage/70/" -> ok(
                    """{"id":70,"instrument":4,"time_started":"2026-12-20T09:00:00Z","time_ended":null,"description":"LC-MS run","approved":true}"""
                )
                path == "/instruments/4/" -> ok("""{"id":4,"instrument_name":"Retired Q Exactive"}""")
                else -> null
            }
        }

        assertTrue(repository.refresh(instanceId, "job-1").isSuccess)

        val rows = db.jobBookingDao().forJob("job-1").associateBy { it.serverId }
        assertEquals(setOf(81L, 82L), rows.keys)
        assertEquals(70L, rows[81L]?.instrumentUsageServerId)
        assertEquals(71L, rows[82L]?.instrumentUsageServerId)
        assertEquals("kept", rows[82L]?.clientId)
        assertEquals(4L, db.bookingDao().getByServerId(70L)?.instrumentServerId)
        assertEquals("Retired Q Exactive", db.instrumentDao().getByServerId(4L)?.name)
        assertTrue(requests.none { it.path.orEmpty().contains("instrument_job_annotation=82") })
    }

    @Test
    fun bookingSetsTheJobInstrumentAndCachesTheLinkedBooking() = runTest {
        db.jobDao().upsert(JobEntity(clientId = "job-1", serverId = 12L, createdAt = 1, updatedAt = 1))
        db.instrumentDao().upsert(InstrumentEntity(serverId = 4L, name = "Exploris 480"))
        respond { request ->
            val path = request.path.orEmpty()
            when {
                request.method == "PATCH" && path == "/instrument-jobs/12/" -> ok("""{"id":12,"job_type":"analysis","status":"draft","instrument":4}""")
                request.method == "POST" && path == "/instrument-usage/" -> ok(
                    """{"id":70,"instrument":4,"time_started":"2026-12-20T09:00:00Z","time_ended":"2026-12-20T11:00:00Z","description":"LC-MS run"}"""
                )
                request.method == "POST" && path == "/instrument-job-annotations/" -> ok(
                    """{"id":81,"instrument_job":12,"annotation_text":"Instrument booking for Exploris 480","annotation_type":"booking","order":0}"""
                )
                request.method == "POST" && path == "/instrument-usage-job-annotations/" -> ok(
                    """{"id":9,"instrument_job_annotation":81,"instrument_usage":70}"""
                )
                else -> null
            }
        }

        val result = repository.book(instanceId, "job-1", 4L, "Exploris 480", "2026-12-20T09:00:00Z", "2026-12-20T11:00:00Z", "LC-MS run")

        assertTrue(result.isSuccess)
        assertEquals(4L, db.jobDao().getByClientId("job-1")?.instrumentServerId)
        val booking = db.jobBookingDao().forJob("job-1").single()
        assertEquals(81L, booking.serverId)
        assertEquals(70L, booking.instrumentUsageServerId)
        assertEquals(4L, db.bookingDao().getByServerId(70L)?.instrumentServerId)
        val link = requests.single { it.path == "/instrument-usage-job-annotations/" }.body.readUtf8()
        assertTrue(link.contains("\"instrument_job_annotation\":81") && link.contains("\"instrument_usage\":70"))
        val note = requests.single { it.path == "/instrument-job-annotations/" }.body.readUtf8()
        assertTrue(note.contains("\"annotation_type\":\"booking\""))
        assertTrue(requests.none { it.path == "/instruments/4/" })
    }

    @Test
    fun bookingAnUnsyncedJobFailsWithoutCallingTheServer() = runTest {
        db.jobDao().upsert(JobEntity(clientId = "job-1", createdAt = 1, updatedAt = 1))
        respond { null }

        val result = repository.book(instanceId, "job-1", 4L, "Exploris 480", "2026-12-20T09:00:00Z", null, "Run")

        assertTrue(result.isFailure)
        assertEquals(0, requests.size)
        assertNull(db.jobDao().getByClientId("job-1")?.instrumentServerId)
    }
}
