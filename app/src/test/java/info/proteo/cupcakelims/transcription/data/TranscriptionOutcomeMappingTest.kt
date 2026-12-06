package info.proteo.cupcakelims.transcription.data

import info.proteo.cupcakelims.session.data.WebVTTFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptionOutcomeMappingTest {

    private fun webVttFor(result: TranscriptionResult, clipDuration: Double): String =
        if (result.segments.isNotEmpty()) {
            WebVTTFormatter.format(result.segments)
        } else {
            WebVTTFormatter.formatSingleCue(result.text, clipDuration)
        }

    @Test
    fun `word timings become time aligned cues`() {
        val result = TranscriptionResult(
            text = "Add buffer. Then wait.",
            languageCode = "en-US",
            isOnDevice = true,
            segments = listOf(
                TranscriptionSegment("Add", 0.0, 0.4),
                TranscriptionSegment("buffer.", 0.4, 0.4),
                TranscriptionSegment("Then", 0.9, 0.3),
                TranscriptionSegment("wait.", 1.2, 0.4)
            )
        )
        val cues = WebVTTFormatter.parse(webVttFor(result, clipDuration = 30.0))
        assertEquals(2, cues.size)
        assertEquals("Add buffer.", cues[0].text)
        assertEquals(0.0, cues[0].start, 1e-9)
        assertEquals(0.8, cues[0].end, 1e-9)
    }

    @Test
    fun `a transcript without timings becomes one cue spanning the clip`() {
        val result = TranscriptionResult(
            text = "no timings here",
            languageCode = "en-US",
            isOnDevice = true,
            segments = emptyList()
        )
        val cues = WebVTTFormatter.parse(webVttFor(result, clipDuration = 42.5))
        assertEquals(1, cues.size)
        assertEquals("no timings here", cues[0].text)
        assertEquals(0.0, cues[0].start, 1e-9)
        assertEquals(42.5, cues[0].end, 1e-9)
    }

    private class ScriptedEngine(
        private val responses: List<Result<TranscriptionResult>>
    ) : TranscriptionEngine {
        val vocabulariesSeen = mutableListOf<List<String>>()
        private var callIndex = 0

        override val kind = TranscriptionEngineKind.DEVICE
        override suspend fun supportsOnDeviceRecognition(languageCode: String) = true
        override suspend fun transcribe(
            file: java.io.File,
            languageCode: String,
            vocabulary: List<String>
        ): TranscriptionResult {
            vocabulariesSeen.add(vocabulary)
            return responses[callIndex++].getOrThrow()
        }
    }

    private fun result(text: String) = TranscriptionResult(text, "en-US", true, emptyList())

    @Test
    fun `a primed pass that recognizes nothing is retried once without vocabulary`() = runBlocking {
        val engine = ScriptedEngine(
            listOf(
                Result.failure(TranscriptionError.Failed("No speech was recognized.")),
                Result.success(result("ask not what your country"))
            )
        )
        val vocabulary = listOf("Tris-HCl", "SDS")

        var outcome = runPipeline(engine, vocabulary)

        assertTrue(outcome is TranscriptionOutcome.OnDevice)
        outcome as TranscriptionOutcome.OnDevice
        assertTrue("fallback should be flagged", outcome.usedUnprimedFallback)
        assertEquals(2, engine.vocabulariesSeen.size)
        assertEquals(vocabulary, engine.vocabulariesSeen[0])
        assertEquals(emptyList<String>(), engine.vocabulariesSeen[1])
    }

    @Test
    fun `a successful primed pass is not retried`() = runBlocking {
        val engine = ScriptedEngine(listOf(Result.success(result("clean transcript"))))
        val outcome = runPipeline(engine, listOf("Tris-HCl"))

        assertTrue(outcome is TranscriptionOutcome.OnDevice)
        assertTrue(!(outcome as TranscriptionOutcome.OnDevice).usedUnprimedFallback)
        assertEquals(1, engine.vocabulariesSeen.size)
    }

    @Test
    fun `both passes failing defers to the server`() = runBlocking {
        val engine = ScriptedEngine(
            listOf(
                Result.failure(TranscriptionError.Failed("No speech was recognized.")),
                Result.failure(TranscriptionError.Failed("No speech was recognized."))
            )
        )
        val outcome = runPipeline(engine, listOf("Tris-HCl"))

        assertTrue(outcome is TranscriptionOutcome.DeferredToServer)
        assertEquals(SERVER_FALLBACK_MESSAGE, (outcome as TranscriptionOutcome.DeferredToServer).reason)
        assertEquals(2, engine.vocabulariesSeen.size)
    }

    @Test
    fun `an empty vocabulary is never retried a second time`() = runBlocking {
        val engine = ScriptedEngine(listOf(Result.failure(TranscriptionError.Failed("nope"))))
        val outcome = runPipeline(engine, emptyList())

        assertTrue(outcome is TranscriptionOutcome.DeferredToServer)
        assertEquals(1, engine.vocabulariesSeen.size)
    }

    private suspend fun runPipeline(
        engine: TranscriptionEngine,
        vocabulary: List<String>
    ): TranscriptionOutcome = transcribeWithUnprimedRetry(
        engine, java.io.File("unused"), "en-US", vocabulary, clipDuration = 1.0
    )

    @Test
    fun `the server fallback message is the exact iOS wording`() {
        assertEquals(
            "This device couldn't transcribe the recording. It'll be transcribed automatically once uploaded.",
            SERVER_FALLBACK_MESSAGE
        )
    }

    @Test
    fun `every transcription error carries a user readable message`() {
        val errors = listOf(
            TranscriptionError.PermissionDenied,
            TranscriptionError.RecognizerUnavailable,
            TranscriptionError.LanguageUnavailable,
            TranscriptionError.Failed("boom")
        )
        errors.forEach { error ->
            assertTrue("blank message for $error", !error.message.isNullOrBlank())
        }
    }

    @Test
    fun `deferred outcome carries a reason and on-device outcome carries the transcript`() {
        val deferred: TranscriptionOutcome = TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
        assertTrue(deferred is TranscriptionOutcome.DeferredToServer)
        assertEquals(SERVER_FALLBACK_MESSAGE, (deferred as TranscriptionOutcome.DeferredToServer).reason)

        val onDevice: TranscriptionOutcome =
            TranscriptionOutcome.OnDevice(webVtt = "WEBVTT\n", plainText = "hello", languageCode = "ja-JP")
        val cast = onDevice as TranscriptionOutcome.OnDevice
        assertEquals("hello", cast.plainText)
        assertEquals("ja-JP", cast.languageCode)
    }
}
