package info.proteo.cupcakelims.bench.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchBLEGATTParserTest {

    @Test
    fun parsesHealthThermometerCelsiusAndFahrenheit() {
        val celsiusBytes = byteArrayOf(0x00, 0x72, 0x01, 0x00, 0xFF.toByte())
        val celsius = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.TEMPERATURE_MEASUREMENT_CHAR,
            data = celsiusBytes,
            deviceName = "LabTemp Pro"
        ).firstOrNull()
        assertNotNull(celsius)
        assertEquals("°C", celsius!!.unit)
        assertEquals(37.0, celsius.value, 0.01)
        assertEquals(BenchBLEInstrumentCategory.THERMOMETER, celsius.category)
        assertEquals("37.0 °C", celsius.formattedValue)

        val fahrenheitBytes = byteArrayOf(0x01, 0xDA.toByte(), 0x03, 0x00, 0xFF.toByte())
        val fahrenheit = BenchBLEGATTParser.parseCharacteristic(
            uuid = "2A1C",
            data = fahrenheitBytes,
            deviceName = "LabTemp Pro"
        ).firstOrNull()
        assertNotNull(fahrenheit)
        assertEquals("°F", fahrenheit!!.unit)
        assertEquals(98.6, fahrenheit.value, 0.01)
    }

    @Test
    fun parsesEnvironmentalSensingCharacteristics() {
        val temp = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.ESS_TEMPERATURE_CHAR,
            data = byteArrayOf(0x96.toByte(), 0x09),
            deviceName = "Incubator Sensor"
        ).firstOrNull()
        assertNotNull(temp)
        assertEquals(24.54, temp!!.value, 0.001)
        assertEquals("°C", temp.unit)

        val hum = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.ESS_HUMIDITY_CHAR,
            data = byteArrayOf(0xDC.toByte(), 0x13),
            deviceName = "Incubator Sensor"
        ).firstOrNull()
        assertNotNull(hum)
        assertEquals(50.84, hum!!.value, 0.001)
        assertEquals("%RH", hum.unit)

        val press = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.ESS_PRESSURE_CHAR,
            data = byteArrayOf(0x78, 0x70, 0x0F, 0x00),
            deviceName = "Incubator Sensor"
        ).firstOrNull()
        assertNotNull(press)
        assertEquals(101.1832, press!!.value, 0.001)
        assertEquals("kPa", press.unit)
    }

    @Test
    fun parsesWeightScaleSIAndImperial() {
        val siGrams = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.WEIGHT_MEASUREMENT_CHAR,
            data = byteArrayOf(0x00, 0x64, 0x00),
            deviceName = "BLE Scale"
        ).firstOrNull()
        assertNotNull(siGrams)
        assertEquals("g", siGrams!!.unit)
        assertEquals(500.0, siGrams.value, 0.001)

        val siKg = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.WEIGHT_MEASUREMENT_CHAR,
            data = byteArrayOf(0x00, 0x90.toByte(), 0x01),
            deviceName = "BLE Scale"
        ).firstOrNull()
        assertNotNull(siKg)
        assertEquals("kg", siKg!!.unit)
        assertEquals(2.0, siKg.value, 0.001)

        val lb = BenchBLEGATTParser.parseCharacteristic(
            uuid = BenchBLEGATTUUIDs.WEIGHT_MEASUREMENT_CHAR,
            data = byteArrayOf(0x01, 0xF4.toByte(), 0x01),
            deviceName = "BLE Scale"
        ).firstOrNull()
        assertNotNull(lb)
        assertEquals("lb", lb!!.unit)
        assertEquals(5.0, lb.value, 0.001)
    }

    @Test
    fun parsesSerialInstruments() {
        val stableBalance = BenchBLEGATTParser.parseSerialLine("S S     12.3456 g", "BLE Balance (UART)").firstOrNull()
        assertNotNull(stableBalance)
        assertEquals(BenchBLEInstrumentCategory.BALANCE, stableBalance!!.category)
        assertEquals(12.3456, stableBalance.value, 0.0001)
        assertEquals("g", stableBalance.unit)
        assertTrue(stableBalance.isStable)

        val unstableBalance = BenchBLEGATTParser.parseSerialLine("S D     12.3450 g", "BLE Balance (UART)").firstOrNull()
        assertNotNull(unstableBalance)
        assertFalse(unstableBalance!!.isStable)

        val altBalance = BenchBLEGATTParser.parseSerialLine("ST,+0012.34 g", "BLE Scale (UART)").firstOrNull()
        assertNotNull(altBalance)
        assertTrue(altBalance!!.isStable)
        assertEquals(12.34, altBalance.value, 0.001)

        val phProbe = BenchBLEGATTParser.parseSerialLine("pH 7.42, 23.4 C", "BLE pH/Temp Sensor")
        assertEquals(2, phProbe.size)
        assertEquals(BenchBLEInstrumentCategory.PH_METER, phProbe[0].category)
        assertEquals("pH 7.42", phProbe[0].formattedValue)
        assertEquals(BenchBLEInstrumentCategory.THERMOMETER, phProbe[1].category)
        assertEquals("23.4 °C", phProbe[1].formattedValue)

        val pipette = BenchBLEGATTParser.parseSerialLine("VOL 250.0 uL", "BLE Pipette (UART)").firstOrNull()
        assertNotNull(pipette)
        assertEquals(BenchBLEInstrumentCategory.PIPETTE, pipette!!.category)
        assertEquals("µL", pipette.unit)
        assertEquals("250.0 µL", pipette.formattedValue)
    }

    @Test
    fun reassemblesFragmentedSerialLines() {
        val accumulator = BenchBLELineAccumulator()
        assertTrue(accumulator.append("S S     ".toByteArray()).isEmpty())
        val firstBatch = accumulator.append("0.2450 g\r\nS S ".toByteArray())
        assertEquals(listOf("S S     0.2450 g"), firstBatch)
        val secondBatch = accumulator.append("    0.2500 g\r\n".toByteArray())
        assertEquals(listOf("S S     0.2500 g"), secondBatch)
    }

    @Test
    fun formatsSessionNotesAndCSV() {
        val t0 = 1_700_000_000_000L
        val t1 = t0 + 2_500L
        val r1 = BenchBLEReading(
            timestampMillis = t0,
            deviceName = "BLE pH/Temp Sensor",
            category = BenchBLEInstrumentCategory.PH_METER,
            label = "pH",
            value = 7.40,
            unit = "pH",
            isStable = true,
            rawPayload = "pH 7.40"
        )
        val r2 = BenchBLEReading(
            timestampMillis = t1,
            deviceName = "BLE pH/Temp Sensor",
            category = BenchBLEInstrumentCategory.PH_METER,
            label = "pH",
            value = 7.44,
            unit = "pH",
            isStable = false,
            rawPayload = "US pH 7.44"
        )

        val snap = BenchBLESessionFormatter.formatSnapshotNote(listOf(r1, r2))
        assertEquals("[BLE · BLE pH/Temp Sensor] pH 7.40, pH 7.44 (unstable)", snap)

        val stream = BenchBLESessionFormatter.formatContinuousLogNote("BLE pH/Temp Sensor", listOf(r1, r2))
        assertEquals("[BLE Stream · BLE pH/Temp Sensor] pH: pH 7.44 (min 7.40, max 7.44, n=2)", stream)

        val csv = BenchBLESessionFormatter.exportCSV(listOf(r1, r2))
        assertTrue(csv.startsWith("elapsed_s,timestamp_iso,device,label,value,unit,stable,raw\n"))
        assertTrue(csv.contains("0.00,"))
        assertTrue(csv.contains("2.50,"))
        assertTrue(csv.contains(",BLE pH/Temp Sensor,pH,7.44,pH,false,US pH 7.44"))
    }
}
