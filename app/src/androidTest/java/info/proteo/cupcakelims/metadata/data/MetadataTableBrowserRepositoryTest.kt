package info.proteo.cupcakelims.metadata.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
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
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetadataTableBrowserRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: MetadataTableBrowserRepository
    private val instanceId = "test-instance"

    private val request = UpdateMetadataTableRequest(
        name = "HEp-3 plate",
        description = null,
        sampleCount = 4,
        sampleCountConfirmed = null,
        labGroup = null,
        isPublished = false,
        isLocked = false
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val knownInstanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance(id = instanceId, label = "Test", baseUrl = server.url("/").toString())))
        }
        val secureTokenStore = mockk<SecureTokenStore> { every { deviceToken(instanceId) } returns "token" }
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; namingStrategy = JsonNamingStrategy.SnakeCase }
        repository = MetadataTableBrowserRepository(ApiClientProvider(OkHttpClient(), json), secureTokenStore, knownInstanceStore)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun aSampleCountReductionAsksForConfirmationWithThePlainMessage() = runTest {
        server.enqueue(
            json(
                400,
                """{"sample_count":["Reducing sample count from 6 to 4 will remove data. Set sample_count_confirmed=true to proceed."],"sample_count_confirmation_details":{"current_sample_count":"6","new_sample_count":"4","requires_confirmation":"True"}}"""
            )
        )

        val outcome = repository.update(instanceId, 5, request).getOrThrow()

        assertEquals(
            MetadataTableUpdateOutcome.NeedsSampleCountConfirmation("Reducing the sample count from 6 to 4 removes the values in samples 5 to 6."),
            outcome
        )
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("\"is_published\":false") && body.contains("\"is_locked\":false") && !body.contains("sample_count_confirmed"))
    }

    @Test
    fun aConfirmedSaveSendsTheConfirmationAndOtherErrorsStayErrors() = runTest {
        server.enqueue(json(200, """{"id":5,"name":"HEp-3 plate","sample_count":4,"can_edit":true}"""))
        server.enqueue(json(400, """{"name":["This field may not be blank."]}"""))

        val saved = repository.update(instanceId, 5, request.copy(sampleCountConfirmed = true)).getOrThrow()
        val failed = repository.update(instanceId, 5, request.copy(name = ""))

        assertEquals(MetadataTableUpdateOutcome.Saved, saved)
        val confirmed = server.takeRequest()
        assertEquals("PATCH", confirmed.method)
        assertEquals("/metadata-tables/5/", confirmed.path)
        assertTrue(confirmed.body.readUtf8().contains("\"sample_count_confirmed\":true"))
        assertTrue(failed.exceptionOrNull() is ApiError.Http)
    }

    @Test
    fun searchSendsTheFiltersAndReadsTheListFields() = runTest {
        server.enqueue(
            json(
                200,
                """{"count":1,"next":null,"previous":null,"results":[{"id":72,"name":"Probe table","sample_count":3,"owner_username":"testuser","is_locked":true,"is_published":false,"column_count":4,"sample_range":"1-3","can_edit":true,"columns":[],"sample_pools":[]}]}"""
            )
        )

        val page = repository.search(instanceId, MetadataTableSearchFilters(search = "Probe", showShared = true), 25, 0).getOrThrow()

        assertEquals(1, page.count)
        val row = page.results.single()
        assertEquals("1-3", row.sampleRange)
        assertEquals(4, row.columnCount)
        assertTrue(row.isLocked)
        val path = server.takeRequest().path!!
        assertTrue(path, path.startsWith("/metadata-tables/?") && path.contains("search=Probe") && path.contains("show_shared=true"))
    }
}
