package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataDao
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableDao
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDao
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDto
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionRepository
import info.proteo.cupcakelims.metadata.data.MetadataApi
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OfflinePhase1Test {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `metadata table cache applies local column addition and value update and remaps outbox payload`() = runTest {
        val tables = mutableMapOf<String, CachedMetadataTableEntity>()
        val tableDao = mockk<CachedMetadataTableDao>()
        coEvery { tableDao.upsert(any()) } answers {
            val entity = firstArg<CachedMetadataTableEntity>()
            tables[entity.cacheKey] = entity
        }
        coEvery { tableDao.getByKey(any()) } answers { tables[firstArg()] }
        coEvery { tableDao.getAll() } answers { tables.values.toList() }

        val outboxEntries = mutableListOf<OutboxEntity>()
        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers { outboxEntries.add(firstArg()) }
        coEvery { outboxDao.fetchPending() } answers { outboxEntries.sortedBy { it.sequence } }
        coEvery { outboxDao.updatePayload(any(), any()) } answers {
            val id = firstArg<String>()
            val newPayload = secondArg<String>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) outboxEntries[idx] = outboxEntries[idx].copy(payloadJson = newPayload)
        }

        val db = mockk<CupcakeDatabase> {
            every { cachedMetadataTableDao() } returns tableDao
            every { outboxDao() } returns outboxDao
        }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        val cacheStore = MetadataTableCacheStore(provider)
        val outboxRepo = OutboxRepository(provider)
        val cacheKey = MetadataTableCacheStore.tableKey(12L)

        cacheStore.saveTable(null, cacheKey, MetadataTableDto(id = 12L, name = "Job Table", canEdit = true))
        val localColumn = cacheStore.applyLocalAddColumn(
            instanceId = null,
            cacheKey = cacheKey,
            tableId = 12L,
            name = "characteristics[organism]",
            type = "characteristics",
            value = "Homo sapiens",
            ontologyType = "species"
        )
        assertTrue(localColumn.id < 0)

        cacheStore.applyLocalColumnValueUpdate(null, cacheKey, localColumn.id, "Mus musculus")
        assertEquals("Mus musculus", cacheStore.currentLocalColumnValue(null, cacheKey, localColumn.id))

        val updatePayload = QueuedMetadataValueUpdatePayload(
            scope = MetadataTableCacheStore.SCOPE_TABLE,
            ownerServerId = 12L,
            columnId = localColumn.id,
            value = "Mus musculus"
        )
        outboxRepo.enqueue(
            null,
            OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE,
            "client-col",
            json.encodeToString(updatePayload)
        )

        outboxRepo.remapMetadataColumnId(null, localColumn.id, 700L)
        val updatedRaw = outboxEntries.first().payloadJson
        assertNotNull(updatedRaw)
        val decoded = json.decodeFromString<QueuedMetadataValueUpdatePayload>(updatedRaw!!)
        assertEquals(700L, decoded.columnId)

        cacheStore.replaceLocalColumn(
            null,
            cacheKey,
            localColumn.id,
            MetadataColumnDto(id = 700L, name = "characteristics[organism]", type = "characteristics", value = "Mus musculus")
        )
        val loaded = cacheStore.loadTable(null, cacheKey)
        assertEquals(listOf(700L), loaded?.columns?.map { it.id })
    }

    @Test
    fun `favourites repository caches online results falls back offline and queues offline create`() = runTest {
        val rows = mutableMapOf<String, FavouriteMetadataOptionEntity>()
        val favDao = mockk<FavouriteMetadataOptionDao>()
        coEvery { favDao.getAll() } answers { rows.values.toList() }
        coEvery { favDao.getByClientId(any()) } answers { rows[firstArg()] }
        coEvery { favDao.getByServerId(any()) } answers { rows.values.firstOrNull { it.serverId == firstArg() } }
        coEvery { favDao.upsert(any()) } answers {
            val entity = firstArg<FavouriteMetadataOptionEntity>()
            rows[entity.clientId] = entity
        }
        coEvery { favDao.deleteByClientId(any()) } answers { rows.remove(firstArg()); Unit }
        coEvery { favDao.deleteByServerId(any()) } answers {
            val sid = firstArg<Long>()
            rows.entries.removeAll { it.value.serverId == sid }
            Unit
        }

        val metadataDao = mockk<InstanceMetadataDao>()
        coEvery { metadataDao.get() } returns InstanceMetadataEntity(currentUserId = 1L)

        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } returns 0L

        val db = mockk<CupcakeDatabase> {
            every { favouriteMetadataOptionDao() } returns favDao
            every { instanceMetadataDao() } returns metadataDao
            every { outboxDao() } returns outboxDao
        }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        val metadataApi = mockk<MetadataApi>()
        var offline = false
        coEvery {
            metadataApi.listFavouriteMetadataOptions(any(), any(), any(), any(), any(), any())
        } answers {
            if (offline) throw IOException("offline")
            PaginatedResponse(
                count = 1,
                next = null,
                previous = null,
                results = listOf(
                    FavouriteMetadataOptionDto(
                        id = 50L,
                        name = "organism",
                        type = "characteristics",
                        value = "Homo sapiens",
                        displayValue = "Human",
                        isGlobal = false
                    )
                )
            )
        }
        coEvery { metadataApi.createFavouriteMetadataOption(any(), any()) } answers {
            if (offline) throw IOException("offline")
            FavouriteMetadataOptionDto(
                id = 51L,
                name = "organism",
                type = "characteristics",
                value = "Mus musculus",
                displayValue = "Mouse",
                isGlobal = false
            )
        }

        val apiProvider = mockk<ApiClientProvider> { every { metadataApi(any()) } returns metadataApi }
        val tokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" }
        val instanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
        }
        val outboxRepo = OutboxRepository(provider)
        val repo = FavouriteMetadataOptionRepository(apiProvider, tokenStore, instanceStore, provider, outboxRepo)

        val onlineList = repo.fetchPersonalFavourites("inst-1", "organism").getOrThrow()
        assertEquals(1, onlineList.size)
        assertEquals("Human", onlineList.first().displayValue)

        offline = true
        val offlineList = repo.fetchPersonalFavourites("inst-1", "organism").getOrThrow()
        assertEquals(1, offlineList.size)
        assertEquals(50L, offlineList.first().id)

        val createdOffline = repo.createFavourite(
            instanceId = "inst-1",
            name = "organism",
            type = "characteristics",
            value = "Mus musculus",
            displayValue = "Mouse",
            labGroupId = null,
            isGlobal = false
        ).getOrThrow()
        assertTrue(createdOffline.id < 0)
        coVerify {
            outboxDao.insert(match { it.operationType == OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION.wireValue })
        }

        val afterOfflineCreate = repo.fetchPersonalFavourites("inst-1", "organism").getOrThrow()
        assertEquals(2, afterOfflineCreate.size)
    }
}
