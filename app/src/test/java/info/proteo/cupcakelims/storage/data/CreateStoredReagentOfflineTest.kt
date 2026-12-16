package info.proteo.cupcakelims.storage.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateStoredReagentOfflineTest {

    private class Harness(token: String?) {
        val saved = mutableListOf<StoredReagentEntity>()
        val apiClientProvider = mockk<ApiClientProvider>(relaxed = true)
        val outboxRepository = mockk<OutboxRepository>(relaxed = true)
        val repository: ReagentRepository

        init {
            val dao = mockk<StoredReagentDao>(relaxed = true)
            coEvery { dao.upsert(any()) } answers { saved.add(firstArg()) }
            val db = mockk<CupcakeDatabase> { every { storedReagentDao() } returns dao }
            val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }
            val instances = mockk<KnownInstanceStore> {
                every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
            }
            val tokens = mockk<SecureTokenStore> { every { deviceToken(any()) } returns token }
            repository = ReagentRepository(
                apiClientProvider = apiClientProvider,
                databaseProvider = provider,
                secureTokenStore = tokens,
                knownInstanceStore = instances,
                outboxRepository = outboxRepository,
                storageLocationRepository = mockk(relaxed = true),
                metadataTableCacheStore = mockk<MetadataTableCacheStore>(relaxed = true)
            )
        }

        suspend fun create(instanceId: String?): Result<Unit> = repository.createStoredReagent(
            instanceId = instanceId,
            locationServerId = 900000001L,
            name = "Imidazole",
            unit = "g",
            quantity = 250.0,
            molecularWeight = null,
            notes = null,
            barcode = null,
            shareable = false,
            expirationDate = null,
            lowStockThreshold = null,
            notifyOnLowStock = false
        )
    }

    @Test
    fun `tutorial notebook saves the stored reagent locally without contacting a server`() = runTest {
        val h = Harness(token = null)

        val result = h.create(TutorialNotebook.STORAGE_KEY)

        assertTrue(result.isSuccess)
        val row = h.saved.single()
        assertEquals("Imidazole", row.reagentName)
        assertEquals(900000001L, row.storageLocationServerId)
        assertEquals(250.0, row.currentQuantity!!, 0.0)
        assertNull(row.reagentServerId)
        verify(exactly = 0) { h.apiClientProvider.reagentApi(any()) }
        coVerify(exactly = 0) { h.outboxRepository.enqueue(any(), any(), any(), any()) }
    }

    @Test
    fun `signed out lab account reports an error instead of saving a reagent that can never sync`() = runTest {
        val h = Harness(token = null)

        val result = h.create("inst-1")

        assertTrue(result.exceptionOrNull() is ApiError.Transport)
        assertTrue(h.saved.isEmpty())
        coVerify(exactly = 0) { h.outboxRepository.enqueue(any(), any(), any(), any()) }
    }
}
