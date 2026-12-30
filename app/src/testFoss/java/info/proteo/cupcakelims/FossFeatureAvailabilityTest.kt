package info.proteo.cupcakelims

import info.proteo.cupcakelims.bench.data.BenchSLMContext
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.bench.data.StubOnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.StubWakeWordDetector
import info.proteo.cupcakelims.bench.data.TesseractOcrBackend
import info.proteo.cupcakelims.storage.data.ZxingBarcodeScanner
import info.proteo.cupcakelims.transcription.data.StubTranslator
import info.proteo.cupcakelims.wear.StubWatchSync
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FossFeatureAvailabilityTest {

    @Test
    fun `FOSS barcode scanner and OCR backend report available`() {
        assertTrue(ZxingBarcodeScanner().isAvailable)
        assertTrue(TesseractOcrBackend(mockk(relaxed = true)).isAvailable)
    }

    @Test
    fun `removed Play features report unavailable and behave safely`() = runTest {
        val translator = StubTranslator()
        assertFalse(translator.isAvailable)
        assertTrue(translator.translateToEnglish("bonjour", "fr").isFailure)

        val watchSync = StubWatchSync()
        assertFalse(watchSync.isAvailable)
        assertTrue(watchSync.pinnedSessionIds.value.isEmpty())
        assertFalse(watchSync.isPinned("session-1"))
        watchSync.togglePinned("session-1")
        assertTrue(watchSync.pinnedSessionIds.value.isEmpty())

        val slm = StubOnDeviceLanguageModel()
        assertFalse(slm.isAvailable)
        val parsed = slm.parseNarration(
            "pH was 7.42, starting 15 minute incubation on ice.",
            BenchSLMContext()
        )
        assertFalse(parsed.proposal.isEmpty)

        val wakeWord = StubWakeWordDetector()
        assertFalse(wakeWord.isAvailable)
        assertFalse(wakeWord.hasRecordPermission())
        assertFalse(wakeWord.isArmed.value)
        assertFalse(wakeWord.isPaused.value)
        assertNull(wakeWord.lastError.value)
        wakeWord.start("Hey Cupcake", BenchWakeWordSensitivity.NORMAL_LAB) {}
        assertFalse(wakeWord.isArmed.value)
        wakeWord.pause()
        wakeWord.resume()
        wakeWord.stop()
    }
}
