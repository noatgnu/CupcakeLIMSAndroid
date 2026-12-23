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
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.session.data.CreateTimeKeeperRequest
import info.proteo.cupcakelims.session.data.LocalTimerAlertScheduler
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionApi
import info.proteo.cupcakelims.session.data.SessionDao
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.TimeKeeperActionResponse
import info.proteo.cupcakelims.session.data.TimeKeeperDao
import info.proteo.cupcakelims.session.data.TimeKeeperDto
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun `online timer start stop reset sync directly to the server without touching the outbox`() = runTest {
        val sessions = mutableMapOf<String, SessionEntity>()
        val sessionDao = mockk<SessionDao>(relaxed = true)
        coEvery { sessionDao.getByClientId(any()) } answers { sessions[firstArg()] }

        val timeKeepers = mutableMapOf<String, TimeKeeperEntity>()
        val timeKeeperDao = mockk<TimeKeeperDao>()
        coEvery { timeKeeperDao.getForSession(any()) } answers {
            timeKeepers.values.filter { it.sessionClientId == firstArg() }
        }
        coEvery { timeKeeperDao.getByClientId(any()) } answers { timeKeepers[firstArg()] }
        coEvery { timeKeeperDao.upsert(any()) } answers {
            val entity = firstArg<TimeKeeperEntity>()
            timeKeepers[entity.clientId] = entity
        }

        val outboxEntries = mutableListOf<OutboxEntity>()
        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers { outboxEntries.add(firstArg()) }

        val db = mockk<CupcakeDatabase> {
            every { sessionDao() } returns sessionDao
            every { timeKeeperDao() } returns timeKeeperDao
            every { outboxDao() } returns outboxDao
        }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        val sessionApi = mockk<SessionApi>()
        coEvery { sessionApi.createTimeKeeper(any(), any<CreateTimeKeeperRequest>()) } answers {
            val request = secondArg<CreateTimeKeeperRequest>()
            TimeKeeperDto(
                id = 999L,
                session = request.session,
                step = request.step,
                started = false,
                currentDuration = request.currentDuration,
                originalDuration = request.originalDuration
            )
        }
        coEvery { sessionApi.timeKeeperAction(any(), 999L, "start_timer") } returns TimeKeeperActionResponse(
            timeKeeper = TimeKeeperDto(id = 999L, session = 100L, step = 200L, started = true, startTime = "2026-01-01T00:00:00Z", currentDuration = 1200, originalDuration = 1200)
        )
        coEvery { sessionApi.timeKeeperAction(any(), 999L, "stop_timer") } returns TimeKeeperActionResponse(
            timeKeeper = TimeKeeperDto(id = 999L, session = 100L, step = 200L, started = false, currentDuration = 1150, originalDuration = 1200)
        )
        coEvery { sessionApi.timeKeeperAction(any(), 999L, "reset") } returns TimeKeeperActionResponse(
            timeKeeper = TimeKeeperDto(id = 999L, session = 100L, step = 200L, started = false, currentDuration = 1200, originalDuration = 1200)
        )

        val apiProvider = mockk<ApiClientProvider> { every { sessionApi(any()) } returns sessionApi }
        val tokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" }
        val instanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
        }
        val protocolRepository = mockk<ProtocolRepository>()
        val step = ProtocolStepEntity(clientId = "step-1", serverId = 200L, sectionClientId = "sec-1", stepDescription = "Incubate")
        coEvery { protocolRepository.getStep("inst-1", "step-1") } returns step
        coEvery { protocolRepository.getStepByServerId("inst-1", 200L) } returns step

        val outboxRepo = OutboxRepository(provider)
        val repo = SessionRepository(
            apiClientProvider = apiProvider,
            databaseProvider = provider,
            secureTokenStore = tokenStore,
            knownInstanceStore = instanceStore,
            outboxRepository = outboxRepo,
            protocolRepository = protocolRepository,
            pendingAnnotationFileStorage = mockk<PendingAnnotationFileStorage>(relaxed = true),
            okHttpClient = OkHttpClient(),
            timerAlertScheduler = mockk<LocalTimerAlertScheduler>(relaxed = true),
            benchChecklistStore = mockk(relaxed = true),
            transcriptionQueue = mockk(relaxed = true)
        )

        sessions["sess-1"] = SessionEntity(clientId = "sess-1", serverId = 100L, createdAt = 0L)

        val startResult = repo.startStepTimer(
            instanceId = "inst-1",
            sessionClientId = "sess-1",
            stepClientId = "step-1",
            durationSeconds = 1200
        )
        assertTrue(startResult.isSuccess)
        val afterStart = timeKeepers.values.first()
        assertEquals(999L, afterStart.serverId)
        assertTrue(afterStart.started)
        assertEquals(1200, afterStart.currentDuration)
        assertTrue(outboxEntries.isEmpty())

        val stopResult = repo.stopStepTimer("inst-1", afterStart.clientId)
        assertTrue(stopResult.isSuccess)
        val afterStop = timeKeepers.getValue(afterStart.clientId)
        assertEquals(false, afterStop.started)
        assertEquals(1150, afterStop.currentDuration)
        assertTrue(outboxEntries.isEmpty())

        val resetResult = repo.resetStepTimer("inst-1", afterStart.clientId)
        assertTrue(resetResult.isSuccess)
        val afterReset = timeKeepers.getValue(afterStart.clientId)
        assertEquals(1200, afterReset.currentDuration)
        assertTrue(outboxEntries.isEmpty())

        coVerify(exactly = 1) { sessionApi.createTimeKeeper(any(), any()) }
        coVerify(exactly = 0) { outboxDao.insert(any()) }
    }

    @Test
    fun `offline timer waits for unsynced parent session then syncs once session gets a server id`() = runTest {
        val sessions = mutableMapOf<String, SessionEntity>()
        val sessionDao = mockk<SessionDao>(relaxed = true)
        coEvery { sessionDao.getByClientId(any()) } answers { sessions[firstArg()] }

        val timeKeepers = mutableMapOf<String, TimeKeeperEntity>()
        val timeKeeperDao = mockk<TimeKeeperDao>()
        coEvery { timeKeeperDao.getForSession(any()) } answers {
            timeKeepers.values.filter { it.sessionClientId == firstArg() }
        }
        coEvery { timeKeeperDao.getByClientId(any()) } answers { timeKeepers[firstArg()] }
        coEvery { timeKeeperDao.upsert(any()) } answers {
            val entity = firstArg<TimeKeeperEntity>()
            timeKeepers[entity.clientId] = entity
        }

        val outboxEntries = mutableMapOf<String, OutboxEntity>()
        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.values.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers {
            val entry = firstArg<OutboxEntity>()
            outboxEntries[entry.id] = entry
        }
        coEvery { outboxDao.fetchPending() } answers { outboxEntries.values.sortedBy { it.sequence } }
        coEvery { outboxDao.recordRetry(any(), any()) } answers {
            val id = firstArg<String>()
            val error = secondArg<String?>()
            outboxEntries[id]?.let { outboxEntries[id] = it.copy(retryCount = it.retryCount + 1, lastError = error) }
        }
        coEvery { outboxDao.delete(any()) } answers { outboxEntries.remove(firstArg()); Unit }

        val db = mockk<CupcakeDatabase> {
            every { sessionDao() } returns sessionDao
            every { timeKeeperDao() } returns timeKeeperDao
            every { outboxDao() } returns outboxDao
        }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        var networkCallCount = 0
        val sessionApi = mockk<SessionApi>()
        coEvery { sessionApi.createTimeKeeper(any(), any<CreateTimeKeeperRequest>()) } answers {
            networkCallCount++
            val request = secondArg<CreateTimeKeeperRequest>()
            TimeKeeperDto(
                id = 99L,
                session = request.session,
                step = request.step,
                started = false,
                currentDuration = request.currentDuration,
                originalDuration = request.originalDuration
            )
        }
        coEvery { sessionApi.timeKeeperAction(any(), 99L, "start_timer") } answers {
            networkCallCount++
            TimeKeeperActionResponse(
                timeKeeper = TimeKeeperDto(id = 99L, session = 7L, step = 10L, started = true, startTime = "2026-12-06T12:00:00Z", currentDuration = 180, originalDuration = 180)
            )
        }

        val apiProvider = mockk<ApiClientProvider> { every { sessionApi(any()) } returns sessionApi }
        val tokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" }
        val instanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
        }
        val protocolRepository = mockk<ProtocolRepository>()
        val step = ProtocolStepEntity(clientId = "step-1", serverId = 10L, sectionClientId = "sec-1", stepDescription = "Incubate")
        coEvery { protocolRepository.getStep("inst-1", "step-1") } returns step
        coEvery { protocolRepository.getStepByServerId("inst-1", 10L) } returns step

        val outboxRepo = OutboxRepository(provider)
        val repo = SessionRepository(
            apiClientProvider = apiProvider,
            databaseProvider = provider,
            secureTokenStore = tokenStore,
            knownInstanceStore = instanceStore,
            outboxRepository = outboxRepo,
            protocolRepository = protocolRepository,
            pendingAnnotationFileStorage = mockk<PendingAnnotationFileStorage>(relaxed = true),
            okHttpClient = OkHttpClient(),
            timerAlertScheduler = mockk<LocalTimerAlertScheduler>(relaxed = true),
            benchChecklistStore = mockk(relaxed = true),
            transcriptionQueue = mockk(relaxed = true)
        )

        sessions["sess-1"] = SessionEntity(clientId = "sess-1", serverId = null, createdAt = 0L)
        timeKeepers["timer-1"] = TimeKeeperEntity(
            clientId = "timer-1",
            serverId = null,
            sessionClientId = "sess-1",
            stepClientId = "step-1",
            started = true,
            startTime = "2026-12-06T12:00:00Z",
            currentDuration = 180,
            originalDuration = 180
        )
        outboxRepo.enqueue("inst-1", OutboxOperationType.SYNC_TIME_KEEPER_ACTION, "timer-1", "start_timer")

        suspend fun replay() {
            outboxRepo.replayPending("inst-1") { entry ->
                when (OutboxOperationType.fromWireValue(entry.operationType)) {
                    OutboxOperationType.SYNC_TIME_KEEPER_ACTION ->
                        repo.syncLocalTimeKeeperAction("inst-1", entry.relatedClientId, entry.payloadJson ?: "start_timer")
                    else -> Unit
                }
            }
        }

        replay()
        assertEquals(0, networkCallCount)
        val pendingAfterFirstPass = outboxEntries.values.toList()
        assertEquals(1, pendingAfterFirstPass.size)
        assertEquals(1, pendingAfterFirstPass.first().retryCount)

        sessions["sess-1"] = sessions.getValue("sess-1").copy(serverId = 7L)

        replay()
        assertTrue(outboxEntries.isEmpty())
        assertEquals(2, networkCallCount)
        val synced = timeKeepers.getValue("timer-1")
        assertEquals(99L, synced.serverId)
        assertTrue(synced.started)
    }
}
