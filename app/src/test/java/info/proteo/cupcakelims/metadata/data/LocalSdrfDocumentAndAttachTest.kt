package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.IdempotencyKey
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxDao
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.job.data.CreateJobRequest
import info.proteo.cupcakelims.job.data.JobApi
import info.proteo.cupcakelims.job.data.JobDao
import info.proteo.cupcakelims.job.data.JobDto
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.session.data.SessionAnnotationDto
import info.proteo.cupcakelims.session.data.StepAnnotationDto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.File
import java.net.SocketTimeoutException
import java.nio.file.Files

class LocalSdrfDocumentAndAttachTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val jobs = mutableMapOf<String, JobEntity>()
    private val outboxEntries = mutableListOf<OutboxEntity>()
    private val cachedTables = mutableMapOf<String, CachedMetadataTableEntity>()

    private lateinit var tempDir: File
    private lateinit var store: LocalSdrfDocumentStore
    private lateinit var jobApi: JobApi
    private lateinit var metadataApi: MetadataApi
    private lateinit var outboxRepository: OutboxRepository
    private lateinit var metadataTableCacheStore: MetadataTableCacheStore
    private lateinit var jobRepository: JobRepository
    private lateinit var coordinator: LocalSdrfAttachCoordinator

    @Before
    fun setUp() {
        jobs.clear()
        outboxEntries.clear()
        cachedTables.clear()
        tempDir = Files.createTempDirectory("local-sdrf-test").toFile()
        store = LocalSdrfDocumentStore.forTesting(tempDir)
        jobApi = mockk(relaxed = true)
        metadataApi = mockk(relaxed = true)

        val jobDao = mockk<JobDao>(relaxed = true)
        coEvery { jobDao.getByClientId(any()) } answers { jobs[firstArg()] }
        coEvery { jobDao.upsert(any<JobEntity>()) } answers {
            val entity = firstArg<JobEntity>()
            jobs[entity.clientId] = entity
        }

        val cachedTableDao = mockk<CachedMetadataTableDao>(relaxed = true)
        coEvery { cachedTableDao.getByKey(any()) } answers { cachedTables[firstArg()] }
        coEvery { cachedTableDao.getAll() } answers { cachedTables.values.toList() }
        coEvery { cachedTableDao.upsert(any()) } answers {
            val entity = firstArg<CachedMetadataTableEntity>()
            cachedTables[entity.cacheKey] = entity
        }

        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers { outboxEntries += firstArg<OutboxEntity>() }
        coEvery { outboxDao.fetchAll() } answers { outboxEntries.sortedBy { it.sequence } }
        coEvery { outboxDao.fetchPending() } answers {
            outboxEntries.filter { it.status != "rejected" && it.status != "conflict" }.sortedBy { it.sequence }
        }
        coEvery { outboxDao.fetchById(any()) } answers { outboxEntries.firstOrNull { it.id == firstArg<String>() } }
        coEvery { outboxDao.delete(any()) } answers { outboxEntries.removeAll { it.id == firstArg<String>() } }
        coEvery { outboxDao.updatePayload(any(), any()) } answers {
            val id = firstArg<String>()
            val payload = secondArg<String>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) outboxEntries[idx] = outboxEntries[idx].copy(payloadJson = payload)
        }
        coEvery { outboxDao.recordRetry(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) {
                outboxEntries[idx] = outboxEntries[idx].copy(
                    status = "pending",
                    retryCount = outboxEntries[idx].retryCount + 1,
                    lastError = err
                )
            }
        }
        coEvery { outboxDao.markRejected(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) outboxEntries[idx] = outboxEntries[idx].copy(status = "rejected", lastError = err)
        }
        coEvery { outboxDao.markFailed(any(), any()) } answers {
            val id = firstArg<String>()
            val err = secondArg<String?>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) outboxEntries[idx] = outboxEntries[idx].copy(status = "failed", lastError = err)
        }
        coEvery { outboxDao.countRejected() } answers { outboxEntries.count { it.status == "rejected" } }
        coEvery { outboxDao.countRejectedFor(any()) } answers {
            val ids = firstArg<List<String>>().toSet()
            outboxEntries.count { it.status == "rejected" && it.relatedClientId in ids }
        }
        coEvery { outboxDao.requeueRejected(any(), any()) } answers {
            val id = firstArg<String>()
            val idx = outboxEntries.indexOfFirst { it.id == id }
            if (idx >= 0) outboxEntries[idx] = outboxEntries[idx].copy(status = "pending", lastError = null)
        }

        val db = mockk<CupcakeDatabase>(relaxed = true) {
            every { jobDao() } returns jobDao
            every { outboxDao() } returns outboxDao
            every { cachedMetadataTableDao() } returns cachedTableDao
        }
        val dbProvider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }
        val apiProvider = mockk<ApiClientProvider> {
            every { jobApi(any()) } returns jobApi
            every { metadataApi(any()) } returns metadataApi
        }
        val tokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" }
        val instanceStore = mockk<KnownInstanceStore> {
            every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
        }
        outboxRepository = OutboxRepository(dbProvider)
        metadataTableCacheStore = MetadataTableCacheStore(dbProvider)
        jobRepository = JobRepository(
            apiClientProvider = apiProvider,
            databaseProvider = dbProvider,
            secureTokenStore = tokenStore,
            knownInstanceStore = instanceStore,
            outboxRepository = outboxRepository,
            metadataTableCacheStore = metadataTableCacheStore
        )
        coordinator = LocalSdrfAttachCoordinator(
            apiClientProvider = apiProvider,
            databaseProvider = dbProvider,
            secureTokenStore = tokenStore,
            knownInstanceStore = instanceStore,
            outboxRepository = outboxRepository,
            metadataTableCacheStore = metadataTableCacheStore,
            documentStore = store
        )
    }

    private fun RequestBody.readUtf8(): String = Buffer().also { writeTo(it) }.readUtf8()

    private fun httpError(code: Int, body: String): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    private fun loadBundledTemplatesFromAssets(): List<LocalSdrfBundledTemplate> {
        val assetFile = File("src/main/assets/sdrf_bundled_templates.json")
        return LocalSdrfTemplateCatalog.loadFromJson(assetFile.readText())
    }

    @Test
    fun `HEp-3 real SDRF dataset parses and writes back with exact cell-by-cell fidelity`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("PXD019185_PXD018883.sdrf.tsv")!!
            .bufferedReader().use { it.readText() }
        val templates = loadBundledTemplatesFromAssets()
        val parsed = LocalSdrfTsvCodec.parse(raw, "PXD019185_PXD018883", templates = templates)

        assertTrue(parsed.columns.size >= 25)
        assertTrue(parsed.sampleCount >= 10)
        assertTrue(parsed.columns.count { it.name.equals("comment[modification parameters]", ignoreCase = true) } >= 2)

        val written = LocalSdrfTsvCodec.write(parsed)
        val reparsed = LocalSdrfTsvCodec.parse(written, "PXD019185_PXD018883", templates = templates)

        assertEquals(parsed.columns.size, reparsed.columns.size)
        assertEquals(parsed.sampleCount, reparsed.sampleCount)
        for (i in parsed.columns.indices) {
            assertEquals(parsed.columns[i].name, reparsed.columns[i].name)
            assertEquals(
                parsed.columns[i].resolvedValues(parsed.sampleCount),
                reparsed.columns[i].resolvedValues(reparsed.sampleCount)
            )
        }
    }

    @Test
    fun `bundled sdrf-pipelines templates load offline and validate through Phase 2 engine`() = runTest {
        val templates = loadBundledTemplatesFromAssets()
        assertTrue(templates.size >= 14)
        val msProteomics = templates.first { it.id == "ms-proteomics" }
        assertTrue(msProteomics.columns.any { it.name.equals("characteristics[organism]", ignoreCase = true) && it.mandatory })

        var doc = store.createFromTemplate(msProteomics, "Offline Experiment", sampleCount = 4)
        assertEquals(4, doc.sampleCount)
        assertTrue(doc.requiredEmptyCellCount > 0)

        val orgCol = doc.columns.first { it.name.equals("characteristics[organism]", ignoreCase = true) }
        val evalEmpty = MetadataEditorEngine.evaluateCell(
            value = "",
            mandatory = orgCol.mandatory,
            hidden = orgCol.hidden,
            canEdit = true,
            isPendingSync = false,
            hasSyncConflict = false,
            rules = orgCol.rules
        )
        assertEquals(MetadataCellVisualState.EMPTY_REQUIRED, evalEmpty.state)

        val session = MetadataSpreadsheetSession()
        val backend = LocalSdrfSpreadsheetBackend(
            getDocument = { doc },
            setDocument = { doc = it },
            visibleColumnIds = { doc.columns.map { it.id } },
            store = store
        )
        val ok = session.applyPatches(
            patches = listOf(
                MetadataColumnPatch(
                    columnKey = orgCol.id,
                    before = listOf(MetadataSampleCellChange(1, "")),
                    after = listOf(MetadataSampleCellChange(1, "Homo sapiens"))
                )
            ),
            label = "Edit organism",
            recordUndo = true,
            backend = backend
        )
        assertTrue(ok)
        assertEquals("Homo sapiens", doc.columns.first { it.id == orgCol.id }.resolvedValues(4)[1])

        assertTrue(session.undo(backend))
        assertEquals("", doc.columns.first { it.id == orgCol.id }.resolvedValues(4)[1])
    }

    @Test
    fun `replace prompt check flags jobs with existing table or pending local SDRF`() {
        val cleanJob = JobEntity(clientId = "j1", serverId = 10L, jobName = "Clean", createdAt = 0L, updatedAt = 0L)
        assertFalse(LocalSdrfAttachCoordinator.jobHasExistingMetadataData(cleanJob, null, null))

        val pending = store.createBlank("Pending", 2)
        assertTrue(LocalSdrfAttachCoordinator.jobHasExistingMetadataData(cleanJob, null, pending))

        val withTable = cleanJob.copy(metadataTableId = 55L)
        assertTrue(LocalSdrfAttachCoordinator.jobHasExistingMetadataData(withTable, null, null))
    }

    @Test
    fun `queued attach for offline-created job creates table, links job, imports TSV, and marks attached`() = runTest {
        val job = JobEntity(clientId = "offline-job-1", serverId = null, jobName = "Offline Job", createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        outboxRepository.enqueue("inst-1", OutboxOperationType.CREATE_JOB, job.clientId)

        val doc = store.createBlank("Offline Table", 3)
        val waitingDoc = coordinator.attach("inst-1", doc, job)
        assertTrue(waitingDoc.attachmentState.isWaitingToAttach)
        assertEquals(doc.id, store.pendingDocumentForJob(job.clientId)?.id)
        assertEquals(OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue, outboxEntries.last().operationType)

        val callOrder = mutableListOf<String>()
        var capturedReplaceExisting = ""
        var capturedAsyncProcessing = ""
        var capturedOverrideSampleCount = ""
        var capturedTableId = ""

        coEvery { jobApi.createJob(any(), any<CreateJobRequest>()) } coAnswers {
            callOrder += "createJob"
            JobDto(id = 77L, jobName = "Offline Job", jobType = "analysis", status = "draft", metadataTable = null)
        }
        coEvery { jobApi.getJob(any(), 77L) } coAnswers {
            callOrder += "getJob"
            JobDto(id = 77L, jobName = "Offline Job", jobType = "analysis", status = "draft", metadataTable = null)
        }
        coEvery { metadataApi.createMetadataTable(any(), any()) } coAnswers {
            callOrder += "createTable"
            MetadataTableDto(id = 88L, name = "Offline Table", sampleCount = 3, canEdit = true)
        }
        coEvery { jobApi.attachMetadataTable(any(), 77L, any<JsonObject>()) } coAnswers {
            callOrder += "attachTable"
            JobDto(id = 77L, jobName = "Offline Job", jobType = "analysis", status = "draft", metadataTable = 88L)
        }
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            callOrder += "importSdrf"
            capturedTableId = arg<RequestBody>(2).readUtf8()
            capturedReplaceExisting = arg<RequestBody>(3).readUtf8()
            capturedOverrideSampleCount = arg<RequestBody>(6).readUtf8()
            capturedAsyncProcessing = arg<RequestBody>(7).readUtf8()
            ImportSdrfSyncResponse(message = "ok", createdColumns = 2, sampleRows = 3)
        }
        coEvery { metadataApi.getMetadataTable(any(), 88L) } coAnswers {
            callOrder += "getTable"
            MetadataTableDto(
                id = 88L,
                name = "Offline Table",
                sampleCount = 3,
                canEdit = true,
                columns = listOf(
                    MetadataColumnDto(id = 501L, name = "source name", type = "special", columnPosition = 0, value = "sample 1"),
                    MetadataColumnDto(id = 502L, name = "characteristics[organism]", type = "characteristics", columnPosition = 1, value = "")
                )
            )
        }

        outboxRepository.replayPending("inst-1") { entry ->
            when (OutboxOperationType.fromWireValue(entry.operationType)) {
                OutboxOperationType.CREATE_JOB -> jobRepository.syncLocallyCreatedJob("inst-1", entry.relatedClientId)
                OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB -> coordinator.syncQueuedAttach("inst-1", entry)
                else -> Unit
            }
        }

        assertEquals(listOf("createJob", "getJob", "createTable", "attachTable", "importSdrf", "getTable"), callOrder)
        assertEquals("88", capturedTableId)
        assertEquals("true", capturedReplaceExisting)
        assertEquals("false", capturedAsyncProcessing)
        assertEquals("true", capturedOverrideSampleCount)
        assertTrue(outboxEntries.isEmpty())
        assertEquals(88L, jobs[job.clientId]?.metadataTableId)
        val finalState = store.document(doc.id)?.attachmentState
        assertTrue(finalState is LocalSdrfAttachmentState.Attached)
        assertEquals(88L, (finalState as LocalSdrfAttachmentState.Attached).metadataTableServerId)
    }

    @Test
    fun `retry after import timeout reuses persisted table ID with replace_existing without duplicating samples`() = runTest {
        val job = JobEntity(clientId = "timeout-job", serverId = 91L, jobName = "Timeout Job", createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job

        val doc = store.createBlank("Retry SDRF", 2)
        coordinator.attach("inst-1", doc, job)

        var createTableCalls = 0
        var importCalls = 0

        coEvery { jobApi.getJob(any(), 91L) } returns JobDto(id = 91L, jobName = "Timeout Job", jobType = "analysis", status = "draft", metadataTable = null)
        coEvery { metadataApi.createMetadataTable(any(), any()) } coAnswers {
            createTableCalls += 1
            MetadataTableDto(id = 199L, name = "Retry SDRF", sampleCount = 2, canEdit = true)
        }
        coEvery { jobApi.attachMetadataTable(any(), 91L, any()) } returns JobDto(id = 91L, jobName = "Timeout Job", jobType = "analysis", status = "draft", metadataTable = 199L)
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            importCalls += 1
            if (importCalls == 1) throw SocketTimeoutException("Simulated timeout")
            ImportSdrfSyncResponse(message = "ok", createdColumns = 2, sampleRows = 2)
        }
        coEvery { metadataApi.getMetadataTable(any(), 199L) } returns MetadataTableDto(
            id = 199L,
            name = "Retry SDRF",
            sampleCount = 2,
            canEdit = true,
            columns = listOf(MetadataColumnDto(id = 601L, name = "source name", type = "special", columnPosition = 0, value = "sample 1"))
        )

        outboxRepository.replayPending("inst-1") { entry ->
            coordinator.syncQueuedAttach("inst-1", entry)
        }
        assertEquals(1, createTableCalls)
        assertEquals(1, importCalls)
        assertEquals(199L, outboxRepository.pendingAttachLocalSdrfPayload("inst-1", doc.id)?.metadataTableServerId)
        assertTrue(store.document(doc.id)?.attachmentState?.isWaitingToAttach == true)

        outboxRepository.replayPending("inst-1") { entry ->
            coordinator.syncQueuedAttach("inst-1", entry)
        }
        assertEquals(1, createTableCalls)
        assertEquals(2, importCalls)
        assertTrue(outboxEntries.isEmpty())
        val cachedTable = metadataTableCacheStore.loadTable("inst-1", MetadataTableCacheStore.tableKey(199L))
        assertEquals(2, cachedTable?.sampleCount)
    }

    @Test
    fun `editing pending table before upload sends latest version and edits during in-flight upload are preserved as Phase 0 bulk ops`() = runTest {
        val job = JobEntity(clientId = "race-job", serverId = 44L, jobName = "Race Job", metadataTableId = 440L, createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job

        var doc = store.createBlank("Race SDRF", 2)
        doc = coordinator.attach("inst-1", doc, job)

        val updatedBefore = doc.copy(
            columns = doc.columns.mapIndexed { idx, col -> if (idx == 1) col.copy(value = "Homo sapiens") else col }
        )
        doc = store.save(updatedBefore, bumpVersion = true, writeExternal = false)
        coordinator.syncPendingJobEdits("inst-1", doc)

        val queuedBefore = outboxRepository.pendingAttachLocalSdrfPayload("inst-1", doc.id)
        assertNotNull(queuedBefore)
        assertTrue(queuedBefore!!.tsvSnapshot.contains("Homo sapiens"))

        val updatedDuringUpload = doc.copy(
            columns = doc.columns.mapIndexed { idx, col ->
                if (idx == 1) col.copy(modifiers = listOf(MetadataColumnModifierDto("2", "Mus musculus"))) else col
            }
        )
        val postSnapshotDoc = store.save(updatedDuringUpload, bumpVersion = true, writeExternal = false)
        assertTrue(postSnapshotDoc.localVersion > queuedBefore.snapshotVersion)

        var uploadedTsv = ""
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            uploadedTsv = arg<MultipartBody.Part>(1).body.readUtf8()
            ImportSdrfSyncResponse(message = "ok", createdColumns = 2, sampleRows = 2)
        }
        coEvery { metadataApi.getMetadataTable(any(), 440L) } returns MetadataTableDto(
            id = 440L,
            name = "Race SDRF",
            sampleCount = 2,
            canEdit = true,
            columns = listOf(
                MetadataColumnDto(id = 701L, name = "source name", type = "special", columnPosition = 0, value = "sample 1", modifiers = listOf(MetadataColumnModifierDto("2", "sample 2"))),
                MetadataColumnDto(id = 702L, name = "characteristics[organism]", type = "characteristics", columnPosition = 1, value = "Homo sapiens", updatedAt = "2026-12-27T12:00:00Z")
            )
        )

        outboxRepository.replayPending("inst-1") { entry ->
            coordinator.syncQueuedAttach("inst-1", entry)
        }

        assertTrue(uploadedTsv.contains("Homo sapiens"))
        assertEquals(1, outboxEntries.size)
        assertEquals(OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue, outboxEntries[0].operationType)
        val bulk = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(outboxEntries[0].payloadJson!!)
        assertEquals(702L, bulk.columnId)
        assertEquals(listOf(BulkSampleValueEntry(2, "Mus musculus")), bulk.updates)
    }

    @Test
    fun `400 rejected file, 403 forbidden, and 404 deleted job move to Sync Issues and revert file to detached`() = runTest {
        for (statusCode in listOf(400, 403, 404)) {
            outboxEntries.clear()
            val job = JobEntity(clientId = "fail-$statusCode", serverId = 55L, jobName = "Fail $statusCode", metadataTableId = 550L, createdAt = 0L, updatedAt = 0L)
            jobs[job.clientId] = job

            val doc = store.createBlank("Fail SDRF $statusCode", 2)
            coordinator.attach("inst-1", doc, job)

            coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } throws
                httpError(statusCode, """{"error":"Simulated HTTP $statusCode"}""")

            outboxRepository.replayPending(
                instanceId = "inst-1",
                onEntryFailedOrRejected = { entry -> coordinator.markDetachedForEntry(entry) }
            ) { entry ->
                coordinator.syncQueuedAttach("inst-1", entry)
            }

            assertEquals(1, outboxEntries.size)
            assertEquals("rejected", outboxEntries[0].status)
            assertEquals(LocalSdrfAttachmentState.Detached, store.document(doc.id)?.attachmentState)

            coordinator.markWaitingForEntry(outboxEntries[0])
            outboxRepository.retryRejected("inst-1", outboxEntries[0].id)
            assertTrue(store.document(doc.id)?.attachmentState?.isWaitingToAttach == true)

            coordinator.markDetachedForEntry(outboxEntries[0])
            outboxRepository.discard("inst-1", outboxEntries[0].id)
            assertEquals(LocalSdrfAttachmentState.Detached, store.document(doc.id)?.attachmentState)
            assertTrue(outboxEntries.isEmpty())
        }
    }

    private fun currentIdempotencyKey(): String? =
        IdempotencyKey.apply(Request.Builder().url("https://example.test/").post("".toRequestBody()).build())
            .header(IdempotencyKey.HEADER)

    private suspend fun replay() {
        outboxRepository.replayPending(
            instanceId = "inst-1",
            onEntryFailedOrRejected = { entry -> coordinator.markDetachedForEntry(entry) }
        ) { entry ->
            coordinator.syncQueuedAttach("inst-1", entry)
        }
    }

    private fun emptyTable(id: Long) = MetadataTableDto(id = id, name = "Table", sampleCount = 2, canEdit = true)

    @Test
    fun `a retried import after the file changed uses a new idempotency key and sends the new version`() = runTest {
        val job = JobEntity(clientId = "key-job", serverId = 30L, jobName = "Key Job", metadataTableId = 300L, createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        var doc = coordinator.attach("inst-1", store.createBlank("Key SDRF", 2), job)

        val keys = mutableListOf<String?>()
        val bodies = mutableListOf<String>()
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            keys += currentIdempotencyKey()
            bodies += arg<MultipartBody.Part>(1).body.readUtf8()
            if (keys.size == 1) throw SocketTimeoutException("Simulated timeout")
            ImportSdrfSyncResponse(message = "ok", createdColumns = 2, sampleRows = 2)
        }
        coEvery { metadataApi.getMetadataTable(any(), 300L) } returns emptyTable(300L)

        replay()
        assertEquals(1, keys.size)
        assertTrue(store.document(doc.id)?.attachmentState?.isWaitingToAttach == true)

        doc = store.save(
            doc.copy(columns = doc.columns.mapIndexed { i, c -> if (i == 1) c.copy(value = "Homo sapiens") else c }),
            bumpVersion = true,
            writeExternal = false
        )
        coordinator.syncPendingJobEdits("inst-1", doc)
        replay()

        assertEquals(2, keys.size)
        assertNotNull(keys[0])
        assertNotEquals(keys[0], keys[1])
        assertTrue(keys.all { it != null && Regex("^[a-z0-9._:-]{8,128}$").matches(it) })
        assertFalse(bodies[0].contains("Homo sapiens"))
        assertTrue(bodies[1].contains("Homo sapiens"))
        assertTrue(store.document(doc.id)?.attachmentState is LocalSdrfAttachmentState.Attached)
    }

    @Test
    fun `a column added while the upload runs triggers a second full upload instead of being dropped`() = runTest {
        val job = JobEntity(clientId = "structure-job", serverId = 31L, jobName = "Structure Job", metadataTableId = 310L, createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        val attached = coordinator.attach("inst-1", store.createBlank("Structure SDRF", 2), job)

        val extra = attached.columns[1].copy(
            id = "extra-column",
            name = "characteristics[disease]",
            displayName = "disease",
            value = "normal",
            columnPosition = attached.columns.size
        )
        val doc = store.save(attached.copy(columns = attached.columns + extra), bumpVersion = true, writeExternal = false)

        val keys = mutableListOf<String?>()
        val bodies = mutableListOf<String>()
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            keys += currentIdempotencyKey()
            bodies += arg<MultipartBody.Part>(1).body.readUtf8()
            ImportSdrfSyncResponse(message = "ok", createdColumns = 3, sampleRows = 2)
        }
        coEvery { metadataApi.getMetadataTable(any(), 310L) } returns emptyTable(310L)

        replay()

        assertEquals(2, bodies.size)
        assertFalse(bodies[0].contains("characteristics[disease]"))
        assertTrue(bodies[1].contains("characteristics[disease]"))
        assertNotEquals(keys[0], keys[1])
        assertTrue(outboxEntries.isEmpty())
        assertTrue(store.document(doc.id)?.attachmentState is LocalSdrfAttachmentState.Attached)
    }

    @Test
    fun `a table that only exists on the server is never replaced without asking and Retry replaces it`() = runTest {
        val job = JobEntity(clientId = "server-table-job", serverId = 32L, jobName = "Server Table Job", createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        val doc = coordinator.attach("inst-1", store.createBlank("Server Table SDRF", 2), job)

        val importedTableIds = mutableListOf<String>()
        coEvery { jobApi.getJob(any(), 32L) } returns JobDto(id = 32L, jobName = "Server Table Job", jobType = "analysis", status = "draft", metadataTable = 320L)
        coEvery { metadataApi.getMetadataTable(any(), 320L) } returns MetadataTableDto(
            id = 320L,
            name = "Existing",
            sampleCount = 2,
            canEdit = true,
            columns = listOf(MetadataColumnDto(id = 901L, name = "source name", type = "special", columnPosition = 0, value = "existing"))
        )
        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            importedTableIds += arg<RequestBody>(2).readUtf8()
            ImportSdrfSyncResponse(message = "ok", createdColumns = 2, sampleRows = 2)
        }

        replay()

        assertTrue(importedTableIds.isEmpty())
        assertEquals(1, outboxEntries.size)
        assertEquals("rejected", outboxEntries[0].status)
        assertEquals(LocalSdrfAttachmentState.Detached, store.document(doc.id)?.attachmentState)
        val rejected = json.decodeFromString<AttachLocalSdrfToJobPayload>(outboxEntries[0].payloadJson!!)
        assertEquals(320L, rejected.metadataTableServerId)

        coordinator.markWaitingForEntry(outboxEntries[0])
        outboxRepository.retryRejected("inst-1", outboxEntries[0].id)
        replay()

        assertEquals(listOf("320"), importedTableIds)
        assertTrue(outboxEntries.isEmpty())
        assertTrue(store.document(doc.id)?.attachmentState is LocalSdrfAttachmentState.Attached)
    }

    @Test
    fun `a server error keeps the attach queued and the file waiting instead of detaching it`() = runTest {
        val job = JobEntity(clientId = "busy-job", serverId = 33L, jobName = "Busy Job", metadataTableId = 330L, createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        val doc = coordinator.attach("inst-1", store.createBlank("Busy SDRF", 2), job)

        coEvery { metadataApi.importSdrfFileSync(any(), any(), any(), any(), any(), any(), any(), any()) } throws
            httpError(503, """{"detail":"busy"}""")

        replay()

        assertEquals(1, outboxEntries.size)
        assertEquals("pending", outboxEntries[0].status)
        assertTrue(store.document(doc.id)?.attachmentState?.isWaitingToAttach == true)
        assertNotNull(outboxRepository.pendingAttachLocalSdrfPayload("inst-1", doc.id))
    }

    @Test
    fun `attaching a second file to the same job releases the first and moving a file drops its old upload`() = runTest {
        val jobOne = JobEntity(clientId = "job-one", serverId = 34L, jobName = "Job One", metadataTableId = 340L, createdAt = 0L, updatedAt = 0L)
        val jobTwo = JobEntity(clientId = "job-two", serverId = 35L, jobName = "Job Two", metadataTableId = 350L, createdAt = 0L, updatedAt = 0L)
        jobs[jobOne.clientId] = jobOne
        jobs[jobTwo.clientId] = jobTwo

        val first = store.createBlank("First SDRF", 2)
        val second = store.createBlank("Second SDRF", 2)
        coordinator.attach("inst-1", first, jobOne)
        val waitingSecond = coordinator.attach("inst-1", second, jobOne)

        assertEquals(LocalSdrfAttachmentState.Detached, store.document(first.id)?.attachmentState)
        assertTrue(store.document(second.id)?.attachmentState?.isWaitingToAttach == true)
        assertEquals(1, outboxEntries.size)
        assertEquals(second.id, json.decodeFromString<AttachLocalSdrfToJobPayload>(outboxEntries[0].payloadJson!!).localDocumentId)

        coordinator.attach("inst-1", waitingSecond, jobTwo)

        assertEquals(1, outboxEntries.size)
        assertEquals(jobTwo.clientId, json.decodeFromString<AttachLocalSdrfToJobPayload>(outboxEntries[0].payloadJson!!).jobClientId)
        assertTrue(store.document(second.id)?.attachmentState?.isWaitingToAttach == true)
    }

    @Test
    fun `deleting a file that is waiting to attach also drops its queued upload`() = runTest {
        val job = JobEntity(clientId = "delete-job", serverId = 36L, jobName = "Delete Job", metadataTableId = 360L, createdAt = 0L, updatedAt = 0L)
        jobs[job.clientId] = job
        val doc = coordinator.attach("inst-1", store.createBlank("Delete SDRF", 2), job)
        assertEquals(1, outboxEntries.size)

        coordinator.deleteDocument("inst-1", doc.id)

        assertTrue(outboxEntries.isEmpty())
        assertEquals(null, store.document(doc.id))
    }

    @Test
    fun `edits made during upload match submitter columns by occurrence and skip staff columns`() {
        val uploaded = "source name\tcomment[instrument]\tcomment[modification parameters]\tcomment[modification parameters]\nS1\ta\tm1\tm2\nS2\ta\tm1\tm2\n"
        val current = LocalSdrfTsvCodec.parse(
            "source name\tcomment[instrument]\tcomment[modification parameters]\tcomment[modification parameters]\nS1\ta\tm1\tchanged\nS2\ta\tm1\tm2\n",
            "Doc"
        )
        val diffs = LocalSdrfTsvCodec.diffChanges(uploaded, current)
        assertEquals(1, diffs.size)
        assertEquals(2, diffs.single().occurrence)

        val serverColumns = listOf(
            MetadataColumnDto(id = 1L, name = "source name", type = "special", columnPosition = 0),
            MetadataColumnDto(id = 2L, name = "comment[modification parameters]", type = "comment", columnPosition = 1, staffOnly = true),
            MetadataColumnDto(id = 3L, name = "comment[modification parameters]", type = "comment", columnPosition = 2),
            MetadataColumnDto(id = 4L, name = "comment[modification parameters]", type = "comment", columnPosition = 3),
            MetadataColumnDto(id = 5L, name = "comment[instrument]", type = "comment", columnPosition = 4, staffOnly = true)
        )
        assertEquals(4L, LocalSdrfTsvCodec.submitterColumn(diffs.single(), serverColumns)?.id)
        assertEquals(
            null,
            LocalSdrfTsvCodec.submitterColumn(LocalSdrfColumnDiff(1, "comment[instrument]", emptyList()), serverColumns)
        )
    }

    @Test
    fun `replace prompt names filled columns that are staff-only on the job`() {
        val doc = LocalSdrfTsvCodec.parse(
            "source name\tcomment[instrument]\tcomment[operator]\nS1\tOrbitrap\t\nS2\tOrbitrap\t\n",
            "Doc"
        )
        val table = emptyTable(700L).copy(
            columns = listOf(
                MetadataColumnDto(id = 1L, name = "comment[instrument]", type = "comment", staffOnly = true),
                MetadataColumnDto(id = 2L, name = "comment[operator]", type = "comment", staffOnly = true)
            )
        )

        val skipped = LocalSdrfAttachCoordinator.skippedStaffColumnNames(doc, table)

        assertEquals(listOf("comment[instrument]"), skipped)
        val message = LocalSdrfAttachCoordinator.replacePromptMessage("Job", "Doc.sdrf.tsv", skipped)
        assertTrue(message.contains("Staff-only columns and their values are kept."))
        assertTrue(message.contains("Values in comment[instrument] will not be uploaded"))
    }

    @Test
    fun `template hints keep words starting with v and drop only version numbers`() {
        val templates = loadBundledTemplatesFromAssets()
        assertEquals("ms-proteomics-vertebrates", LocalSdrfTemplateCatalog.matchingTemplate("ms-proteomics,vertebrates", templates)?.id)
        assertEquals("ms-proteomics-invertebrates", LocalSdrfTemplateCatalog.matchingTemplate("ms-proteomics,invertebrates", templates)?.id)
        assertEquals("ms-proteomics-human", LocalSdrfTemplateCatalog.matchingTemplate("ms-proteomics v1.1.0 human", templates)?.id)
        assertEquals("ms-proteomics", LocalSdrfTemplateCatalog.matchingTemplate("ms-proteomics 1.0", templates)?.id)
        assertEquals("ms-proteomics-human", LocalSdrfTemplateCatalog.matchingTemplate("ms-proteomics-human", templates)?.id)
    }

    @Test
    fun `a failed write to the original file is reported until a later write succeeds`() {
        val written = mutableMapOf<String, String>()
        var writable = true
        val externalStore = LocalSdrfDocumentStore.forTesting(
            File(tempDir, "external"),
            externalWriter = { target, bytes ->
                if (writable) {
                    written[target] = bytes.toString(Charsets.UTF_8)
                }
                writable
            }
        )
        var doc = externalStore.createBlank("Opened", 2)
        doc = externalStore.save(doc.copy(externalUriString = "content://files/opened.tsv", externalDisplayName = "opened.tsv"))
        assertFalse(doc.id in externalStore.externalWriteFailures.value)
        assertTrue(written.containsKey("content://files/opened.tsv"))

        writable = false
        doc = externalStore.save(doc.copy(name = "Edited"))
        assertTrue(doc.id in externalStore.externalWriteFailures.value)

        externalStore.save(doc, writeExternal = false)
        assertTrue(doc.id in externalStore.externalWriteFailures.value)

        writable = true
        doc = externalStore.save(doc.copy(name = "Edited again"))
        assertFalse(doc.id in externalStore.externalWriteFailures.value)

        writable = false
        externalStore.save(doc.copy(name = "Failing"))
        externalStore.delete(doc.id)
        assertFalse(doc.id in externalStore.externalWriteFailures.value)
    }

    @Test
    fun `session and step note payloads keep the parent annotation id`() {
        val json = Json { ignoreUnknownKeys = true; namingStrategy = JsonNamingStrategy.SnakeCase }
        val step = json.decodeFromString<StepAnnotationDto>("""{"id": 5, "session": 1, "step": 2, "annotation": 91}""")
        val session = json.decodeFromString<SessionAnnotationDto>("""{"id": 6, "session": 1, "annotation": 92}""")
        assertEquals(91L, step.annotation)
        assertEquals(92L, session.annotation)
    }

    @Test
    fun `adding samples numbers new source and assay names and copies other defaults`() {
        val tsv = "source name\tcharacteristics[organism]\tassay name\nsample 1\thomo sapiens\trun 1\nsample 4\thomo sapiens\trun 2\nsample 3\thomo sapiens\trun 3\n"
        val doc = store.importFromTsv(tsv, "Grow")
        val grown = doc.resizingSamples(5)
        val source = grown.columns.first { it.name == "source name" }
        val organism = grown.columns.first { it.name == "characteristics[organism]" }
        val assay = grown.columns.first { it.name == "assay name" }
        assertEquals(mapOf(1 to "sample 1", 2 to "sample 4", 3 to "sample 3", 4 to "sample 5", 5 to "sample 6"), source.resolvedValues(5))
        assertEquals(mapOf(1 to "run 1", 2 to "run 2", 3 to "run 3", 4 to "run 4", 5 to "run 5"), assay.resolvedValues(5))
        assertEquals("homo sapiens", organism.resolvedValues(5)[5])
        assertEquals(2, doc.resizingSamples(2).sampleCount)
        assertEquals(doc.columns, doc.resizingSamples(2).columns)
    }
}
