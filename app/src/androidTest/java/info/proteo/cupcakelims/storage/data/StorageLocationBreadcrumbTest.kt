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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StorageLocationBreadcrumbTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: StorageLocationRepository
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
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        repository = StorageLocationRepository(
            ApiClientProvider(OkHttpClient(), json), databaseProvider, secureTokenStore, knownInstanceStore,
            OutboxRepository(databaseProvider)
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private suspend fun seed(vararg entities: StorageLocationEntity) {
        entities.forEach { db.storageLocationDao().upsert(it) }
    }

    @Test
    fun joinsTheWholeAncestorChainRootFirst() = runTest {
        seed(
            StorageLocationEntity(serverId = 1L, name = "Lab A Freezer", parentId = null),
            StorageLocationEntity(serverId = 2L, name = "Shelf 2", parentId = 1L),
            StorageLocationEntity(serverId = 3L, name = "Box 7", parentId = 2L)
        )

        assertEquals("Lab A Freezer › Shelf 2 › Box 7", repository.breadcrumb(instanceId, 3L))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aRootLocationIsJustItsOwnName() = runTest {
        seed(StorageLocationEntity(serverId = 1L, name = "Lab A Freezer", parentId = null))
        assertEquals("Lab A Freezer", repository.breadcrumb(instanceId, 1L))
    }

    @Test
    fun nullServerIdYieldsNoBreadcrumb() = runTest {
        assertNull(repository.breadcrumb(instanceId, null))
    }

    @Test
    fun fetchesAndCachesLinksMissingFromTheLocalCache() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":9,"object_name":"Box 9","object_type":"box","stored_at":8}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":8,"object_name":"Cold Room","object_type":"room","stored_at":null}"""
            )
        )

        assertEquals("Cold Room › Box 9", repository.breadcrumb(instanceId, 9L))
        assertEquals(2, server.requestCount)

        assertEquals("Box 9", db.storageLocationDao().getByServerId(9L)?.name)
        assertEquals("Cold Room", db.storageLocationDao().getByServerId(8L)?.name)

        assertEquals("Cold Room › Box 9", repository.breadcrumb(instanceId, 9L))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun stopsAtTheDeepestResolvableAncestorWhenAParentCannotBeFetched() = runTest {
        seed(StorageLocationEntity(serverId = 5L, name = "Orphan Box", parentId = 99L))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Not found."}"""))

        assertEquals("Orphan Box", repository.breadcrumb(instanceId, 5L))
    }

    @Test
    fun aParentCycleTerminatesInsteadOfHanging() = runTest {
        seed(
            StorageLocationEntity(serverId = 1L, name = "A", parentId = 2L),
            StorageLocationEntity(serverId = 2L, name = "B", parentId = 1L)
        )

        assertEquals("B › A", repository.breadcrumb(instanceId, 1L))
    }

    @Test
    fun aSelfReferentialParentTerminates() = runTest {
        seed(StorageLocationEntity(serverId = 7L, name = "Loop", parentId = 7L))
        assertEquals("Loop", repository.breadcrumb(instanceId, 7L))
    }
}
