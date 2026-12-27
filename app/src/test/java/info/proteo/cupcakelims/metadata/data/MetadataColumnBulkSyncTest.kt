package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.PortableMetadataTableRecordV1
import info.proteo.cupcakelims.data.backup.PortablePendingOperationV1
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxDao
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.job.data.JobDao
import info.proteo.cupcakelims.job.data.JobRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.encoding.Base64

class MetadataColumnBulkSyncTest {

    private val json = Json { ignoreUnknownKeys = true }

    private data class Harness(
        val outboxEntries: MutableMap<String, OutboxEntity>,
        val tables: MutableMap<String, CachedMetadataTableEntity>,
        val outboxRepository: OutboxRepository,
        val cacheStore: MetadataTableCacheStore,
        val jobRepository: JobRepository,
        val metadataApi: MetadataApi
    )

    private fun buildHarness(signedIn: Boolean = true): Harness {
        val outboxEntries = linkedMapOf<String, OutboxEntity>()
        val tables = linkedMapOf<String, CachedMetadataTableEntity>()

        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.values.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers {
            val e = firstArg<OutboxEntity>()
            outboxEntries[e.id] = e
        }
        coEvery { outboxDao.fetchPending() } answers {
            outboxEntries.values
                .filter { it.status != "rejected" && it.status != "conflict" }
                .sortedBy { it.sequence }
        }
        coEvery { outboxDao.fetchAll() } answers { outboxEntries.values.sortedBy { it.sequence } }
        coEvery { outboxDao.fetchById(any()) } answers { outboxEntries[firstArg()] }
        coEvery { outboxDao.updatePayload(any(), any()) } answers {
            val id = firstArg<String>()
            val payload = secondArg<String>()
            outboxEntries[id]?.let { outboxEntries[id] = it.copy(payloadJson = payload) }
            Unit
        }
        coEvery { outboxDao.delete(any()) } answers {
            outboxEntries.remove(firstArg())
            Unit
        }
        coEvery { outboxDao.markConflict(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            outboxEntries[id]?.let { outboxEntries[id] = it.copy(status = "conflict", lastError = err) }
            Unit
        }
        coEvery { outboxDao.requeueConflict(any(), any()) } answers {
            val id = firstArg<String>()
            val payload = secondArg<String>()
            outboxEntries[id]?.let {
                outboxEntries[id] = it.copy(status = "pending", lastError = null, payloadJson = payload)
            }
            Unit
        }
        coEvery { outboxDao.markFailed(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            outboxEntries[id]?.let { outboxEntries[id] = it.copy(status = "failed", lastError = err) }
            Unit
        }
        coEvery { outboxDao.recordRetry(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            outboxEntries[id]?.let { outboxEntries[id] = it.copy(retryCount = it.retryCount + 1, lastError = err) }
            Unit
        }

        val tableDao = mockk<CachedMetadataTableDao>(relaxed = true)
        coEvery { tableDao.getByKey(any()) } answers { tables[firstArg()] }
        coEvery { tableDao.getAll() } answers { tables.values.toList() }
        coEvery { tableDao.upsert(any()) } answers {
            val entity = firstArg<CachedMetadataTableEntity>()
            tables[entity.cacheKey] = entity
        }

        val db = mockk<CupcakeDatabase>(relaxed = true) {
            every { outboxDao() } returns outboxDao
            every { cachedMetadataTableDao() } returns tableDao
            every { jobDao() } returns mockk<JobDao>(relaxed = true)
        }
        val dbProvider = mockk<CupcakeDatabaseProvider> {
            every { databaseFor(any()) } returns db
        }

        val metadataApi = mockk<MetadataApi>()
        val apiProvider = mockk<ApiClientProvider> {
            every { metadataApi(any()) } returns metadataApi
        }
        val tokenStore = mockk<SecureTokenStore> {
            every { deviceToken(any()) } returns if (signedIn) "tok" else null
        }
        val instanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
        }

        val outboxRepository = OutboxRepository(dbProvider)
        val cacheStore = MetadataTableCacheStore(dbProvider)
        val jobRepository = JobRepository(
            apiClientProvider = apiProvider,
            databaseProvider = dbProvider,
            secureTokenStore = tokenStore,
            knownInstanceStore = instanceStore,
            outboxRepository = outboxRepository,
            metadataTableCacheStore = cacheStore
        )
        return Harness(outboxEntries, tables, outboxRepository, cacheStore, jobRepository, metadataApi)
    }

    private suspend fun seedColumn(harness: Harness, updatedAt: String = "2026-12-26T10:00:00.000000Z") {
        val table = MetadataTableDto(
            id = 400L,
            name = "Sample Sheet",
            sampleCount = 48,
            canEdit = true,
            columns = listOf(
                MetadataColumnDto(
                    id = 401L,
                    name = "characteristics[organism]",
                    type = "characteristics",
                    columnPosition = 0,
                    value = "Homo sapiens",
                    updatedAt = updatedAt
                )
            )
        )
        harness.cacheStore.saveTable("inst-1", MetadataTableCacheStore.tableKey(400L), table)
    }

    @Test
    fun `offline edits to one column merge into one bulkUpdateMetadataColumnValues entry and apply locally`() = runTest {
        val harness = buildHarness(signedIn = false)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        val fill48 = (1..48).map { BulkSampleValueEntry(sampleIndex = it, value = "Homo sapiens") }
        val fillResult = harness.jobRepository.bulkUpdateMetadataColumnValues("inst-1", 401L, fill48, tableId = 400L)
        assertTrue(fillResult.isSuccess)
        assertEquals(true, fillResult.getOrNull())

        val singleResult = harness.jobRepository.updateMetadataColumnValue(
            instanceId = "inst-1",
            columnId = 401L,
            value = "Mus musculus",
            sampleIndices = listOf(5, 12),
            valueType = "sample_specific"
        )
        assertTrue(singleResult.isSuccess)
        assertEquals(true, singleResult.getOrNull())

        val secondBulkResult = harness.jobRepository.bulkUpdateMetadataColumnValues(
            instanceId = "inst-1",
            columnId = 401L,
            updates = listOf(BulkSampleValueEntry(sampleIndex = 12, value = "Rattus norvegicus")),
            tableId = 400L
        )
        assertTrue(secondBulkResult.isSuccess)
        assertEquals(true, secondBulkResult.getOrNull())

        assertEquals(1, harness.outboxEntries.size)
        val entry = harness.outboxEntries.values.single()
        assertEquals("bulkUpdateMetadataColumnValues", entry.operationType)

        val payload = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(entry.payloadJson!!)
        assertEquals(401L, payload.columnId)
        assertEquals(400L, payload.ownerServerId)
        assertEquals("2026-12-26T10:00:00.000000Z", payload.expectedUpdatedAt)
        assertEquals(48, payload.updates.size)
        assertEquals("Homo sapiens", payload.updates.first { it.sampleIndex == 1 }.value)
        assertEquals("Mus musculus", payload.updates.first { it.sampleIndex == 5 }.value)
        assertEquals("Rattus norvegicus", payload.updates.first { it.sampleIndex == 12 }.value)

        val cached = harness.cacheStore.loadTable("inst-1", MetadataTableCacheStore.tableKey(400L))!!.columns.single()
        assertTrue(cached.modifiers.contains(MetadataColumnModifierDto("5", "Mus musculus")))
        assertTrue(cached.modifiers.contains(MetadataColumnModifierDto("12", "Rattus norvegicus")))
        assertTrue(cached.modifiers.contains(MetadataColumnModifierDto("1-4,6-11,13-48", "Homo sapiens")))
    }

    @Test
    fun `online bulk update reports queuedOffline false and fetch preserves pending local edits`() = runTest {
        val harness = buildHarness(signedIn = true)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        coEvery { harness.metadataApi.bulkUpdateSampleValues(any(), 401L, any()) } returns BulkUpdateSampleValuesResponse(
            message = "OK",
            updatedCount = 1,
            column = MetadataColumnDto(
                id = 401L,
                name = "characteristics[organism]",
                type = "characteristics",
                value = "Homo sapiens",
                modifiers = listOf(MetadataColumnModifierDto("1", "Mus musculus")),
                updatedAt = "2026-12-26T10:01:00.000000Z"
            )
        )
        val onlineRes = harness.jobRepository.bulkUpdateMetadataColumnValues(
            instanceId = "inst-1",
            columnId = 401L,
            updates = listOf(BulkSampleValueEntry(1, "Mus musculus")),
            tableId = 400L
        )
        assertTrue(onlineRes.isSuccess)
        assertEquals(false, onlineRes.getOrNull())

        coEvery { harness.metadataApi.bulkUpdateSampleValues(any(), 401L, any()) } throws java.io.IOException("offline")
        val offlineRes = harness.jobRepository.bulkUpdateMetadataColumnValues(
            instanceId = "inst-1",
            columnId = 401L,
            updates = listOf(BulkSampleValueEntry(2, "Danio rerio")),
            tableId = 400L
        )
        assertTrue(offlineRes.isSuccess)
        assertEquals(true, offlineRes.getOrNull())

        coEvery { harness.metadataApi.getMetadataTable(any(), 400L) } returns MetadataTableDto(
            id = 400L,
            name = "Table",
            sampleCount = 4,
            canEdit = true,
            columns = listOf(
                MetadataColumnDto(
                    id = 401L,
                    name = "characteristics[organism]",
                    type = "characteristics",
                    value = "Homo sapiens",
                    modifiers = listOf(MetadataColumnModifierDto("1", "Mus musculus")),
                    updatedAt = "2026-12-26T10:05:00.000000Z"
                )
            )
        )
        val fetched = harness.jobRepository.fetchMetadataTable("inst-1", 400L).getOrThrow()
        assertTrue(fetched.columns.single().modifiers.contains(MetadataColumnModifierDto("2", "Danio rerio")))
        assertEquals("2026-12-26T10:01:00.000000Z", fetched.columns.single().updatedAt)
    }

    @Test
    fun `replaying bulkUpdateMetadataColumnValues sends expected_updated_at and updates cache`() = runTest {
        val harness = buildHarness(signedIn = true)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        var capturedRequest: BulkUpdateSampleValuesRequest? = null
        coEvery { harness.metadataApi.bulkUpdateSampleValues(any(), 401L, any()) } answers {
            capturedRequest = thirdArg()
            BulkUpdateSampleValuesResponse(
                message = "Bulk update completed",
                updatedCount = 2,
                failedCount = 0,
                column = MetadataColumnDto(
                    id = 401L,
                    name = "characteristics[organism]",
                    type = "characteristics",
                    columnPosition = 0,
                    value = "Homo sapiens",
                    modifiers = listOf(MetadataColumnModifierDto("1-2", "Mus musculus")),
                    updatedAt = "2026-12-26T11:00:00.000000Z"
                )
            )
        }

        harness.outboxRepository.enqueueOrMergeBulkMetadataColumnValues(
            "inst-1",
            QueuedBulkMetadataColumnValuesPayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                updates = listOf(
                    BulkSampleValueEntry(1, "Mus musculus"),
                    BulkSampleValueEntry(2, "Mus musculus")
                ),
                expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
            )
        )

        harness.outboxRepository.replayPending("inst-1") { entry ->
            val decoded = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(entry.payloadJson!!)
            harness.jobRepository.syncQueuedBulkUpdateMetadataColumnValues("inst-1", decoded)
        }

        assertEquals("2026-12-26T10:00:00.000000Z", capturedRequest?.expectedUpdatedAt)
        assertEquals(2, capturedRequest?.updates?.size)
        assertTrue(harness.outboxEntries.isEmpty())
        val cached = harness.cacheStore.loadTable("inst-1", MetadataTableCacheStore.tableKey(400L))!!.columns.single()
        assertEquals("2026-12-26T11:00:00.000000Z", cached.updatedAt)
        assertEquals(listOf(MetadataColumnModifierDto("1-2", "Mus musculus")), cached.modifiers)
    }

    @Test
    fun `409 conflict pauses entry and Keep Mine resends without expected_updated_at`() = runTest {
        val harness = buildHarness(signedIn = true)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        var attempts = 0
        var secondRequest: BulkUpdateSampleValuesRequest? = null
        coEvery { harness.metadataApi.bulkUpdateSampleValues(any(), 401L, any()) } answers {
            attempts++
            val req = thirdArg<BulkUpdateSampleValuesRequest>()
            if (attempts == 1) {
                throw ApiError.Http(409, "Conflict")
            }
            secondRequest = req
            BulkUpdateSampleValuesResponse(
                updatedCount = 1,
                column = MetadataColumnDto(
                    id = 401L,
                    name = "characteristics[organism]",
                    type = "characteristics",
                    columnPosition = 0,
                    value = "Homo sapiens",
                    modifiers = listOf(MetadataColumnModifierDto("1", "Local Choice")),
                    updatedAt = "2026-12-26T12:00:00.000000Z"
                )
            )
        }

        harness.outboxRepository.enqueueOrMergeBulkMetadataColumnValues(
            "inst-1",
            QueuedBulkMetadataColumnValuesPayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                updates = listOf(BulkSampleValueEntry(1, "Local Choice")),
                expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
            )
        )

        suspend fun replayOnce() {
            harness.outboxRepository.replayPending("inst-1") { entry ->
                val decoded = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(entry.payloadJson!!)
                harness.jobRepository.syncQueuedBulkUpdateMetadataColumnValues("inst-1", decoded)
            }
        }

        replayOnce()
        assertEquals(1, attempts)
        val conflicted = harness.outboxEntries.values.single()
        assertEquals("conflict", conflicted.status)

        replayOnce()
        assertEquals(1, attempts)

        harness.outboxRepository.keepLocalMetadataConflict("inst-1", conflicted.id)
        replayOnce()

        assertEquals(2, attempts)
        assertNull(secondRequest?.expectedUpdatedAt)
        assertTrue(harness.outboxEntries.isEmpty())
        val cached = harness.cacheStore.loadTable("inst-1", MetadataTableCacheStore.tableKey(400L))!!.columns.single()
        assertEquals("2026-12-26T12:00:00.000000Z", cached.updatedAt)
    }

    @Test
    fun `a later queued edit to the same column is sent with the updated_at returned by the earlier one`() = runTest {
        val harness = buildHarness(signedIn = true)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        var serverUpdatedAt = "2026-12-26T10:00:00.000000Z"
        val sentExpectations = mutableListOf<String?>()
        fun respond(expected: String?): MetadataColumnDto {
            sentExpectations += expected
            if (expected != null && expected != serverUpdatedAt) throw ApiError.Http(409, "Conflict")
            serverUpdatedAt = "2026-12-26T1${sentExpectations.size}:30:00.000000Z"
            return MetadataColumnDto(
                id = 401L,
                name = "characteristics[organism]",
                type = "characteristics",
                columnPosition = 0,
                value = "Homo sapiens",
                updatedAt = serverUpdatedAt
            )
        }
        coEvery { harness.metadataApi.updateColumnValue(any(), 401L, any()) } answers {
            UpdateColumnValueResponse(column = respond(thirdArg<UpdateColumnValueRequest>().expectedUpdatedAt))
        }

        harness.outboxRepository.enqueueOrMergeMetadataColumnValue(
            "inst-1",
            QueuedMetadataValueUpdatePayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                value = "Mus musculus",
                expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
            )
        )
        harness.outboxRepository.enqueueOrMergeMetadataColumnValue(
            "inst-1",
            QueuedMetadataValueUpdatePayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                value = "Rattus norvegicus",
                sampleIndices = listOf(3),
                valueType = "sample_specific",
                expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
            )
        )
        assertEquals(2, harness.outboxEntries.size)

        harness.outboxRepository.replayPending("inst-1") { entry ->
            val payload = json.decodeFromString<QueuedMetadataValueUpdatePayload>(entry.payloadJson!!)
            val newUpdatedAt = harness.jobRepository.syncQueuedUpdateMetadataColumnValue("inst-1", payload)
            harness.outboxRepository.restampMetadataExpectation(
                "inst-1", payload.columnId, payload.expectedUpdatedAt, newUpdatedAt, entry.id
            )
        }

        assertEquals(listOf("2026-12-26T10:00:00.000000Z", "2026-12-26T11:30:00.000000Z"), sentExpectations)
        assertTrue(harness.outboxEntries.isEmpty())
    }

    @Test
    fun `merging a new edit into a queued column edit gives the entry a new id`() = runTest {
        val harness = buildHarness(signedIn = true)
        fun payload(sample: Int, value: String) = QueuedBulkMetadataColumnValuesPayload(
            scope = MetadataTableCacheStore.SCOPE_TABLE,
            ownerServerId = 400L,
            columnId = 401L,
            updates = listOf(BulkSampleValueEntry(sample, value)),
            expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
        )
        harness.outboxRepository.enqueueOrMergeBulkMetadataColumnValues("inst-1", payload(1, "A"))
        val firstId = harness.outboxEntries.keys.single()

        harness.outboxRepository.enqueueOrMergeBulkMetadataColumnValues("inst-1", payload(2, "B"))

        val merged = harness.outboxEntries.values.single()
        assertTrue(merged.id != firstId)
        val decoded = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(merged.payloadJson!!)
        assertEquals(2, decoded.updates.size)
        assertEquals("2026-12-26T10:00:00.000000Z", decoded.expectedUpdatedAt)
    }

    @Test
    fun `409 conflict Use Server refetches table and drops local edit`() = runTest {
        val harness = buildHarness(signedIn = true)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        coEvery { harness.metadataApi.bulkUpdateSampleValues(any(), 401L, any()) } throws ApiError.Http(409, "Conflict")
        coEvery { harness.metadataApi.getMetadataTable(any(), 400L) } returns MetadataTableDto(
            id = 400L,
            name = "Sample Sheet",
            sampleCount = 48,
            canEdit = true,
            columns = listOf(
                MetadataColumnDto(
                    id = 401L,
                    name = "characteristics[organism]",
                    type = "characteristics",
                    columnPosition = 0,
                    value = "Server Winner",
                    modifiers = listOf(MetadataColumnModifierDto("1", "Server Sample 1")),
                    updatedAt = "2026-12-26T13:00:00.000000Z"
                )
            )
        )

        harness.cacheStore.applyLocalBulkSampleValueUpdates(
            "inst-1",
            null,
            401L,
            listOf(BulkSampleValueEntry(1, "Stale Local Edit"))
        )
        harness.outboxRepository.enqueueOrMergeBulkMetadataColumnValues(
            "inst-1",
            QueuedBulkMetadataColumnValuesPayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                updates = listOf(BulkSampleValueEntry(1, "Stale Local Edit")),
                expectedUpdatedAt = "2026-12-26T10:00:00.000000Z"
            )
        )

        harness.outboxRepository.replayPending("inst-1") { entry ->
            val decoded = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(entry.payloadJson!!)
            harness.jobRepository.syncQueuedBulkUpdateMetadataColumnValues("inst-1", decoded)
        }

        val conflicted = harness.outboxEntries.values.single()
        assertEquals("conflict", conflicted.status)

        val target = harness.outboxRepository.metadataConflictTarget("inst-1", conflicted.id)!!
        assertTrue(harness.jobRepository.refreshMetadataTableFromServer("inst-1", target.first).isSuccess)
        harness.outboxRepository.discard("inst-1", conflicted.id)

        assertTrue(harness.outboxEntries.isEmpty())
        val cached = harness.cacheStore.loadTable("inst-1", MetadataTableCacheStore.tableKey(400L))!!.columns.single()
        assertEquals("Server Winner", cached.value)
        assertEquals(listOf(MetadataColumnModifierDto("1", "Server Sample 1")), cached.modifiers)
        assertEquals("2026-12-26T13:00:00.000000Z", cached.updatedAt)
    }

    @Test
    fun `portable backup records preserve bulk metadata modifiers and queued operation payload`() = runTest {
        val harness = buildHarness(signedIn = false)
        seedColumn(harness, updatedAt = "2026-12-26T10:00:00.000000Z")

        val updates = listOf(
            BulkSampleValueEntry(1, "Mus musculus"),
            BulkSampleValueEntry(2, "Mus musculus"),
            BulkSampleValueEntry(3, "Rattus norvegicus")
        )
        assertTrue(harness.jobRepository.bulkUpdateMetadataColumnValues("inst-1", 401L, updates, tableId = 400L).isSuccess)

        val tableEntity = harness.tables.getValue(MetadataTableCacheStore.tableKey(400L))
        val exportedTable = PortableMetadataTableRecordV1.from(tableEntity)
        val roundTrippedTable = PortableMetadataTableRecordV1.decode(json.encodeToString(exportedTable))
        val col = roundTrippedTable.columns.single()
        assertEquals(
            listOf(
                PortableMetadataTableRecordV1.Modifier("1-2", "Mus musculus"),
                PortableMetadataTableRecordV1.Modifier("3", "Rattus norvegicus")
            ),
            col.modifiers
        )

        val outboxEntry = harness.outboxEntries.values.single()
        val exportedOp = PortablePendingOperationV1.from(outboxEntry)
        val roundTrippedOp = PortablePendingOperationV1.decode(json.encodeToString(exportedOp))
        assertEquals("bulkUpdateMetadataColumnValues", roundTrippedOp.operation)
        val decodedPayload = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(
            Base64.decode(roundTrippedOp.payloadBase64!!).decodeToString()
        )
        assertEquals(401L, decodedPayload.columnId)
        assertEquals("2026-12-26T10:00:00.000000Z", decodedPayload.expectedUpdatedAt)
        assertEquals(updates, decodedPayload.updates)
    }
}
