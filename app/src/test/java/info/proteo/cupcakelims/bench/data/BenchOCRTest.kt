package info.proteo.cupcakelims.bench.data

import info.proteo.cupcakelims.session.data.WebVTTFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchOCRTest {
    @Test
    fun parsesNumericReadingsAndRepairsTyposAndHomoglyphs() {
        val balance = BenchOCRParser.parse("O.2458 g", roiLabel = "Mass")
        assertEquals(0.2458, balance.value ?: 0.0, 1e-6)
        assertEquals("0.2458", balance.formattedValue)
        assertEquals("g", balance.unit)
        assertEquals("0.2458 g", balance.displayString)

        val ph = BenchOCRParser.parse("7,42 \u0440H", roiLabel = "pH")
        assertEquals(7.42, ph.value ?: 0.0, 1e-6)
        assertEquals("pH", ph.unit)
        assertEquals("7.42 pH", ph.displayString)

        val temp = BenchOCRParser.parse("37.O C", roiLabel = "Temp")
        assertEquals(37.0, temp.value ?: 0.0, 1e-6)
        assertEquals("°C", temp.unit)

        val co2 = BenchOCRParser.parse("S.0 % C02", roiLabel = "CO2")
        assertEquals(5.0, co2.value ?: 0.0, 1e-6)
        assertEquals("% CO2", co2.unit)
        assertEquals("5.0 % CO2", co2.displayString)

        val od = BenchOCRParser.parse("OD600: 0.642", roiLabel = "OD600")
        assertEquals(0.642, od.value ?: 0.0, 1e-6)
        assertEquals("OD600", od.unit)
        assertEquals("OD600 0.642", od.displayString)

        val conc = BenchOCRParser.parse("412.5 ng/uL", roiLabel = "Conc")
        assertEquals(412.5, conc.value ?: 0.0, 1e-6)
        assertEquals("ng/µL", conc.unit)
    }

    @Test
    fun consensusFilterRejectsSingleFlickerFrame() {
        val good1 = listOf(
            BenchOCRParser.parse("6.45 pH", roiLabel = "pH", confidence = 0.94f),
            BenchOCRParser.parse("24.9 °C", roiLabel = "Temp", confidence = 0.92f)
        )
        val flicker = listOf(
            BenchOCRParser.parse("8.88 pH", roiLabel = "pH", confidence = 0.99f),
            BenchOCRParser.parse("99.9 °C", roiLabel = "Temp", confidence = 0.99f)
        )
        val good2 = listOf(
            BenchOCRParser.parse("6.45 pH", roiLabel = "pH", confidence = 0.91f),
            BenchOCRParser.parse("24.9 °C", roiLabel = "Temp", confidence = 0.90f)
        )
        val resolved = BenchOCRConsensusFilter.resolve(listOf(good1, flicker, good2))
        assertEquals(2, resolved.size)
        assertEquals("6.45 pH", resolved[0].displayString)
        assertEquals("24.9 °C", resolved[1].displayString)
    }

    @Test
    fun streamRecorderMergesOnChangeAndExportsCSV() {
        val recorder = BenchOCRStreamRecorder(
            BenchOCRStreamRecorder.Configuration(
                recordingMode = BenchOCRRecordingMode.STANDARD_VIDEO,
                emitMode = BenchOCREmitMode.ON_CHANGE_ONLY,
                intervalSeconds = 2.0,
                startTimeMillis = 1_765_108_800_000L,
                roiLabels = listOf("pH", "Temp")
            )
        )
        val r1 = listOf(
            BenchOCRParser.parse("7.42 pH", roiLabel = "pH"),
            BenchOCRParser.parse("24.8 °C", roiLabel = "Temp")
        )
        val r2 = listOf(
            BenchOCRParser.parse("7.10 pH", roiLabel = "pH"),
            BenchOCRParser.parse("24.8 °C", roiLabel = "Temp")
        )
        recorder.appendSample(0.0, r1)
        recorder.appendSample(2.0, r1)
        recorder.appendSample(4.0, r2)

        assertEquals(2, recorder.cues.size)
        assertEquals(0.0, recorder.cues[0].start, 1e-6)
        assertEquals(4.0, recorder.cues[0].end, 1e-6)
        assertEquals("pH: 7.42 | Temp: 24.8 °C", recorder.cues[0].text)

        val vtt = recorder.buildWebVTT()
        assertTrue(BenchOCRStreamRecorder.isOCRVTT(vtt))
        assertFalse(BenchOCRStreamRecorder.isOCRVTT("WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nHello"))
        val reparsed = WebVTTFormatter.parse(vtt)
        assertEquals(2, reparsed.size)
        assertEquals("pH: 7.42 | Temp: 24.8 °C", reparsed[0].text)

        val csv = BenchOCRStreamRecorder.exportCSV(vtt)
        val lines = csv.lines()
        assertEquals(3, lines.size)
        assertEquals("start_s,end_s,pH,Temp", lines[0])
        assertEquals("0.000,4.000,7.42,24.8 °C", lines[1])
        assertEquals("4.000,6.000,7.10,24.8 °C", lines[2])
    }

    @Test
    fun parsesOCRVoiceCommands() {
        assertEquals(BenchCommand.ReadDisplay("balance"), BenchCommandParser.parse("Read balance"))
        assertEquals(BenchCommand.ReadDisplay("ph"), BenchCommandParser.parse("Read pH"))
        assertEquals(BenchCommand.ReadDisplay("temperature"), BenchCommandParser.parse("Read temperature"))
        assertEquals(BenchCommand.ReadDisplay(null), BenchCommandParser.parse("Read display"))
        assertEquals(BenchCommand.OpenOCRStream(null), BenchCommandParser.parse("Start OCR stream"))
        assertEquals(BenchCommand.OpenOCRStream("ph"), BenchCommandParser.parse("Record pH"))
    }

    @Test
    fun aDegreeSignWithoutAScaleLetterIsRecordedAsDegrees() {
        assertEquals("°", BenchOCRParser.parse("37.5°", roiLabel = "Temp").unit)
        assertEquals("°", BenchOCRParser.parse("37.5°%", roiLabel = "Temp").unit)
        assertEquals("°C", BenchOCRParser.parse("37.5 °C", roiLabel = "Temp").unit)
        assertEquals("°F", BenchOCRParser.parse("98.6 °F", roiLabel = "Temp").unit)
        assertEquals("%", BenchOCRParser.parse("5.0 %", roiLabel = "CO2").unit)
    }
}
