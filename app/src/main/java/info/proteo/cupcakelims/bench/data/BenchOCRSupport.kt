package info.proteo.cupcakelims.bench.data

import info.proteo.cupcakelims.session.data.WebVTTCue
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BenchOCRROI(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double
) {
    fun clamped(): BenchOCRROI {
        val cw = width.coerceIn(0.08, 1.0)
        val ch = height.coerceIn(0.08, 1.0)
        val cx = x.coerceIn(0.0, 1.0 - cw)
        val cy = y.coerceIn(0.0, 1.0 - ch)
        return copy(x = cx, y = cy, width = cw, height = ch)
    }
}

enum class BenchOCRInstrumentPreset(val title: String) {
    GENERAL("Single Display"),
    BALANCE("Balance"),
    PH_METER("pH + Temp"),
    INCUBATOR("Incubator"),
    SPECTROPHOTOMETER("Spectrophotometer / OD");

    fun defaultROIs(): List<BenchOCRROI> = when (this) {
        GENERAL -> listOf(
            BenchOCRROI(label = "Display", x = 0.12, y = 0.28, width = 0.76, height = 0.44)
        )
        BALANCE -> listOf(
            BenchOCRROI(label = "Mass", x = 0.10, y = 0.26, width = 0.80, height = 0.48)
        )
        PH_METER -> listOf(
            BenchOCRROI(label = "pH", x = 0.10, y = 0.18, width = 0.80, height = 0.34),
            BenchOCRROI(label = "Temp", x = 0.10, y = 0.56, width = 0.80, height = 0.28)
        )
        INCUBATOR -> listOf(
            BenchOCRROI(label = "Temp", x = 0.10, y = 0.20, width = 0.80, height = 0.34),
            BenchOCRROI(label = "CO2", x = 0.10, y = 0.58, width = 0.80, height = 0.26)
        )
        SPECTROPHOTOMETER -> listOf(
            BenchOCRROI(label = "OD600", x = 0.08, y = 0.20, width = 0.84, height = 0.32),
            BenchOCRROI(label = "Conc", x = 0.08, y = 0.56, width = 0.84, height = 0.30)
        )
    }

    companion object {
        fun fromQuery(query: String?): BenchOCRInstrumentPreset {
            val normalized = query?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (normalized.isEmpty()) return GENERAL
            return when {
                normalized.contains("balance") || normalized.contains("scale") || normalized.contains("mass") || normalized.contains("weight") -> BALANCE
                normalized.contains("ph") -> PH_METER
                normalized.contains("temp") || normalized.contains("incubat") || normalized.contains("co2") || normalized.contains("heat") -> INCUBATOR
                normalized.contains("od") || normalized.contains("nano") || normalized.contains("spectro") || normalized.contains("abs") -> SPECTROPHOTOMETER
                else -> GENERAL
            }
        }
    }
}

enum class BenchOCRRecordingMode(val title: String, val noteValue: String, val suggestedIntervals: List<Double>) {
    STANDARD_VIDEO("Standard Video", "standard", listOf(1.0, 2.0, 5.0, 10.0)),
    TIME_LAPSE("Time-Lapse", "timelapse", listOf(10.0, 30.0, 60.0))
}

enum class BenchOCREmitMode(val title: String, val noteValue: String) {
    EVERY_INTERVAL("Every Interval", "every_interval"),
    ON_CHANGE_ONLY("On Change Only", "on_change")
}

enum class BenchOCRCaptureQuality(val wireValue: String, val label: String) {
    STANDARD("standard", "Standard (720p)"),
    HIGH("high", "High (1080p)"),
    MAXIMUM("maximum", "Maximum");

    companion object {
        fun fromWireValue(value: String?): BenchOCRCaptureQuality =
            entries.firstOrNull { it.wireValue == value } ?: MAXIMUM
    }
}

data class BenchOCRReading(
    val roiLabel: String,
    val rawText: String,
    val value: Double?,
    val formattedValue: String,
    val unit: String?,
    val confidence: Float,
    val sharpnessScore: Float = 100f,
    val isBlurry: Boolean = false
) {
    val displayString: String
        get() {
            if (formattedValue.isEmpty()) return rawText.trim()
            if (unit.isNullOrEmpty()) return formattedValue
            return if (unit == "OD600" || unit == "OD") "$unit $formattedValue" else "$formattedValue $unit"
        }
}

object BenchOCRParser {
    private val unitSpecs: List<Pair<String, String>> = listOf(
        "% co2" to "% CO2",
        "%co2" to "% CO2",
        "% c02" to "% CO2",
        "%c02" to "% CO2",
        "% o2" to "% O2",
        "%o2" to "% O2",
        "% 02" to "% O2",
        "%02" to "% O2",
        "ng/ul" to "ng/µL",
        "ng/µl" to "ng/µL",
        "ng/μl" to "ng/µL",
        "ug/ml" to "µg/mL",
        "µg/ml" to "µg/mL",
        "μg/ml" to "µg/mL",
        "mg/ml" to "mg/mL",
        "od600" to "OD600",
        "mbar" to "mbar",
        "kpa" to "kPa",
        "bar" to "bar",
        "rpm" to "rpm",
        "ph" to "pH",
        "mv" to "mV",
        "ul" to "µL",
        "µl" to "µL",
        "μl" to "µL",
        "ml" to "mL",
        "nl" to "nL",
        "ug" to "µg",
        "µg" to "µg",
        "μg" to "µg",
        "mg" to "mg",
        "ng" to "ng",
        "kg" to "kg",
        "°c" to "°C",
        "ºc" to "°C",
        "oc" to "°C",
        "°f" to "°F",
        "ºf" to "°F",
        "of" to "°F",
        "°%" to "°",
        "º%" to "°",
        "°" to "°",
        "º" to "°",
        "od" to "OD",
        "%" to "%",
        "g" to "g",
        "l" to "L",
        "c" to "°C",
        "f" to "°F",
        "k" to "K"
    )

    private val homoglyphMap: Map<Char, Char> = mapOf(
        '\u0440' to 'p', '\u0420' to 'P',
        '\u0441' to 'c', '\u0421' to 'C',
        '\u043D' to 'h', '\u041D' to 'H',
        '\u043E' to 'o', '\u041E' to 'O',
        '\u0430' to 'a', '\u0410' to 'A',
        '\u0435' to 'e', '\u0415' to 'E',
        '\u043A' to 'k', '\u041A' to 'K',
        '\u043C' to 'm', '\u041C' to 'M',
        '\u0442' to 't', '\u0422' to 'T',
        '\u0397' to 'H', '\u03A1' to 'P',
        '\u039F' to 'O', '\u03BF' to 'o',
        '\u039A' to 'K', '\u039C' to 'M'
    )

    private val numberRegex = Regex("""[-+]?[0-9OoDQIl|SsB]+(?:[.,][0-9OoDQIl|SsB]+)?""")
    private val whitespaceRegex = Regex("""\s+""")

    fun normalizeHomoglyphs(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            sb.append(homoglyphMap[c] ?: c)
        }
        return sb.toString()
    }

    fun repairNumericToken(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val hasNumericSignal = trimmed.any { it.isDigit() || it == '.' || it == ',' }
        if (!hasNumericSignal) return trimmed

        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            sb.append(
                when (ch) {
                    'O', 'o', 'D', 'Q' -> '0'
                    'I', 'l', '|' -> '1'
                    'S', 's' -> '5'
                    'B' -> '8'
                    ',' -> '.'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    fun normalizeUnit(raw: String): String? {
        val collapsed = raw.trim { it.isWhitespace() || it == ':' }
            .replace(whitespaceRegex, " ")
            .lowercase(Locale.ROOT)
        if (collapsed.isEmpty()) return null
        return unitSpecs.firstOrNull { it.first == collapsed }?.second
    }

    fun parse(
        rawText: String,
        roiLabel: String = "",
        confidence: Float = 1.0f,
        sharpnessScore: Float = 100f,
        isBlurry: Boolean = false
    ): BenchOCRReading {
        val cleaned = normalizeHomoglyphs(rawText)
            .replace('\n', ' ')
            .replace(whitespaceRegex, " ")
            .trim()
        if (cleaned.isEmpty()) {
            return BenchOCRReading(roiLabel, "", null, "", null, confidence, sharpnessScore, isBlurry)
        }

        data class Candidate(
            val value: Double,
            val formatted: String,
            val range: IntRange,
            val hasDecimal: Boolean
        )

        var best: Candidate? = null
        for (match in numberRegex.findAll(cleaned)) {
            if (isPartOfUnitWord(cleaned, match.range)) continue
            val repaired = repairNumericToken(match.value)
            val parsed = repaired.toDoubleOrNull() ?: continue
            val hasDecimal = repaired.contains('.')
            val current = best
            if (current == null ||
                (hasDecimal && !current.hasDecimal) ||
                (hasDecimal == current.hasDecimal && repaired.length > current.formatted.length)
            ) {
                best = Candidate(parsed, repaired, match.range, hasDecimal)
            }
        }

        if (best == null) {
            return BenchOCRReading(roiLabel, cleaned, null, "", null, confidence, sharpnessScore, isBlurry)
        }

        val trailing = if (best.range.last + 1 < cleaned.length) cleaned.substring(best.range.last + 1) else ""
        val leading = if (best.range.first > 0) cleaned.substring(0, best.range.first) else ""
        val unit = extractTrailingUnit(trailing) ?: extractLeadingUnit(leading)

        return BenchOCRReading(
            roiLabel = roiLabel,
            rawText = cleaned,
            value = best.value,
            formattedValue = best.formatted,
            unit = unit,
            confidence = confidence,
            sharpnessScore = sharpnessScore,
            isBlurry = isBlurry
        )
    }

    private fun isPartOfUnitWord(cleaned: String, range: IntRange): Boolean {
        val tokenLower = cleaned.substring(range).lowercase(Locale.ROOT)
        if (tokenLower.startsWith("od") || tokenLower.startsWith("co")) {
            return true
        }
        if (range.first > 0) {
            val start = max(0, range.first - 2)
            val before = cleaned.substring(start, range.first).lowercase(Locale.ROOT)
            val token = cleaned.substring(range)
            if (before == "od" || before == "co" || (before.endsWith("o") && token == "2")) {
                return true
            }
            if (cleaned[range.first - 1].isLetter()) {
                return true
            }
        }
        return false
    }

    private fun extractTrailingUnit(trailing: String): String? {
        val trimmed = trailing.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        for ((pattern, canonical) in unitSpecs) {
            if (lower.startsWith(pattern)) {
                if (lower.length == pattern.length) return canonical
                val next = lower[pattern.length]
                if (!next.isLetterOrDigit()) return canonical
            }
        }
        return null
    }

    private fun extractLeadingUnit(leading: String): String? {
        val trimmed = leading.trim { it.isWhitespace() || it == ':' }
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        for ((pattern, canonical) in unitSpecs) {
            if (lower.endsWith(pattern)) return canonical
        }
        return null
    }

    fun formatCueText(readings: List<BenchOCRReading>): String {
        val nonEmpty = readings.filter { it.displayString.isNotEmpty() }
        if (nonEmpty.isEmpty()) return ""
        if (nonEmpty.size == 1) return nonEmpty[0].displayString
        return nonEmpty.joinToString(" | ") { reading ->
            val label = reading.roiLabel.trim()
            when {
                label.isEmpty() -> reading.displayString
                reading.unit != null && reading.unit.equals(label, ignoreCase = true) -> "$label: ${reading.formattedValue}"
                reading.displayString.startsWith(label, ignoreCase = true) -> reading.displayString
                else -> "$label: ${reading.displayString}"
            }
        }
    }

    fun spokenSummary(readings: List<BenchOCRReading>): String {
        val nonEmpty = readings.filter { it.displayString.isNotEmpty() }
        if (nonEmpty.isEmpty()) return "No display reading detected."
        val parts = nonEmpty.map { reading ->
            val spokenUnit = when (reading.unit) {
                "°C" -> "degrees Celsius"
                "°F" -> "degrees Fahrenheit"
                "°" -> "degrees"
                "% CO2" -> "percent C O 2"
                "ng/µL" -> "nanograms per microliter"
                "µg/mL" -> "micrograms per milliliter"
                "µL" -> "microliters"
                "mL" -> "milliliters"
                "mg" -> "milligrams"
                "g" -> "grams"
                "pH" -> "p H"
                else -> reading.unit.orEmpty()
            }
            val valText = reading.formattedValue.ifEmpty { reading.rawText }
            val label = reading.roiLabel.trim()
            val prefix = if (label.isNotEmpty() && nonEmpty.size > 1) "$label " else ""
            when {
                spokenUnit.isEmpty() -> "$prefix$valText"
                reading.unit != null && reading.unit.equals(label, ignoreCase = true) && nonEmpty.size > 1 -> "$spokenUnit $valText"
                else -> "$prefix$valText $spokenUnit"
            }
        }
        return "Read " + parts.joinToString(", ")
    }
}

object BenchOCRConsensusFilter {
    fun resolve(burst: List<List<BenchOCRReading>>): List<BenchOCRReading> {
        val first = burst.firstOrNull() ?: return emptyList()
        if (burst.size == 1) return first
        val roiCount = first.size
        val resolved = ArrayList<BenchOCRReading>(roiCount)

        for (roiIndex in 0 until roiCount) {
            val samples = burst.mapNotNull { frame -> frame.getOrNull(roiIndex) }
            val nonEmpty = samples.filter { it.displayString.isNotEmpty() }
            if (nonEmpty.isEmpty()) {
                samples.firstOrNull()?.let { resolved.add(it) }
                continue
            }

            val grouped = nonEmpty.groupBy { it.displayString }
            val majority = grouped.values.maxWithOrNull(
                compareBy<List<BenchOCRReading>> { it.size }
                    .thenBy { group -> group.maxOfOrNull { it.confidence } ?: 0f }
            )
            if (majority != null && majority.size >= 2) {
                resolved.add(majority.maxByOrNull { it.confidence } ?: majority[0])
                continue
            }

            val numeric = nonEmpty.filter { it.value != null }.sortedBy { it.value ?: 0.0 }
            if (numeric.size >= 3) {
                resolved.add(numeric[numeric.size / 2])
                continue
            }

            resolved.add(nonEmpty.maxByOrNull { it.confidence } ?: nonEmpty[0])
        }
        return resolved
    }
}

class BenchOCRStreamRecorder(
    val configuration: Configuration
) {
    data class Configuration(
        val recordingMode: BenchOCRRecordingMode = BenchOCRRecordingMode.STANDARD_VIDEO,
        val emitMode: BenchOCREmitMode = BenchOCREmitMode.EVERY_INTERVAL,
        val intervalSeconds: Double = 2.0,
        val startTimeMillis: Long = System.currentTimeMillis(),
        val roiLabels: List<String> = emptyList()
    )

    private val _cues = mutableListOf<WebVTTCue>()
    val cues: List<WebVTTCue> get() = _cues.toList()

    fun appendSample(timestampSeconds: Double, readings: List<BenchOCRReading>) {
        val text = BenchOCRParser.formatCueText(readings)
        if (text.isEmpty()) return
        val step = max(0.5, configuration.intervalSeconds)
        val start = max(0.0, timestampSeconds)
        val end = start + step

        val last = _cues.lastOrNull()
        if (configuration.emitMode == BenchOCREmitMode.ON_CHANGE_ONLY && last != null && last.text == text) {
            _cues[_cues.lastIndex] = WebVTTCue(start = last.start, end = max(last.end, end), text = last.text)
            return
        }

        if (last != null && last.end > start) {
            _cues[_cues.lastIndex] = WebVTTCue(start = last.start, end = max(last.start + 0.05, start), text = last.text)
        }
        _cues.add(WebVTTCue(start = start, end = end, text = text))
    }

    fun buildWebVTT(): String {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startIso = isoFormatter.format(Date(configuration.startTimeMillis))
        val step = max(0.5, configuration.intervalSeconds)
        val intervalString = if (step % 1.0 == 0.0) step.toInt().toString() else String.format(Locale.US, "%.2f", step)
        val roisJoined = configuration.roiLabels
            .map { it.replace(",", " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString(",")

        val header = buildString {
            append("NOTE source=cupcake-ocr mode=")
            append(configuration.recordingMode.noteValue)
            append(" interval_s=")
            append(intervalString)
            append(" emit=")
            append(configuration.emitMode.noteValue)
            append(" start_iso=")
            append(startIso)
            if (roisJoined.isNotEmpty()) {
                append(" rois=")
                append(roisJoined)
            }
        }

        val sb = StringBuilder()
        sb.append("WEBVTT\n\n")
        sb.append(header).append("\n\n")
        for (cue in _cues) {
            val startStr = formatTimestamp(cue.start)
            val endStr = formatTimestamp(max(cue.end, cue.start + 0.05))
            sb.append(startStr).append(" --> ").append(endStr).append("\n")
            sb.append(cue.text).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    companion object {
        fun isOCRVTT(vtt: String?): Boolean = vtt?.contains("NOTE source=cupcake-ocr") == true

        fun exportCSV(vtt: String, delimiter: String = ","): String {
            val parsedCues = WebVTTFormatter.parse(vtt)
            if (parsedCues.isEmpty()) return "start_s${delimiter}end_s${delimiter}reading"

            val labeledKeys = mutableListOf<String>()
            var allLabeled = true
            val parsedRows = parsedCues.map { cue ->
                val segments = cue.text.split(" | ")
                val row = mutableListOf<Pair<String, String>>()
                for (segment in segments) {
                    val idx = segment.indexOf(':')
                    if (idx > 0) {
                        val key = segment.substring(0, idx).trim()
                        val value = segment.substring(idx + 1).trim()
                        if (key.isNotEmpty()) {
                            if (key !in labeledKeys) labeledKeys.add(key)
                            row.add(key to value)
                            continue
                        }
                    }
                    allLabeled = false
                }
                row
            }

            val lines = mutableListOf<String>()
            if (allLabeled && labeledKeys.isNotEmpty()) {
                lines.add((listOf("start_s", "end_s") + labeledKeys.map { escapeCSV(it, delimiter) }).joinToString(delimiter))
                parsedCues.forEachIndexed { index, cue ->
                    val map = parsedRows[index].toMap()
                    val cells = listOf(
                        String.format(Locale.US, "%.3f", cue.start),
                        String.format(Locale.US, "%.3f", cue.end)
                    ) + labeledKeys.map { escapeCSV(map[it].orEmpty(), delimiter) }
                    lines.add(cells.joinToString(delimiter))
                }
            } else {
                lines.add(listOf("start_s", "end_s", "reading").joinToString(delimiter))
                for (cue in parsedCues) {
                    lines.add(
                        listOf(
                            String.format(Locale.US, "%.3f", cue.start),
                            String.format(Locale.US, "%.3f", cue.end),
                            escapeCSV(cue.text, delimiter)
                        ).joinToString(delimiter)
                    )
                }
            }
            return lines.joinToString("\n")
        }

        private fun escapeCSV(value: String, delimiter: String): String {
            return if (value.contains(delimiter) || value.contains('"') || value.contains('\n')) {
                "\"${value.replace("\"", "\"\"")}\""
            } else {
                value
            }
        }

        private fun formatTimestamp(seconds: Double): String {
            val clamped = max(0.0, seconds)
            val totalMillis = (clamped * 1000.0).roundToInt()
            val millis = totalMillis % 1000
            val totalSeconds = totalMillis / 1000
            val secs = totalSeconds % 60
            val mins = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, mins, secs, millis)
        }
    }
}
