package info.proteo.cupcakelims.session.data

import android.content.Context
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxDao
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableDao
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class SessionNotesRepositoryTest {

    private val json = Json { ignoreUnknownKeys = true }

    private class Harness {
        val notes = mutableMapOf<String, StepAnnotationEntity>()
        val tables = mutableMapOf<String, CachedMetadataTableEntity>()
        val outbox = mutableListOf<OutboxEntity>()
        val api = mockk<SessionApi>()
        val repository: SessionNotesRepository
        val outboxRepository: OutboxRepository

        init {
            val noteDao = mockk<StepAnnotationDao>()
            coEvery { noteDao.getByClientId(any()) } answers { notes[firstArg()] }
            coEvery { noteDao.upsert(any()) } answers { firstArg<StepAnnotationEntity>().let { notes[it.clientId] = it } }
            coEvery { noteDao.sessionNotes(any()) } answers {
                notes.values.filter { it.sessionClientId == firstArg() && it.stepClientId.isEmpty() }
            }
            val sessionDao = mockk<SessionDao>()
            coEvery { sessionDao.getByClientId("sess-1") } returns SessionEntity(
                clientId = "sess-1", serverId = 10L, name = "Bench Run", enabled = true, protocolClientIds = emptyList(), createdAt = 0L
            )
            val tableDao = mockk<CachedMetadataTableDao>()
            coEvery { tableDao.upsert(any()) } answers { firstArg<CachedMetadataTableEntity>().let { tables[it.cacheKey] = it } }
            coEvery { tableDao.getByKey(any()) } answers { tables[firstArg()] }
            coEvery { tableDao.getAll() } answers { tables.values.toList() }
            val outboxDao = mockk<OutboxDao>(relaxed = true)
            coEvery { outboxDao.maxSequence() } answers { outbox.maxOfOrNull { it.sequence } }
            coEvery { outboxDao.insert(any()) } answers { outbox.add(firstArg()) }
            coEvery { outboxDao.countPendingFor(any()) } answers { outbox.count { it.relatedClientId == firstArg() } }
            val db = mockk<CupcakeDatabase> {
                every { stepAnnotationDao() } returns noteDao
                every { sessionDao() } returns sessionDao
                every { cachedMetadataTableDao() } returns tableDao
                every { outboxDao() } returns outboxDao
            }
            val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }
            val apiClientProvider = mockk<ApiClientProvider> { every { sessionApi(any()) } returns api }
            val knownInstanceStore = mockk<KnownInstanceStore> {
                every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
            }
            val tokenStore = mockk<SecureTokenStore> { every { deviceToken(any()) } returns "token" }
            outboxRepository = OutboxRepository(provider)
            repository = SessionNotesRepository(
                context = mockk<Context>(relaxed = true),
                outboxRepository = outboxRepository,
                apiClientProvider = apiClientProvider,
                databaseProvider = provider,
                secureTokenStore = tokenStore,
                knownInstanceStore = knownInstanceStore,
                metadataTableCacheStore = MetadataTableCacheStore(provider)
            )
        }

        suspend fun table(noteClientId: String): MetadataTableDto? = repository.loadNoteTable("inst-1", noteClientId)
    }

    private fun notFound(): HttpException = HttpException(Response.error<Any>(404, "".toResponseBody()))

    @Test
    fun `offline bench values create a note and local columns then replay by column name`() = runTest {
        val h = Harness()
        coEvery { h.api.createSessionAnnotation(any(), any()) } throws IOException("offline")

        val noteClientId = h.repository.recordBenchValue("inst-1", "sess-1", null, "pH", "7.4")
        h.repository.recordBenchValue("inst-1", "sess-1", noteClientId, "ph", "7.5")

        val note = h.notes.getValue(noteClientId)
        assertEquals("", note.stepClientId)
        assertEquals(SessionNotesRepository.BENCH_VALUES_TITLE, note.annotationText)
        val local = h.table(noteClientId)!!
        assertTrue(local.id < 0)
        assertEquals(listOf("pH" to "7.5"), local.columns.map { it.name to it.value })
        assertTrue(local.columns.single().id < 0)
        assertEquals(
            listOf(
                OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION.wireValue,
                OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE.wireValue,
                OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE.wireValue
            ),
            h.outbox.map { it.operationType }
        )
        assertTrue(h.outbox.all { it.relatedClientId == noteClientId })
        coVerify(exactly = 0) { h.api.addSessionAnnotationColumn(any(), any(), any()) }

        var serverTable: MetadataTableDto? = null
        coEvery { h.api.createSessionAnnotation(any(), any()) } returns SessionAnnotationDto(id = 31L, session = 10L)
        coEvery { h.api.sessionAnnotationMetadataTable(any(), 31L) } answers { serverTable ?: throw notFound() }
        coEvery { h.api.addSessionAnnotationColumn(any(), 31L, any()) } answers {
            val body = thirdArg<AddSessionAnnotationColumnRequest>()
            val column = MetadataColumnDto(id = 90L, name = body.name, type = body.type, value = body.value)
            serverTable = MetadataTableDto(id = 12L, name = "Bench values", columns = listOf(column))
            SessionAnnotationColumnAddedResponse(column)
        }
        coEvery { h.api.updateSessionAnnotationColumnValue(any(), 31L, 90L, any()) } returns SessionAnnotationMessageResponse("ok")

        h.repository.syncLocallyCreatedTextNote("inst-1", noteClientId)
        for (entry in h.outbox.filter { it.operationType == OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE.wireValue }) {
            h.repository.syncQueuedValue("inst-1", entry.relatedClientId, json.decodeFromString(entry.payloadJson!!))
        }

        assertEquals(31L, h.notes.getValue(noteClientId).serverId)
        coVerify(exactly = 1) {
            h.api.addSessionAnnotationColumn(any(), 31L, AddSessionAnnotationColumnRequest(name = "pH", value = "7.4"))
        }
        coVerify(exactly = 1) {
            h.api.updateSessionAnnotationColumnValue(any(), 31L, 90L, SessionAnnotationColumnValueRequest("7.5"))
        }
        val adopted = h.table(noteClientId)!!
        assertEquals(12L, adopted.id)
        assertEquals(listOf(Triple(90L, "pH", "7.5")), adopted.columns.map { Triple(it.id, it.name, it.value) })
    }

    @Test
    fun `online bench value updates an existing server column of the picked note`() = runTest {
        val h = Harness()
        h.notes["note-1"] = StepAnnotationEntity(
            clientId = "note-1", serverId = 31L, sessionClientId = "sess-1", stepClientId = "",
            annotationText = "Run log", createdAt = 0L
        )
        h.repository.adoptServerTable(
            "inst-1",
            "note-1",
            MetadataTableDto(
                id = 12L,
                name = "Run log",
                columns = listOf(MetadataColumnDto(id = 90L, name = "Temperature", type = "characteristics", value = "20"))
            )
        )
        coEvery { h.api.updateSessionAnnotationColumnValue(any(), 31L, 90L, any()) } returns SessionAnnotationMessageResponse("ok")

        val target = h.repository.recordBenchValue("inst-1", "sess-1", "note-1", "temperature", "4")

        assertEquals("note-1", target)
        assertTrue(h.outbox.isEmpty())
        coVerify(exactly = 1) {
            h.api.updateSessionAnnotationColumnValue(any(), 31L, 90L, SessionAnnotationColumnValueRequest("4"))
        }
        coVerify(exactly = 0) { h.api.createSessionAnnotation(any(), any()) }
        assertEquals(listOf(Triple(90L, "Temperature", "4")), h.table("note-1")!!.columns.map { Triple(it.id, it.name, it.value) })
    }
}
