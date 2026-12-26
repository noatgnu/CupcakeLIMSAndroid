package info.proteo.cupcakelims.job.data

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
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class JobNotesRepositoryTest {

    private val notes = mutableMapOf<String, JobNoteEntity>()
    private val jobs = mutableMapOf<String, JobEntity>()
    private val outboxEntries = mutableListOf<OutboxEntity>()
    private val api = mockk<JobApi>(relaxed = true)
    private val transcriptionQueue = mockk<TranscriptionQueue>(relaxed = true)
    private lateinit var repo: JobNotesRepository

    @Before
    fun setUp() {
        val noteDao = mockk<JobNoteDao>(relaxed = true)
        coEvery { noteDao.getByClientId(any()) } answers { notes[firstArg()] }
        coEvery { noteDao.upsert(any()) } answers { firstArg<JobNoteEntity>().let { notes[it.clientId] = it } }
        coEvery { noteDao.forJob(any()) } answers { notes.values.filter { it.jobClientId == firstArg<String>() } }
        coEvery { noteDao.getByAnnotationServerId(any()) } answers { notes.values.firstOrNull { it.annotationServerId == firstArg<Long>() } }
        coEvery { noteDao.deleteByClientIds(any()) } answers { firstArg<List<String>>().forEach { notes.remove(it) } }
        coEvery { noteDao.markUploaded(any(), any()) } answers {
            val id = firstArg<String>()
            notes[id] = notes.getValue(id).copy(serverId = secondArg(), pendingFileName = null)
        }
        coEvery { noteDao.setTranscription(any(), any(), any(), any(), any()) } answers {
            val id = firstArg<String>()
            notes[id] = notes.getValue(id).copy(transcription = secondArg(), transcriptionLanguage = thirdArg(), translation = arg(3), transcribed = arg(4))
        }
        val jobDao = mockk<JobDao>(relaxed = true)
        coEvery { jobDao.getByClientId(any()) } answers { jobs[firstArg()] }
        val outboxDao = mockk<OutboxDao>(relaxed = true)
        coEvery { outboxDao.maxSequence() } answers { outboxEntries.maxOfOrNull { it.sequence } }
        coEvery { outboxDao.insert(any()) } answers { outboxEntries.add(firstArg()) }
        coEvery { outboxDao.deleteByRelatedClientId(any()) } answers { outboxEntries.removeAll { it.relatedClientId == firstArg<String>() } }

        val db = mockk<CupcakeDatabase> {
            every { jobNoteDao() } returns noteDao
            every { jobDao() } returns jobDao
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
        repo = JobNotesRepository(
            apiClientProvider = mockk<ApiClientProvider> { every { jobApi(any()) } returns api },
            databaseProvider = provider,
            secureTokenStore = mockk<SecureTokenStore> { every { deviceToken("inst-1") } returns "tok" },
            knownInstanceStore = mockk<KnownInstanceStore> {
                every { instances } returns flowOf(listOf(KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")))
            },
            outboxRepository = OutboxRepository(provider),
            pendingAnnotationFileStorage = storage,
            transcriptionQueue = transcriptionQueue
        )
    }

    private fun job(serverId: Long?) = JobEntity(clientId = "job-1", serverId = serverId, createdAt = 0L, updatedAt = 0L)

    private fun RequestBody.text(): String = Buffer().also { writeTo(it) }.readUtf8()

    @Test
    fun `text note on an unsynced job waits in the outbox then posts with the chosen role`() = runTest {
        jobs["job-1"] = job(null)

        val clientId = repo.addTextNote("inst-1", "job-1", "  Rack B  ", JobNoteRole.USER).getOrThrow()

        assertEquals("Rack B", notes.getValue(clientId).annotationText)
        assertEquals(listOf(OutboxOperationType.CREATE_JOB_TEXT_NOTE.wireValue), outboxEntries.map { it.operationType })
        coVerify(exactly = 0) { api.createJobNote(any(), any()) }

        jobs["job-1"] = job(3L)
        val body = slot<CreateJobNoteRequest>()
        coEvery { api.createJobNote(any(), capture(body)) } returns JobNoteDto(
            id = 40L, instrumentJob = 3L, annotation = 90L, annotationText = "Rack B", role = "user",
            annotationUser = "testuser", canEdit = true, canDelete = true
        )
        repo.syncLocallyCreatedTextNote("inst-1", clientId)

        assertEquals(3L, body.captured.instrumentJob)
        assertEquals("user", body.captured.role)
        assertEquals("Rack B", body.captured.annotationData.annotation)
        val saved = notes.getValue(clientId)
        assertEquals(40L, saved.serverId)
        assertEquals(90L, saved.annotationServerId)
        assertEquals("testuser", saved.authorUsername)
    }

    @Test
    fun `text note without a role choice lets the server decide`() = runTest {
        jobs["job-1"] = job(3L)
        val body = slot<CreateJobNoteRequest>()
        coEvery { api.createJobNote(any(), capture(body)) } returns JobNoteDto(id = 41L, instrumentJob = 3L, role = "staff")

        val clientId = repo.addTextNote("inst-1", "job-1", "Ran on the Exploris", null).getOrThrow()

        assertNull(body.captured.role)
        assertEquals("staff", notes.getValue(clientId).role)
        assertTrue(outboxEntries.isEmpty())
    }

    @Test
    fun `recording with a queued device transcript uploads without server transcription then saves the transcript`() = runTest {
        jobs["job-1"] = job(3L)
        coEvery { transcriptionQueue.hasPendingJob("inst-1", any()) } returns true
        val auto = slot<RequestBody>()
        val role = slot<RequestBody>()
        coEvery { api.uploadJobNoteFile(any(), any(), any(), capture(auto), any(), any(), capture(role), any()) } returns
            JobNoteUploadResponse(annotationId = 91L, instrumentJobAnnotationId = 42L)
        coEvery { api.getJobNote(any(), 42L) } returns JobNoteDto(id = 42L, instrumentJob = 3L, annotation = 91L, annotationType = "audio", role = "staff")

        val clientId = repo.addFileNote("inst-1", "job-1", byteArrayOf(1, 2, 3), "m4a", "audio", JobNoteRole.STAFF).getOrThrow()

        assertEquals("false", auto.captured.text())
        assertEquals("staff", role.captured.text())
        assertEquals(42L, notes.getValue(clientId).serverId)
        assertNull(notes.getValue(clientId).pendingFileName)

        val patch = slot<UpdateJobNoteTranscriptionRequest>()
        coEvery { api.updateJobNoteTranscription(any(), 42L, capture(patch)) } returns JobNoteDto(id = 42L, instrumentJob = 3L)
        repo.updateTranscription("inst-1", clientId, "le surnageant", "fr", null).getOrThrow()

        assertEquals("le surnageant", patch.captured.annotationData.transcription)
        assertEquals("fr", patch.captured.annotationData.language)
        assertTrue(notes.getValue(clientId).transcribed)
    }

    @Test
    fun `recording without a device transcript asks the server to transcribe`() = runTest {
        jobs["job-1"] = job(3L)
        coEvery { transcriptionQueue.hasPendingJob("inst-1", any()) } returns false
        val auto = slot<RequestBody>()
        coEvery { api.uploadJobNoteFile(any(), any(), any(), capture(auto), any(), any(), any(), any()) } returns
            JobNoteUploadResponse(annotationId = 92L, instrumentJobAnnotationId = 43L)

        repo.addFileNote("inst-1", "job-1", byteArrayOf(1), "m4a", "audio", null).getOrThrow()

        assertEquals("true", auto.captured.text())
    }

    @Test
    fun `device transcript for a note that is not uploaded yet stays local until upload`() = runTest {
        jobs["job-1"] = job(null)
        val clientId = repo.addFileNote("inst-1", "job-1", byteArrayOf(1), "m4a", "audio", null).getOrThrow()

        repo.updateTranscription("inst-1", clientId, "bonjour", "fr", null).getOrThrow()

        coVerify(exactly = 0) { api.updateJobNoteTranscription(any(), any(), any()) }
        assertEquals("bonjour", notes.getValue(clientId).transcription)
        assertEquals(listOf(OutboxOperationType.CREATE_JOB_FILE_NOTE.wireValue), outboxEntries.map { it.operationType })
    }

    @Test
    fun `refresh keeps unsynced notes, drops ones deleted on the server and skips bookings`() = runTest {
        jobs["job-1"] = job(3L)
        notes["local"] = JobNoteEntity(clientId = "local", jobClientId = "job-1", annotationText = "Pending", createdAt = 1L)
        notes["gone"] = JobNoteEntity(clientId = "gone", serverId = 7L, jobClientId = "job-1", createdAt = 1L)
        notes["kept"] = JobNoteEntity(clientId = "kept", serverId = 8L, jobClientId = "job-1", annotationText = "Old", createdAt = 1L)
        coEvery { api.listJobNotes(any(), 3L, any()) } returns PaginatedResponse(
            count = 2,
            results = listOf(
                JobNoteDto(id = 8L, instrumentJob = 3L, annotationText = "Edited", scratched = true, canEdit = true),
                JobNoteDto(id = 9L, instrumentJob = 3L, annotationType = "booking")
            )
        )

        repo.refresh("inst-1", "job-1").getOrThrow()

        assertEquals(setOf("local", "kept"), notes.keys)
        assertEquals("Edited", notes.getValue("kept").annotationText)
        assertTrue(notes.getValue("kept").scratched)
    }

    @Test
    fun `deleting an unsynced note removes it and its queued upload without calling the server`() = runTest {
        jobs["job-1"] = job(null)
        val clientId = repo.addTextNote("inst-1", "job-1", "Draft", null).getOrThrow()

        repo.delete("inst-1", clientId).getOrThrow()

        assertTrue(notes.isEmpty())
        assertTrue(outboxEntries.isEmpty())
        coVerify(exactly = 0) { api.deleteJobNote(any(), any()) }
    }

    @Test
    fun `transcription event refreshes the matching note by annotation id`() = runTest {
        notes["n"] = JobNoteEntity(clientId = "n", serverId = 44L, annotationServerId = 95L, jobClientId = "job-1", annotationType = "audio", createdAt = 1L)
        coEvery { api.getJobNote(any(), 44L) } returns JobNoteDto(
            id = 44L, instrumentJob = 3L, annotation = 95L, annotationType = "audio", transcribed = true, transcription = "WEBVTT\n\nok"
        )

        assertTrue(repo.refreshTranscription("inst-1", 95L))
        assertEquals("WEBVTT\n\nok", notes.getValue("n").transcription)
        assertTrue(repo.refreshTranscription("inst-1", 999L).not())
    }
}
