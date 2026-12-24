package info.proteo.cupcakelims.session.data

import androidx.room.withTransaction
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
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SessionAnnotationRepositoryTest {

    private val notes = mutableMapOf<String, StepAnnotationEntity>()
    private val sessions = mutableMapOf<String, SessionEntity>()
    private val outboxEntries = mutableListOf<OutboxEntity>()
    private val sessionApi = mockk<SessionApi>(relaxed = true)
    private val transcriptionQueue = mockk<TranscriptionQueue>(relaxed = true)
    private lateinit var repo: SessionRepository

    @Before
    fun setUp() {
        val noteDao = mockk<StepAnnotationDao>(relaxed = true)
        coEvery { noteDao.getByClientId(any()) } answers { notes[firstArg()] }
        coEvery { noteDao.upsert(any()) } answers { firstArg<StepAnnotationEntity>().let { notes[it.clientId] = it } }
        coEvery { noteDao.sessionNotes(any()) } answers {
            notes.values.filter { it.sessionClientId == firstArg<String>() && it.stepClientId.isEmpty() }
        }
        coEvery { noteDao.getSessionNoteByServerId(any()) } answers {
            notes.values.firstOrNull { it.serverId == firstArg<Long>() && it.stepClientId.isEmpty() }
        }
        coEvery { noteDao.markUploaded(any(), any()) } answers {
            val id = firstArg<String>()
            notes[id] = notes.getValue(id).copy(serverId = secondArg(), pendingFileName = null)
        }
        coEvery { noteDao.setTranscription(any(), any(), any(), any()) } answers {
            val id = firstArg<String>()
            notes[id] = notes.getValue(id).copy(transcription = secondArg(), transcriptionLanguage = thirdArg(), translation = arg(3))
        }

        val sessionDao = mockk<SessionDao>(relaxed = true)
        coEvery { sessionDao.getByClientId(any()) } answers { sessions[firstArg()] }

        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers { outboxEntries.add(firstArg()) }

        val db = mockk<CupcakeDatabase> {
            every { stepAnnotationDao() } returns noteDao
            every { sessionDao() } returns sessionDao
            every { outboxDao() } returns outboxDao
        }
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { db.withTransaction(any<suspend () -> Any?>()) } coAnswers { secondArg<suspend () -> Any?>().invoke() }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        val pendingFile = File.createTempFile("pending", ".m4a").apply { writeBytes(byteArrayOf(1, 2, 3)); deleteOnExit() }
        val storage = mockk<PendingAnnotationFileStorage>(relaxed = true) {
            every { persist(any(), any(), any(), any()) } answers { "${secondArg<String>()}.${thirdArg<String>()}" }
            every { file(any(), any(), any()) } returns pendingFile
        }

        repo = SessionRepository(
            apiClientProvider = mockk<ApiClientProvider> { every { sessionApi(any()) } returns sessionApi },
            databaseProvider = provider,
            secureTokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" },
            knownInstanceStore = mockk<KnownInstanceStore> {
                every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
            },
            outboxRepository = OutboxRepository(provider),
            protocolRepository = mockk<ProtocolRepository>(relaxed = true),
            pendingAnnotationFileStorage = storage,
            okHttpClient = OkHttpClient(),
            timerAlertScheduler = mockk(relaxed = true),
            benchChecklistStore = mockk(relaxed = true),
            transcriptionQueue = transcriptionQueue
        )
    }

    private fun RequestBody.text(): String = Buffer().also { writeTo(it) }.readUtf8()

    @Test
    fun `offline session audio note is queued then uploads to the session endpoint without server transcription`() = runTest {
        sessions["sess-1"] = SessionEntity(clientId = "sess-1", serverId = null, createdAt = 0L)
        coEvery { transcriptionQueue.hasPendingJob("inst-1", any()) } returns true

        val clientId = repo.createAudioAnnotation("inst-1", "sess-1", "", byteArrayOf(1, 2, 3)).getOrThrow()

        assertEquals("", notes.getValue(clientId).stepClientId)
        assertEquals(listOf(OutboxOperationType.CREATE_FILE_ANNOTATION.wireValue), outboxEntries.map { it.operationType })

        sessions["sess-1"] = SessionEntity(clientId = "sess-1", serverId = 100L, createdAt = 0L)
        val autoTranscribe = slot<RequestBody>()
        coEvery {
            sessionApi.uploadSessionAnnotationFile(any(), any(), any(), capture(autoTranscribe), any(), any(), any())
        } returns AnnotationChunkedUploadResponse(annotationId = 5L, sessionAnnotationId = 77L)

        repo.syncLocallyCreatedFileAnnotation("inst-1", clientId)

        assertEquals("false", autoTranscribe.captured.text())
        assertEquals(77L, notes.getValue(clientId).serverId)
        coVerify(exactly = 0) { sessionApi.uploadStepAnnotationFile(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `session video without a device job asks the server to transcribe`() = runTest {
        sessions["sess-1"] = SessionEntity(clientId = "sess-1", serverId = 100L, createdAt = 0L)
        coEvery { transcriptionQueue.hasPendingJob("inst-1", any()) } returns false
        val autoTranscribe = slot<RequestBody>()
        coEvery {
            sessionApi.uploadSessionAnnotationFile(any(), any(), any(), capture(autoTranscribe), any(), any(), any())
        } returns AnnotationChunkedUploadResponse(annotationId = 6L, sessionAnnotationId = 78L)

        repo.createVideoAnnotation("inst-1", "sess-1", "", byteArrayOf(1), "mp4").getOrThrow()

        assertEquals("true", autoTranscribe.captured.text())
        assertTrue(notes.values.any { it.serverId == 78L && it.annotationType == "video" })
    }

    @Test
    fun `session note transcripts and server requests go to session annotation endpoints`() = runTest {
        notes["note-1"] = StepAnnotationEntity(
            clientId = "note-1", serverId = 77L, sessionClientId = "sess-1", stepClientId = "",
            annotationText = "", annotationType = "audio", createdAt = 0L
        )

        repo.requestServerTranscription("inst-1", "note-1").getOrThrow()
        repo.updateTranscription("inst-1", "note-1", "WEBVTT", "fr-FR", "hello").getOrThrow()

        coVerify(exactly = 1) { sessionApi.requestSessionAnnotationTranscription(any(), 77L) }
        coVerify(exactly = 1) { sessionApi.updateSessionAnnotation(any(), 77L, any()) }
        coVerify(exactly = 0) { sessionApi.requestStepAnnotationTranscription(any(), any()) }
        coVerify(exactly = 0) { sessionApi.updateStepAnnotation(any(), any(), any()) }
        assertEquals("hello", notes.getValue("note-1").translation)
    }

    @Test
    fun `scratching and deleting a session note use the session endpoints`() = runTest {
        notes["note-2"] = StepAnnotationEntity(
            clientId = "note-2", serverId = 79L, sessionClientId = "sess-1", stepClientId = "",
            annotationText = "", annotationType = "image", createdAt = 0L
        )

        repo.setStepAnnotationScratched("inst-1", "note-2", true).getOrThrow()
        repo.deleteStepAnnotation("inst-1", "note-2").getOrThrow()

        coVerify(exactly = 1) { sessionApi.updateSessionAnnotation(any(), 79L, any()) }
        coVerify(exactly = 1) { sessionApi.deleteSessionAnnotation(any(), 79L) }
        coVerify(exactly = 0) { sessionApi.deleteStepAnnotation(any(), any()) }
    }
}
