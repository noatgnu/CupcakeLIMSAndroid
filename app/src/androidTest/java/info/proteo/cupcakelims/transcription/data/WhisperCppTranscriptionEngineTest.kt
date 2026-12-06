package info.proteo.cupcakelims.transcription.data

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class WhisperCppTranscriptionEngineTest {

    private lateinit var modelStore: WhisperModelStore
    private lateinit var engine: WhisperCppTranscriptionEngine
    private lateinit var sample: File

    @Before
    fun setUp() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        modelStore = WhisperModelStore(appContext, okhttp3.OkHttpClient())
        engine = WhisperCppTranscriptionEngine(modelStore)

        val instrumentationContext = InstrumentationRegistry.getInstrumentation().context
        sample = File(appContext.cacheDir, "jfk.wav")
        instrumentationContext.assets.open("jfk.wav").use { input ->
            sample.outputStream().use { output -> input.copyTo(output) }
        }
    }

    @Test
    fun theNativeLibraryLoads() {
        assertTrue("libcupcake_whisper.so failed to load", WhisperNative.ensureLoaded())
    }

    @Test
    fun transcribesKnownSpeechWithADownloadedModel() = runTest {
        assumeTrue("no Whisper model downloaded on this device", modelStore.firstDownloadedFor("en-US") != null)

        val result = engine.transcribe(sample, "en-US", vocabulary = emptyList())

        val text = result.text.lowercase()
        assertTrue("unexpected transcript: ${result.text}", text.contains("ask not what your country"))
        assertTrue("unexpected transcript: ${result.text}", text.contains("what you can do for your country"))
        assertTrue(result.isOnDevice)
        assertEquals("en-US", result.languageCode)
        assertTrue("expected timed segments", result.segments.isNotEmpty())
        assertTrue("segments should carry timings", result.segments.first().duration > 0.0)
    }

    @Test
    fun withoutADownloadedModelItFailsInsteadOfReturningNothing() = runTest {
        assumeTrue("a model is downloaded, so this path cannot be exercised", modelStore.firstDownloadedFor("en-US") == null)
        val error = runCatching { engine.transcribe(sample, "en-US", emptyList()) }.exceptionOrNull()
        assertTrue("expected TranscriptionError but was $error", error is TranscriptionError)
    }
}
