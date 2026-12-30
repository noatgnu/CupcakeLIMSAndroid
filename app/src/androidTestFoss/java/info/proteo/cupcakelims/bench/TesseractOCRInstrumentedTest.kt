package info.proteo.cupcakelims.bench

import android.graphics.BitmapFactory
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.bench.data.BenchOCRInstrumentPreset
import info.proteo.cupcakelims.bench.data.TesseractModelStore
import info.proteo.cupcakelims.bench.data.TextRecognizer
import info.proteo.cupcakelims.bench.ui.BenchOCRCaptureDialog
import info.proteo.cupcakelims.bench.ui.BenchOCRCaptureMode
import info.proteo.cupcakelims.bench.ui.BenchOCRTestHooks
import info.proteo.cupcakelims.core.network.ForceOfflineController
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TesseractOCRInstrumentedTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Inject
    lateinit var tesseractModelStore: TesseractModelStore

    @Inject
    lateinit var textRecognizer: TextRecognizer

    @Inject
    lateinit var forceOfflineController: ForceOfflineController

    private val testContext get() = InstrumentationRegistry.getInstrumentation().context
    private val targetContext get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        hiltRule.inject()
        forceOfflineController.setForceOffline(false)
    }

    @After
    fun tearDown() {
        forceOfflineController.setForceOffline(false)
        BenchOCRTestHooks.staticFixtureFile = null
        BenchOCRTestHooks.streamFixtureFile = null
    }

    private fun loadFixtureBitmap(name: String) =
        testContext.assets.open("ocr_fixtures/$name").use { BitmapFactory.decodeStream(it) }

    private fun copyFixtureToCache(name: String): File {
        val out = File(targetContext.cacheDir, "tesseract_test_$name")
        testContext.assets.open("ocr_fixtures/$name").use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    @Test
    fun tesseractDownloadsPinnedModelLoadsNativeAndReadsFixedLabelFixtures() = runBlocking {
        tesseractModelStore.modelFile().delete()
        assertFalse(tesseractModelStore.isModelReady())

        val downloaded = tesseractModelStore.ensureModelReady()
        assertTrue(downloaded.exists())
        assertTrue(tesseractModelStore.isModelReady())
        assertTrue(textRecognizer.isAvailable)

        val balanceBmp = loadFixtureBitmap("balance_static.png")
        val balance = textRecognizer.recognize(balanceBmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs())
        assertEquals(1, balance.size)
        assertEquals("raw=${balance[0].rawText}", 0.2458, balance[0].value ?: 0.0, 1e-4)
        assertEquals("raw=${balance[0].rawText}", "g", balance[0].unit)

        val proof = textRecognizer.cropProofJpeg(balanceBmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs()[0])
        assertTrue(proof.size > 1000)
        balanceBmp.recycle()

        val phBmp = loadFixtureBitmap("ph_temp_static.png")
        val ph = textRecognizer.recognize(phBmp, BenchOCRInstrumentPreset.PH_METER.defaultROIs())
        assertEquals(2, ph.size)
        assertEquals("raw=${ph[0].rawText}", 7.42, ph[0].value ?: 0.0, 1e-2)
        assertEquals("raw=${ph[1].rawText}", 24.8, ph[1].value ?: 0.0, 1e-1)
        phBmp.recycle()

        val segBmp = loadFixtureBitmap("sevenseg_balance_static.png")
        val seg = textRecognizer.recognize(segBmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs())
        segBmp.recycle()
        assertEquals(1, seg.size)
        assertEquals("raw=${seg[0].rawText}", 0.2458, seg[0].value ?: 0.0, 1e-4)
    }

    @Test
    fun tesseractOfflineWithoutModelFailsFastAndShowsErrorInDialog() {
        tesseractModelStore.modelFile().delete()
        assertFalse(tesseractModelStore.isModelReady())
        forceOfflineController.setForceOffline(true)

        val backendFailure = runBlocking {
            val bmp = loadFixtureBitmap("balance_static.png")
            try {
                runCatching {
                    textRecognizer.recognize(bmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs())
                }.exceptionOrNull()
            } finally {
                bmp.recycle()
            }
        }
        assertTrue("Expected IOException when offline without model, got $backendFailure", backendFailure is IOException)
        assertEquals(TesseractModelStore.DOWNLOAD_NEEDED_MESSAGE, backendFailure?.message)

        val staticFixture = copyFixtureToCache("balance_static.png")
        BenchOCRTestHooks.staticFixtureFile = staticFixture

        composeRule.setContent {
            BenchOCRCaptureDialog(
                initialMode = BenchOCRCaptureMode.STATIC_DISPLAY,
                initialPreset = BenchOCRInstrumentPreset.BALANCE,
                onSpeak = {},
                onSaveStatic = { _, _, _ -> },
                onSaveStream = { _, _, _ -> },
                onDismiss = {}
            )
        }

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("bench_ocr_read_display").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("bench_ocr_read_display").performScrollTo().performClick()

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText(TesseractModelStore.DOWNLOAD_NEEDED_MESSAGE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasText(TesseractModelStore.DOWNLOAD_NEEDED_MESSAGE)).assertExists()
        assertEquals(0, composeRule.onAllNodesWithTag("bench_ocr_save_static").fetchSemanticsNodes().size)
    }
}
