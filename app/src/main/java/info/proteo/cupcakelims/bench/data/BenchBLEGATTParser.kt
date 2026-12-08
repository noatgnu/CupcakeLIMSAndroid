package info.proteo.cupcakelims.bench.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.pow

enum class BenchBLEInstrumentCategory(val displayName: String) {
    BALANCE("Balance"),
    PH_METER("pH Meter"),
    THERMOMETER("Thermometer"),
    PIPETTE("Smart Pipette"),
    ENVIRONMENTAL("Environmental Sensor"),
    GENERIC("BLE Lab Sensor")
}

data class BenchBLEReading(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val deviceName: String,
    val category: BenchBLEInstrumentCategory,
    val label: String,
    val value: Double,
    val unit: String,
    val isStable: Boolean = true,
    val rawPayload: String
) {
    val formattedValue: String
        get() {
            val formattedNumber = BenchBLEGATTParser.formatNumber(value, unit)
            return when {
                unit == "pH" -> "pH $formattedNumber"
                unit.isEmpty() -> formattedNumber
                else -> "$formattedNumber $unit"
            }
        }
}

object BenchBLEGATTUUIDs {
    const val CLIENT_CHARACTERISTIC_CONFIG = "00002902-0000-1000-8000-00805F9B34FB"

    const val HEALTH_THERMOMETER_SERVICE = "00001809-0000-1000-8000-00805F9B34FB"
    const val TEMPERATURE_MEASUREMENT_CHAR = "00002A1C-0000-1000-8000-00805F9B34FB"

    const val ENVIRONMENTAL_SENSING_SERVICE = "0000181A-0000-1000-8000-00805F9B34FB"
    const val ESS_TEMPERATURE_CHAR = "00002A6E-0000-1000-8000-00805F9B34FB"
    const val ESS_HUMIDITY_CHAR = "00002A6F-0000-1000-8000-00805F9B34FB"
    const val ESS_PRESSURE_CHAR = "00002A6D-0000-1000-8000-00805F9B34FB"

    const val WEIGHT_SCALE_SERVICE = "0000181D-0000-1000-8000-00805F9B34FB"
    const val WEIGHT_MEASUREMENT_CHAR = "00002A9D-0000-1000-8000-00805F9B34FB"

    const val NORDIC_UART_SERVICE = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
    const val NORDIC_UART_RX_CHAR = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
    const val NORDIC_UART_TX_CHAR = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"

    const val HM10_SERIAL_SERVICE = "0000FFE0-0000-1000-8000-00805F9B34FB"
    const val HM10_SERIAL_CHAR = "0000FFE1-0000-1000-8000-00805F9B34FB"

    const val MICROCHIP_UART_SERVICE = "49535343-FE7D-4AE5-8FA9-9FAFD205E455"
    const val MICROCHIP_UART_TX_CHAR = "49535343-1E4D-4BD9-BA61-23C647249616"
    const val MICROCHIP_UART_RX_CHAR = "49535343-8841-43F4-A8D4-ECBE34729BB3"

    val knownServiceUUIDs: List<String> = listOf(
        HEALTH_THERMOMETER_SERVICE,
        ENVIRONMENTAL_SENSING_SERVICE,
        WEIGHT_SCALE_SERVICE,
        NORDIC_UART_SERVICE,
        HM10_SERIAL_SERVICE,
        MICROCHIP_UART_SERVICE
    )

    val serialNotifyCharacteristics: Set<String> = setOf(
        NORDIC_UART_TX_CHAR,
        HM10_SERIAL_CHAR,
        MICROCHIP_UART_TX_CHAR
    )

    val serialWriteCharacteristics: Set<String> = setOf(
        NORDIC_UART_RX_CHAR,
        HM10_SERIAL_CHAR,
        MICROCHIP_UART_RX_CHAR
    )

    fun normalizeUUID(raw: String): String {
        val upper = raw.trim().uppercase(Locale.US)
        if (upper.length == 4) {
            return "0000$upper-0000-1000-8000-00805F9B34FB"
        }
        return upper
    }

    fun profileDisplayName(serviceUUIDs: List<String>): String? {
        val normalized = serviceUUIDs.map { normalizeUUID(it) }.toSet()
        return when {
            WEIGHT_SCALE_SERVICE in normalized -> "BLE Weight Scale"
            HEALTH_THERMOMETER_SERVICE in normalized -> "BLE Thermometer"
            ENVIRONMENTAL_SENSING_SERVICE in normalized -> "Environmental Sensor"
            NORDIC_UART_SERVICE in normalized -> "Nordic UART Instrument"
            HM10_SERIAL_SERVICE in normalized -> "BLE Serial Adapter"
            MICROCHIP_UART_SERVICE in normalized -> "Transparent UART Instrument"
            else -> null
        }
    }
}

class BenchBLELineAccumulator {
    private val buffer = StringBuilder()

    fun append(data: ByteArray): List<String> {
        if (data.isEmpty()) return emptyList()
        val chunk = data.toString(Charsets.UTF_8)
        if (chunk.isEmpty()) return emptyList()
        buffer.append(chunk)
        val current = buffer.toString()
        if ('\n' !in current && '\r' !in current) {
            val trimmed = current.trim()
            if (trimmed.length >= 4 && BenchBLEGATTParser.parseSerialLine(trimmed, "").isNotEmpty()) {
                buffer.clear()
                return listOf(trimmed)
            }
            if (buffer.length > 512) {
                val tail = current.takeLast(256)
                buffer.clear()
                buffer.append(tail)
            }
            return emptyList()
        }
        val normalized = current.replace("\r\n", "\n").replace("\r", "\n")
        val parts = normalized.split("\n")
        return if (normalized.endsWith("\n")) {
            buffer.clear()
            parts.map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            buffer.clear()
            buffer.append(parts.last())
            parts.dropLast(1).map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    fun reset() {
        buffer.clear()
    }
}

object BenchBLEGATTParser {
    private val phPrefixRegex = Regex(
        """(?:^|\b)pH\s*[:=]?\s*([+-]?\d+(?:\.\d+)?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val valueUnitRegex = Regex(
        """([+-]?\s*\d+(?:\.\d+)?)\s*(µg|μg|ug|mg|kg|g|µL|μL|uL|mL|L|pH|mV|°C|°F|C|F|%RH|%|kPa|hPa|rpm|µS/cm|uS/cm|mS/cm)(?=\b|$|\s|,|;)""",
        RegexOption.IGNORE_CASE
    )

    fun parseCharacteristic(
        uuid: String,
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): List<BenchBLEReading> {
        return when (BenchBLEGATTUUIDs.normalizeUUID(uuid)) {
            BenchBLEGATTUUIDs.TEMPERATURE_MEASUREMENT_CHAR ->
                listOfNotNull(parseHealthThermometer(data, deviceName, timestampMillis))
            BenchBLEGATTUUIDs.ESS_TEMPERATURE_CHAR ->
                listOfNotNull(parseESSTemperature(data, deviceName, timestampMillis))
            BenchBLEGATTUUIDs.ESS_HUMIDITY_CHAR ->
                listOfNotNull(parseESSHumidity(data, deviceName, timestampMillis))
            BenchBLEGATTUUIDs.ESS_PRESSURE_CHAR ->
                listOfNotNull(parseESSPressure(data, deviceName, timestampMillis))
            BenchBLEGATTUUIDs.WEIGHT_MEASUREMENT_CHAR ->
                listOfNotNull(parseWeightScale(data, deviceName, timestampMillis))
            else -> {
                val line = data.toString(Charsets.UTF_8)
                parseSerialLine(line, deviceName, timestampMillis)
            }
        }
    }

    fun parseHealthThermometer(
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): BenchBLEReading? {
        if (data.size < 5) return null
        val isFahrenheit = (data[0].toInt() and 0x01) != 0
        val temp = decodeIEEE11073Float(data[1], data[2], data[3], data[4]) ?: return null
        return BenchBLEReading(
            timestampMillis = timestampMillis,
            deviceName = deviceName,
            category = BenchBLEInstrumentCategory.THERMOMETER,
            label = "Temperature",
            value = temp,
            unit = if (isFahrenheit) "°F" else "°C",
            isStable = true,
            rawPayload = data.toHexPayload()
        )
    }

    fun parseESSTemperature(
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): BenchBLEReading? {
        if (data.size < 2) return null
        val raw = ((data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)).toShort()
        if (raw == Short.MIN_VALUE) return null
        val celsius = raw.toDouble() * 0.01
        return BenchBLEReading(
            timestampMillis = timestampMillis,
            deviceName = deviceName,
            category = BenchBLEInstrumentCategory.ENVIRONMENTAL,
            label = "Temperature",
            value = celsius,
            unit = "°C",
            isStable = true,
            rawPayload = data.toHexPayload()
        )
    }

    fun parseESSHumidity(
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): BenchBLEReading? {
        if (data.size < 2) return null
        val raw = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        if (raw == 0xFFFF) return null
        val rh = raw.toDouble() * 0.01
        return BenchBLEReading(
            timestampMillis = timestampMillis,
            deviceName = deviceName,
            category = BenchBLEInstrumentCategory.ENVIRONMENTAL,
            label = "Humidity",
            value = rh,
            unit = "%RH",
            isStable = true,
            rawPayload = data.toHexPayload()
        )
    }

    fun parseESSPressure(
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): BenchBLEReading? {
        if (data.size < 4) return null
        val raw = (data[0].toLong() and 0xFFL) or
            ((data[1].toLong() and 0xFFL) shl 8) or
            ((data[2].toLong() and 0xFFL) shl 16) or
            ((data[3].toLong() and 0xFFL) shl 24)
        val kpa = raw.toDouble() * 0.0001
        return BenchBLEReading(
            timestampMillis = timestampMillis,
            deviceName = deviceName,
            category = BenchBLEInstrumentCategory.ENVIRONMENTAL,
            label = "Pressure",
            value = kpa,
            unit = "kPa",
            isStable = true,
            rawPayload = data.toHexPayload()
        )
    }

    fun parseWeightScale(
        data: ByteArray,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): BenchBLEReading? {
        if (data.size < 3) return null
        val isImperial = (data[0].toInt() and 0x01) != 0
        val raw = (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
        if (raw == 0xFFFF) return null
        if (isImperial) {
            val lbs = raw.toDouble() * 0.01
            return BenchBLEReading(
                timestampMillis = timestampMillis,
                deviceName = deviceName,
                category = BenchBLEInstrumentCategory.BALANCE,
                label = "Mass",
                value = lbs,
                unit = "lb",
                isStable = true,
                rawPayload = data.toHexPayload()
            )
        }
        val kg = raw.toDouble() * 0.005
        val useGrams = kg < 1.0
        return BenchBLEReading(
            timestampMillis = timestampMillis,
            deviceName = deviceName,
            category = BenchBLEInstrumentCategory.BALANCE,
            label = "Mass",
            value = if (useGrams) kg * 1000.0 else kg,
            unit = if (useGrams) "g" else "kg",
            isStable = true,
            rawPayload = data.toHexPayload()
        )
    }

    fun parseSerialLine(
        rawLine: String,
        deviceName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): List<BenchBLEReading> {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return emptyList()

        val upper = trimmed.uppercase(Locale.US)
        val isUnstable = upper.startsWith("S D ") ||
            upper.startsWith("US,") ||
            upper.startsWith("US ") ||
            upper.contains("UNSTABLE") ||
            upper.contains("DYNAMIC")
        val isStable = !isUnstable

        val segments = trimmed
            .replace(';', ',')
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val readings = mutableListOf<BenchBLEReading>()
        for (segment in segments) {
            parseSingleSerialSegment(segment, trimmed, deviceName, isStable, timestampMillis)?.let {
                readings.add(it)
            }
        }
        if (readings.isEmpty()) {
            parseSingleSerialSegment(trimmed, trimmed, deviceName, isStable, timestampMillis)?.let {
                readings.add(it)
            }
        }
        return readings
    }

    private fun parseSingleSerialSegment(
        segment: String,
        fullRaw: String,
        deviceName: String,
        isStable: Boolean,
        timestampMillis: Long
    ): BenchBLEReading? {
        phPrefixRegex.find(segment)?.let { match ->
            val value = match.groupValues[1].toDoubleOrNull()
            if (value != null && value in 0.0..14.5) {
                return BenchBLEReading(
                    timestampMillis = timestampMillis,
                    deviceName = deviceName,
                    category = BenchBLEInstrumentCategory.PH_METER,
                    label = "pH",
                    value = value,
                    unit = "pH",
                    isStable = isStable,
                    rawPayload = fullRaw
                )
            }
        }

        valueUnitRegex.find(segment)?.let { match ->
            val cleanedNum = match.groupValues[1].replace(" ", "")
            val value = cleanedNum.toDoubleOrNull() ?: return null
            val rawUnit = match.groupValues[2]
            val (canonicalUnit, category, label) = canonicalizeUnit(rawUnit, segment)
            return BenchBLEReading(
                timestampMillis = timestampMillis,
                deviceName = deviceName,
                category = category,
                label = label,
                value = value,
                unit = canonicalUnit,
                isStable = isStable,
                rawPayload = fullRaw
            )
        }
        return null
    }

    private fun canonicalizeUnit(raw: String, contextSegment: String): Triple<String, BenchBLEInstrumentCategory, String> {
        return when (raw.lowercase(Locale.US)) {
            "µg", "μg", "ug" -> Triple("µg", BenchBLEInstrumentCategory.BALANCE, "Mass")
            "mg" -> Triple("mg", BenchBLEInstrumentCategory.BALANCE, "Mass")
            "g" -> Triple("g", BenchBLEInstrumentCategory.BALANCE, "Mass")
            "kg" -> Triple("kg", BenchBLEInstrumentCategory.BALANCE, "Mass")
            "µl", "μl", "ul" -> Triple("µL", BenchBLEInstrumentCategory.PIPETTE, "Volume")
            "ml" -> Triple("mL", BenchBLEInstrumentCategory.PIPETTE, "Volume")
            "l" -> Triple("L", BenchBLEInstrumentCategory.PIPETTE, "Volume")
            "ph" -> Triple("pH", BenchBLEInstrumentCategory.PH_METER, "pH")
            "mv" -> Triple("mV", BenchBLEInstrumentCategory.PH_METER, "Potential")
            "°c", "c" -> Triple("°C", BenchBLEInstrumentCategory.THERMOMETER, "Temperature")
            "°f", "f" -> Triple("°F", BenchBLEInstrumentCategory.THERMOMETER, "Temperature")
            "%rh", "%" -> {
                val lowerCtx = contextSegment.lowercase(Locale.US)
                val isHumidity = "rh" in lowerCtx || "hum" in lowerCtx
                Triple(if (isHumidity) "%RH" else "%", BenchBLEInstrumentCategory.ENVIRONMENTAL, if (isHumidity) "Humidity" else "Level")
            }
            "kpa" -> Triple("kPa", BenchBLEInstrumentCategory.ENVIRONMENTAL, "Pressure")
            "hpa" -> Triple("hPa", BenchBLEInstrumentCategory.ENVIRONMENTAL, "Pressure")
            "rpm" -> Triple("rpm", BenchBLEInstrumentCategory.GENERIC, "Speed")
            "µs/cm", "us/cm" -> Triple("µS/cm", BenchBLEInstrumentCategory.PH_METER, "Conductivity")
            "ms/cm" -> Triple("mS/cm", BenchBLEInstrumentCategory.PH_METER, "Conductivity")
            else -> Triple(raw, BenchBLEInstrumentCategory.GENERIC, "Reading")
        }
    }

    private fun decodeIEEE11073Float(b0: Byte, b1: Byte, b2: Byte, b3: Byte): Double? {
        var mantissa = (b0.toInt() and 0xFF) or
            ((b1.toInt() and 0xFF) shl 8) or
            ((b2.toInt() and 0xFF) shl 16)
        if ((mantissa and 0x0080_0000) != 0) {
            mantissa = mantissa or 0xFF00_0000.toInt()
        }
        if (mantissa == 0x007F_FFFF || mantissa == 0x0080_0000 || mantissa == 0x007F_FFFE || mantissa == 0x0080_0002) {
            return null
        }
        val exponent = b3.toInt()
        return mantissa.toDouble() * 10.0.pow(exponent.toDouble())
    }

    fun formatNumber(value: Double, unit: String): String {
        return when (unit) {
            "g", "mg", "µg" -> if (abs(value) < 10.0) {
                String.format(Locale.US, "%.4f", value)
            } else {
                String.format(Locale.US, "%.3f", value)
            }
            "pH" -> String.format(Locale.US, "%.2f", value)
            "°C", "°F", "%RH", "µL", "mL" -> String.format(Locale.US, "%.1f", value)
            "kg", "kPa" -> String.format(Locale.US, "%.3f", value)
            else -> String.format(Locale.US, "%.2f", value)
        }
    }

    private fun ByteArray.toHexPayload(): String =
        joinToString(" ") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }
}

object BenchBLESessionFormatter {
    fun formatSnapshotNote(readings: List<BenchBLEReading>): String {
        val first = readings.firstOrNull() ?: return ""
        val joined = readings.joinToString(", ") { reading ->
            val stability = if (reading.isStable) "" else " (unstable)"
            "${reading.formattedValue}$stability"
        }
        return "[BLE · ${first.deviceName}] $joined"
    }

    fun formatContinuousLogNote(deviceName: String, readings: List<BenchBLEReading>): String {
        if (readings.isEmpty()) return ""
        val grouped = readings.groupBy { it.label }
        val summaries = grouped.keys.sorted().mapNotNull { label ->
            val list = grouped[label] ?: return@mapNotNull null
            val last = list.lastOrNull() ?: return@mapNotNull null
            val minVal = list.minOfOrNull { it.value } ?: return@mapNotNull null
            val maxVal = list.maxOfOrNull { it.value } ?: return@mapNotNull null
            val minStr = BenchBLEGATTParser.formatNumber(minVal, last.unit)
            val maxStr = BenchBLEGATTParser.formatNumber(maxVal, last.unit)
            "$label: ${last.formattedValue} (min $minStr, max $maxStr, n=${list.size})"
        }
        return "[BLE Stream · $deviceName] ${summaries.joinToString("; ")}"
    }

    fun exportCSV(readings: List<BenchBLEReading>): String {
        val header = "elapsed_s,timestamp_iso,device,label,value,unit,stable,raw"
        val start = readings.firstOrNull()?.timestampMillis ?: return "$header\n"
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val lines = mutableListOf(header)
        for (reading in readings) {
            val elapsed = String.format(Locale.US, "%.2f", (reading.timestampMillis - start) / 1000.0)
            val ts = isoFormat.format(Date(reading.timestampMillis))
            val cols = listOf(
                elapsed,
                ts,
                escapeCSV(reading.deviceName),
                escapeCSV(reading.label),
                reading.value.toString(),
                escapeCSV(reading.unit),
                if (reading.isStable) "true" else "false",
                escapeCSV(reading.rawPayload)
            )
            lines.add(cols.joinToString(","))
        }
        return lines.joinToString("\n") + "\n"
    }

    private fun escapeCSV(value: String): String {
        return if (',' in value || '"' in value || '\n' in value) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
