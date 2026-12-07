package info.proteo.cupcakelims.bench

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.bench.data.BenchMLKitOCREngine
import info.proteo.cupcakelims.bench.data.BenchOCREmitMode
import info.proteo.cupcakelims.bench.data.BenchOCRInstrumentPreset
import info.proteo.cupcakelims.bench.data.BenchOCRStreamRecorder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BenchMLKitOCRInstrumentedTest {
    private val testContext get() = InstrumentationRegistry.getInstrumentation().context
    private val targetContext get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun loadFixtureBitmap(name: String) =
        testContext.assets.open("ocr_fixtures/$name").use { BitmapFactory.decodeStream(it) }

    private fun copyFixtureToCache(name: String): File {
        val out = File(targetContext.cacheDir, "ocr_test_$name")
        testContext.assets.open("ocr_fixtures/$name").use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    @Test
    fun mlKitReadsStaticSyntheticInstrumentFixtures() = runBlocking {
        val balanceBmp = loadFixtureBitmap("balance_static.png")
        val balance = BenchMLKitOCREngine.recognize(balanceBmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs())
        assertEquals(1, balance.size)
        assertEquals("raw=${balance[0].rawText}", 0.2458, balance[0].value ?: 0.0, 1e-4)
        assertEquals("raw=${balance[0].rawText}", "g", balance[0].unit)

        val proof = BenchMLKitOCREngine.cropProofJpeg(balanceBmp, BenchOCRInstrumentPreset.BALANCE.defaultROIs()[0])
        assertTrue(proof.size > 1000)
        balanceBmp.recycle()

        val phBmp = loadFixtureBitmap("ph_temp_static.png")
        val ph = BenchMLKitOCREngine.recognize(phBmp, BenchOCRInstrumentPreset.PH_METER.defaultROIs())
        assertEquals(2, ph.size)
        assertEquals("raw=${ph[0].rawText}", 7.42, ph[0].value ?: 0.0, 1e-2)
        assertEquals("raw=${ph[0].rawText}", "pH", ph[0].unit)
        assertEquals("raw=${ph[1].rawText}", 24.8, ph[1].value ?: 0.0, 1e-1)
        assertEquals("raw=${ph[1].rawText}", "°C", ph[1].unit)
        phBmp.recycle()

        val ledBmp = loadFixtureBitmap("led_incubator_static.png")
        val led = BenchMLKitOCREngine.recognize(ledBmp, BenchOCRInstrumentPreset.INCUBATOR.defaultROIs())
        assertEquals(2, led.size)
        assertEquals("raw=${led[0].rawText}", 37.0, led[0].value ?: 0.0, 1e-1)
        assertEquals("raw=${led[0].rawText}", "°C", led[0].unit)
        assertEquals("raw=${led[1].rawText}", 5.0, led[1].value ?: 0.0, 1e-1)
        assertEquals("raw=${led[1].rawText}", "% CO2", led[1].unit)
        ledBmp.recycle()

        val nanoBmp = loadFixtureBitmap("nanodrop_static.png")
        val nano = BenchMLKitOCREngine.recognize(nanoBmp, BenchOCRInstrumentPreset.SPECTROPHOTOMETER.defaultROIs())
        assertEquals(2, nano.size)
        assertEquals("raw=${nano[0].rawText}", 0.642, nano[0].value ?: 0.0, 1e-3)
        assertEquals("raw=${nano[0].rawText}", "OD600", nano[0].unit)
        assertEquals("raw=${nano[1].rawText}", 412.5, nano[1].value ?: 0.0, 1e-1)
        assertEquals("raw=${nano[1].rawText}", "ng/µL", nano[1].unit)
        nanoBmp.recycle()
    }

    @Test
    fun mlKitReadsTitrationStreamVideoAndFiltersFlicker() = runBlocking {
        val file = copyFixtureToCache("titration_ph_20s.mp4")
        val result = BenchMLKitOCREngine.recognizeVideoFile(
            file = file,
            rois = BenchOCRInstrumentPreset.PH_METER.defaultROIs(),
            intervalSeconds = 2.0,
            emitMode = BenchOCREmitMode.ON_CHANGE_ONLY,
            consensusBurstFrames = 3,
            burstStepSeconds = 0.12
        )
        assertTrue(BenchOCRStreamRecorder.isOCRVTT(result.vtt))
        assertFalse("Flicker leaked into VTT:\n${result.vtt}", result.vtt.contains("8.88"))
        assertFalse("Flicker leaked into VTT:\n${result.vtt}", result.vtt.contains("99.9"))
        assertEquals("cues=${result.cues}", 5, result.cues.size)
        assertEquals("pH: 7.42 | Temp: 24.8 °C", result.cues[0].text)
        assertEquals("pH: 7.10 | Temp: 24.8 °C", result.cues[1].text)
        assertEquals("pH: 6.45 | Temp: 24.9 °C", result.cues[2].text)
        assertEquals("pH: 5.80 | Temp: 24.9 °C", result.cues[3].text)
        assertEquals("pH: 5.50 | Temp: 25.0 °C", result.cues[4].text)
    }

    @Test
    fun mlKitReadsBalanceStreamAndMergesSteadyHold() = runBlocking {
        val file = copyFixtureToCache("balance_mass_20s.mp4")
        val result = BenchMLKitOCREngine.recognizeVideoFile(
            file = file,
            rois = BenchOCRInstrumentPreset.BALANCE.defaultROIs(),
            intervalSeconds = 2.0,
            emitMode = BenchOCREmitMode.ON_CHANGE_ONLY
        )
        assertEquals("cues=${result.cues}", 3, result.cues.size)
        assertEquals("0.0000 g", result.cues[0].text)
        assertEquals("0.6215 g", result.cues[1].text)
        assertEquals("1.2540 g", result.cues[2].text)
        assertTrue(result.cues[2].end >= 18.0)
    }

    @Test
    fun mlKitReadsSevenSegmentDisplays() = runBlocking {
        val roi = BenchOCRInstrumentPreset.BALANCE.defaultROIs()

        val lcdBmp = loadFixtureBitmap("sevenseg_balance_static.png")
        val lcd = BenchMLKitOCREngine.recognize(lcdBmp, roi)
        lcdBmp.recycle()
        assertEquals(1, lcd.size)
        assertEquals("raw=${lcd[0].rawText}", 0.2458, lcd[0].value ?: 0.0, 1e-4)
        assertEquals("raw=${lcd[0].rawText}", "g", lcd[0].unit)

        val ledBmp = loadFixtureBitmap("sevenseg_waterbath_static.png")
        val led = BenchMLKitOCREngine.recognize(ledBmp, roi)
        ledBmp.recycle()
        assertEquals(1, led.size)
        assertEquals("raw=${led[0].rawText}", 37.5, led[0].value ?: 0.0, 1e-1)
        assertEquals("raw=${led[0].rawText}", "°C", led[0].unit)
    }

    @Test
    fun mlKitHandlesMultipleBlurrinessLevels() = runBlocking {
        val roi = BenchOCRInstrumentPreset.BALANCE.defaultROIs()

        val crispBmp = loadFixtureBitmap("balance_static.png")
        val crisp = BenchMLKitOCREngine.recognize(crispBmp, roi)
        crispBmp.recycle()
        assertEquals(0.2458, crisp[0].value ?: 0.0, 1e-4)
        assertFalse(crisp[0].isBlurry)

        val mildBmp = loadFixtureBitmap("balance_blur_mild.png")
        val mild = BenchMLKitOCREngine.recognize(mildBmp, roi)
        mildBmp.recycle()
        assertEquals("mild raw=${mild[0].rawText}", 0.2458, mild[0].value ?: 0.0, 1e-4)
        assertEquals("mild raw=${mild[0].rawText}", "g", mild[0].unit)

        val modBmp = loadFixtureBitmap("balance_blur_moderate.png")
        val mod = BenchMLKitOCREngine.recognize(modBmp, roi)
        modBmp.recycle()
        assertEquals("moderate raw=${mod[0].rawText}", 0.2458, mod[0].value ?: 0.0, 1e-4)
        assertEquals("moderate raw=${mod[0].rawText}", "g", mod[0].unit)

        val heavyBmp = loadFixtureBitmap("balance_blur_heavy.png")
        val heavy = BenchMLKitOCREngine.recognize(heavyBmp, roi)
        heavyBmp.recycle()
        assertTrue("heavy sharpness=${heavy[0].sharpnessScore}", heavy[0].isBlurry)
        assertTrue(crisp[0].sharpnessScore > mild[0].sharpnessScore)
        assertTrue(mild[0].sharpnessScore > mod[0].sharpnessScore)
        assertTrue(mod[0].sharpnessScore > heavy[0].sharpnessScore)

        val segMildBmp = loadFixtureBitmap("sevenseg_blur_mild.png")
        val segMild = BenchMLKitOCREngine.recognize(segMildBmp, roi)
        segMildBmp.recycle()
        assertEquals(1, segMild.size)
        assertEquals("sevenseg_blur_mild raw=${segMild[0].rawText}", 0.2458, segMild[0].value ?: 0.0, 1e-4)

        val segModBmp = loadFixtureBitmap("sevenseg_blur_moderate.png")
        val segMod = BenchMLKitOCREngine.recognize(segModBmp, roi)
        segModBmp.recycle()
        assertEquals(1, segMod.size)
        assertEquals("sevenseg_blur_moderate raw=${segMod[0].rawText}", 37.5, segMod[0].value ?: 0.0, 1e-1)
        assertEquals("sevenseg_blur_moderate raw=${segMod[0].rawText}", "°C", segMod[0].unit)
    }

    @Test
    fun mlKitReadsBlurredSevenSegmentStreamVideoAndFiltersFlicker() = runBlocking {
        val file = copyFixtureToCache("sevenseg_waterbath_15s.mp4")
        val result = BenchMLKitOCREngine.recognizeVideoFile(
            file = file,
            rois = BenchOCRInstrumentPreset.BALANCE.defaultROIs(),
            intervalSeconds = 2.5,
            emitMode = BenchOCREmitMode.ON_CHANGE_ONLY,
            consensusBurstFrames = 3,
            burstStepSeconds = 0.12
        )
        assertFalse("Flicker leaked into VTT:\n${result.vtt}", result.vtt.contains("88.8"))
        val values = result.cues.mapNotNull { info.proteo.cupcakelims.bench.data.BenchOCRParser.parse(it.text).value }
        assertTrue("cues=${result.cues}", 25.0 in values)
        assertTrue("cues=${result.cues}", 31.5 in values)
        assertTrue("cues=${result.cues}", 37.5 in values)
    }
}
