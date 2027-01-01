package info.proteo.cupcakelims.transcription.queue

import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.TranscriptionOutcome
import info.proteo.cupcakelims.transcription.data.TranscriptionSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptionQueueProcessorTest {

    private class FakeStore(jobs: List<TranscriptionJobEntity>) : TranscriptionQueueStore {
        val jobs = jobs.associateBy { it.annotationClientId }.toMutableMap()

        override suspend fun next(instanceId: String?) =
            jobs.values.sortedWith(compareBy({ it.createdAt }, { it.annotationClientId })).firstOrNull()

        override suspend fun markRunning(instanceId: String?, job: TranscriptionJobEntity) {
            jobs[job.annotationClientId] = job.copy(state = TranscriptionJobState.RUNNING.name, attempts = job.attempts + 1)
        }

        override suspend fun markRetry(instanceId: String?, job: TranscriptionJobEntity, error: String?) {
            jobs[job.annotationClientId] = job.copy(state = TranscriptionJobState.QUEUED.name, lastError = error, createdAt = 1_000)
        }

        override suspend fun isPending(instanceId: String?, annotationClientId: String) = jobs.containsKey(annotationClientId)

        override suspend fun remove(instanceId: String?, annotationClientId: String) {
            jobs.remove(annotationClientId)
        }

        override suspend fun pendingCount(instanceId: String?) = jobs.size
    }

    private data class Applied(val clientId: String, val transcript: String, val language: String, val translation: String?)

    private fun job(id: String, createdAt: Long, language: String = "fr-FR", translate: Boolean = false, attempts: Int = 0) =
        TranscriptionJobEntity(
            annotationClientId = id,
            audioFileName = "$id.m4a",
            languageCode = language,
            engineKind = TranscriptionEngineKind.WHISPER.name,
            vocabularyJson = "[]",
            spokenFormsJson = "{}",
            translateToEnglish = translate,
            clipDurationSeconds = 8.0,
            attempts = attempts,
            createdAt = createdAt
        )

    private fun onDevice(text: String, language: String = "fr-FR") =
        TranscriptionOutcome.OnDevice("WEBVTT\n\n00:00.000 --> 00:08.000\n$text", text, language)

    @Test
    fun drainsJobsOldestFirstAndAppliesEachTranscript() = runTest {
        val store = FakeStore(listOf(job("second", 20), job("first", 10)))
        val transcribed = mutableListOf<String>()
        val applied = mutableListOf<Applied>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { transcribed += it.annotationClientId; onDevice("note ${it.annotationClientId}") },
            translate = { _, _ -> null },
            applyTranscript = { id, vtt, language, translation -> applied += Applied(id, vtt, language, translation); true },
            requestServerTranscription = { error("not expected") }
        ).drain(null)

        assertEquals(listOf("first", "second"), transcribed)
        assertEquals(listOf("first", "second"), applied.map { it.clientId })
        assertTrue(applied.first().transcript.contains("note first"))
        assertTrue(store.jobs.isEmpty())
    }

    @Test
    fun aJobWaitingForItsModelStaysQueuedWithoutUsingAnAttempt() = runTest {
        val store = FakeStore(listOf(job("first", 10), job("second", 20)))
        val transcribed = mutableListOf<String>()
        val waiting = TranscriptionQueueProcessor(
            queue = store,
            transcribe = { transcribed += it.annotationClientId; TranscriptionOutcome.WaitingForModel },
            translate = { _, _ -> null },
            applyTranscript = { _, _, _, _ -> error("not expected") },
            requestServerTranscription = { error("not expected") }
        ).drain(null)

        assertTrue(waiting)
        assertEquals(listOf("first"), transcribed)
        assertEquals(setOf("first", "second"), store.jobs.keys)
        assertEquals(0, store.jobs.getValue("first").attempts)
        assertEquals(TranscriptionQueueProcessor.WAITING_FOR_MODEL, store.jobs.getValue("first").lastError)
    }

    @Test
    fun theJobStaysQueuedUntilItsTranscriptIsWritten() = runTest {
        val store = FakeStore(listOf(job("note", 1)))
        var pendingWhileApplying = false
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { onDevice("texte") },
            translate = { _, _ -> null },
            applyTranscript = { id, _, _, _ -> pendingWhileApplying = store.isPending(null, id); true },
            requestServerTranscription = { }
        ).drain(null)

        assertTrue(pendingWhileApplying)
        assertTrue(store.jobs.isEmpty())
    }

    @Test
    fun withoutATextTranslatorTheRecordingIsTranslatedByASecondWhisperPass() = runTest {
        val store = FakeStore(listOf(job("fr", 1, translate = true), job("en", 2, language = "en-US", translate = true), job("plain", 3)))
        val recordingPasses = mutableListOf<String>()
        val applied = mutableListOf<Applied>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { if (it.languageCode.startsWith("en")) onDevice("hello", "en-US") else onDevice("bonjour") },
            translate = { _, _ -> null },
            translateRecording = { job, language -> recordingPasses += "${job.annotationClientId}:$language"; "WEBVTT\n\n00:00.000 --> 00:08.000\nhello" },
            applyTranscript = { id, transcript, language, translation -> applied += Applied(id, transcript, language, translation); true },
            requestServerTranscription = { error("not expected") }
        ).drain(null)

        assertEquals(listOf("fr:fr-FR"), recordingPasses)
        val french = applied.first { it.clientId == "fr" }
        assertTrue(french.transcript.contains("bonjour"))
        assertTrue(french.translation!!.contains("hello"))
        assertNull(applied.first { it.clientId == "plain" }.translation)
    }

    @Test
    fun aTextTranslationSkipsTheSecondWhisperPass() = runTest {
        val store = FakeStore(listOf(job("fr", 1, translate = true)))
        var recordingPasses = 0
        val applied = mutableListOf<Applied>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { onDevice("bonjour") },
            translate = { _, _ -> "hello" },
            translateRecording = { _, _ -> recordingPasses += 1; null },
            applyTranscript = { id, transcript, language, translation -> applied += Applied(id, transcript, language, translation); true },
            requestServerTranscription = { error("not expected") }
        ).drain(null)

        assertEquals(0, recordingPasses)
        assertTrue(applied.single().translation!!.contains("hello"))
    }

    @Test
    fun translatesOnlyWhenRequestedAndTheSpeechIsNotEnglish() = runTest {
        val store = FakeStore(listOf(job("fr", 1, translate = true), job("en", 2, language = "en-US", translate = true), job("plain", 3)))
        val translated = mutableListOf<String>()
        val applied = mutableMapOf<String, String?>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { onDevice("texte ${it.annotationClientId}", it.languageCode) },
            translate = { text, _ -> translated += text; "English text" },
            applyTranscript = { id, _, _, translation -> applied[id] = translation; true },
            requestServerTranscription = { }
        ).drain(null)

        assertEquals(listOf("texte fr"), translated)
        assertTrue(applied.getValue("fr")!!.contains("English text"))
        assertNull(applied.getValue("en"))
        assertNull(applied.getValue("plain"))
    }

    @Test
    fun aJobCancelledWhileRunningIsNotApplied() = runTest {
        val store = FakeStore(listOf(job("note", 1)))
        val applied = mutableListOf<String>()
        val server = mutableListOf<String>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { store.remove(null, it.annotationClientId); onDevice("late") },
            translate = { _, _ -> null },
            applyTranscript = { id, _, _, _ -> applied += id; true },
            requestServerTranscription = { server += it }
        ).drain(null)

        assertTrue(applied.isEmpty())
        assertTrue(server.isEmpty())
    }

    @Test
    fun deferredOutcomeFallsBackToTheServer() = runTest {
        val store = FakeStore(listOf(job("note", 1)))
        val server = mutableListOf<String>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { TranscriptionOutcome.DeferredToServer("no model") },
            translate = { _, _ -> null },
            applyTranscript = { _, _, _, _ -> error("not expected") },
            requestServerTranscription = { server += it }
        ).drain(null)

        assertEquals(listOf("note"), server)
        assertTrue(store.jobs.isEmpty())
    }

    @Test
    fun aFailingJobIsRetriedOnceThenHandedToTheServer() = runTest {
        val store = FakeStore(listOf(job("broken", 1), job("fine", 2)))
        val attempts = mutableListOf<String>()
        val server = mutableListOf<String>()
        val applied = mutableListOf<String>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = {
                attempts += it.annotationClientId
                if (it.annotationClientId == "broken") throw IllegalStateException("decoder crashed")
                onDevice("ok")
            },
            translate = { _, _ -> null },
            applyTranscript = { id, _, _, _ -> applied += id; true },
            requestServerTranscription = { server += it }
        ).drain(null)

        assertEquals(listOf("broken", "fine", "broken"), attempts)
        assertEquals(listOf("fine"), applied)
        assertEquals(listOf("broken"), server)
        assertTrue(store.jobs.isEmpty())
    }

    @Test
    fun aJobThatAlreadyCrashedTheAppIsNotRunAgain() = runTest {
        val store = FakeStore(listOf(job("note", 1, attempts = TranscriptionQueueProcessor.MAX_ATTEMPTS)))
        val server = mutableListOf<String>()
        TranscriptionQueueProcessor(
            queue = store,
            transcribe = { error("must not run") },
            translate = { _, _ -> null },
            applyTranscript = { _, _, _, _ -> error("not expected") },
            requestServerTranscription = { server += it }
        ).drain(null)

        assertEquals(listOf("note"), server)
    }

    @Test
    fun theTermSnapshotSurvivesPersistence() {
        val snapshot = TranscriptionSnapshot(
            engineKind = TranscriptionEngineKind.WHISPER,
            languageCode = "fr-FR",
            vocabulary = listOf("RAB8A", "SDS-PAGE", "Quote \"x\""),
            spokenForms = mapOf("rab eight a" to "RAB8A")
        )
        val job = TranscriptionQueue.jobFor("note", "note.m4a", TranscriptionJobRequest(snapshot, true, 8.0))

        assertEquals(snapshot, TranscriptionQueue.snapshotOf(job))
        assertTrue(job.translateToEnglish)
        assertEquals(TranscriptionJobState.QUEUED.name, job.state)
    }

    @Test
    fun aCorruptSnapshotStillTranscribesWithoutTerms() {
        val job = job("note", 1).copy(vocabularyJson = "not json", engineKind = "GONE")
        val snapshot = TranscriptionQueue.snapshotOf(job)

        assertEquals(TranscriptionEngineKind.WHISPER, snapshot.engineKind)
        assertTrue(snapshot.vocabulary.isEmpty())
    }
}
