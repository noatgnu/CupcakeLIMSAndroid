package info.proteo.cupcakelims.bench.data

import kotlin.math.roundToInt

object BenchCommandParser {
    private val numberWords: Map<String, Double> = mapOf(
        "zero" to 0.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0,
        "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0, "fourteen" to 14.0, "fifteen" to 15.0,
        "sixteen" to 16.0, "seventeen" to 17.0, "eighteen" to 18.0, "nineteen" to 19.0,
        "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0, "sixty" to 60.0,
        "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0, "hundred" to 100.0, "half" to 0.5
    )

    private val unitAliases: List<Pair<Set<String>, String>> = listOf(
        setOf("nanoliters", "nanoliter", "nanolitres", "nanolitre", "nl") to "nL",
        setOf("microliters", "microliter", "microlitres", "microlitre", "µl", "μl", "ul") to "µL",
        setOf("milliliters", "milliliter", "millilitres", "millilitre", "ml") to "mL",
        setOf("liters", "liter", "litres", "litre", "l") to "L",
        setOf("nanograms", "nanogram", "ng") to "ng",
        setOf("micrograms", "microgram", "µg", "μg", "ug") to "µg",
        setOf("milligrams", "milligram", "mg") to "mg",
        setOf("kilograms", "kilogram", "kg") to "kg",
        setOf("grams", "gram", "g") to "g",
        setOf("nanomolar", "nm") to "nM",
        setOf("micromolar", "µm", "μm", "um") to "µM",
        setOf("millimolar", "mm") to "mM",
        setOf("molar", "m") to "M",
        setOf("units", "unit", "u") to "U"
    )

    private val molarityMainRegex = Regex(
        """^([a-z0-9.]+)\s+([a-zµμ]+)\s+(?:of\s+)?(.+?)\s+in\s+([a-z0-9.]+)\s+([a-zµμ]+)$""",
        RegexOption.IGNORE_CASE
    )

    private val molarityAltRegex = Regex(
        """^([a-z0-9.]+)\s+([a-zµμ]+)\s+in\s+([a-z0-9.]+)\s+([a-zµμ]+)(?:\s+(?:of\s+)?(.+))?$""",
        RegexOption.IGNORE_CASE
    )

    private val deductionRegex = Regex(
        """^(?:used|use|deduct|deducted|reserve|reserved|took|take|consume|consumed)\s+([a-z0-9.]+)\s+([a-zµμ]+)\s+(?:of\s+)?(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val markReagentRegex = Regex(
        """^(?:mark|check\s+off|check)\s+(?:reagent\s+)?(.+?)\s+(?:done|complete|completed|checked)$""",
        RegexOption.IGNORE_CASE
    )

    private val metadataRegex = Regex(
        """^(?:set|update|change)\s+(?:metadata\s+)?(.+?)\s+to\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawTranscript: String): BenchCommand {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return BenchCommand.Unknown("")

        val cleaned = stripTrailingPunctuation(trimmed)
        val lower = cleaned.lowercase()

        parseSafety(lower)?.let { return it }
        parseChecklistAndFocus(cleaned, lower)?.let { return it }
        parseNavigation(lower)?.let { return it }
        parseTimer(lower)?.let { return it }
        parseMedia(lower)?.let { return it }
        parseNoteOrVariation(cleaned, lower)?.let { return it }
        parseMolarity(cleaned, lower)?.let { return it }
        parseReagentDeduction(cleaned)?.let { return it }
        parseMetadataEdit(cleaned)?.let { return it }

        return BenchCommand.Unknown(trimmed)
    }

    private fun stripTrailingPunctuation(text: String): String {
        var result = text.trim()
        while (result.isNotEmpty() && result.last() in charArrayOf('.', '!', '?', ',', ';')) {
            result = result.dropLast(1)
        }
        return result.trim()
    }

    private fun parseSafety(lower: String): BenchCommand? = when (lower) {
        "confirm", "yes", "yes confirm", "confirm that", "approve", "proceed", "ok confirm", "okay confirm" ->
            BenchCommand.Confirm
        "cancel", "abort", "never mind", "nevermind", "no cancel", "stop that", "dismiss" ->
            BenchCommand.Cancel
        "undo", "undo last", "undo that", "revert last", "revert" ->
            BenchCommand.UndoLast
        else -> null
    }

    private fun parseChecklistAndFocus(original: String, lower: String): BenchCommand? {
        when (lower) {
            "focus mode", "toggle focus mode" -> return BenchCommand.ToggleFocusMode(null)
            "enter focus mode", "enable focus mode", "start focus mode", "turn on focus mode" ->
                return BenchCommand.ToggleFocusMode(true)
            "exit focus mode", "disable focus mode", "leave focus mode", "turn off focus mode", "stop focus mode" ->
                return BenchCommand.ToggleFocusMode(false)
            "check off step", "check off this step", "mark step done", "mark this step done",
            "step done", "complete step", "finish step", "check step" ->
                return BenchCommand.ToggleStepComplete(true)
            "uncheck step", "uncheck this step", "mark step not done", "mark this step not done",
            "uncomplete step", "undo step check" ->
                return BenchCommand.ToggleStepComplete(false)
            "toggle step", "toggle step checklist", "toggle step done" ->
                return BenchCommand.ToggleStepComplete(null)
            "mark reagent done", "mark next reagent done", "check off reagent", "check off next reagent",
            "reagent done", "next reagent done", "check reagent" ->
                return BenchCommand.MarkReagentDone(null)
        }
        markReagentRegex.matchEntire(original)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotEmpty() && !isStepPhrase(query.lowercase())) {
                return BenchCommand.MarkReagentDone(query)
            }
        }
        for (prefix in listOf("check off reagent ", "check off ")) {
            if (lower.startsWith(prefix)) {
                val query = original.drop(prefix.length).trim()
                if (query.isNotEmpty() &&
                    !isStepPhrase(query.lowercase()) &&
                    query.lowercase() !in setOf("reagent", "next reagent")
                ) {
                    return BenchCommand.MarkReagentDone(query)
                }
            }
        }
        return null
    }

    private fun isStepPhrase(lower: String): Boolean {
        if (lower in setOf("step", "this step", "the step", "current step", "the current step")) {
            return true
        }
        if (lower.startsWith("step ")) {
            val remainder = lower.removePrefix("step ").trim()
            return remainder.isEmpty() || parseNumberToken(remainder) != null
        }
        if (lower.startsWith("the step ")) {
            val remainder = lower.removePrefix("the step ").trim()
            return remainder.isEmpty() || parseNumberToken(remainder) != null
        }
        return false
    }

    private fun parseNavigation(lower: String): BenchCommand? {
        when (lower) {
            "next step", "next", "advance", "advance step", "forward", "move to next step" ->
                return BenchCommand.NextStep
            "previous step", "previous", "back", "go back", "last step", "prior step" ->
                return BenchCommand.PreviousStep
            "read step", "read this step", "read instructions", "repeat step", "what is this step", "read current step" ->
                return BenchCommand.ReadStep
            "read reagents", "list reagents", "what reagents", "reagents for this step", "read step reagents" ->
                return BenchCommand.ReadReagents
        }
        for (prefix in listOf("go to step ", "jump to step ", "skip to step ", "open step ", "step ")) {
            if (lower.startsWith(prefix)) {
                val remainder = lower.removePrefix(prefix).trim()
                val number = parseNumberToken(remainder)
                if (number != null && number >= 1.0) {
                    return BenchCommand.GoToStep(number.toInt())
                }
            }
        }
        return null
    }

    private fun parseTimer(lower: String): BenchCommand? {
        when (lower) {
            "start timer", "start the timer", "start step timer", "resume timer", "resume the timer", "continue timer", "begin timer" ->
                return BenchCommand.StartTimer
            "stop timer", "stop the timer", "stop step timer", "pause timer", "pause the timer", "pause step timer", "hold timer" ->
                return BenchCommand.StopTimer
            "reset timer", "reset the timer", "reset step timer", "restart timer", "clear timer" ->
                return BenchCommand.ResetTimer
        }
        return null
    }

    private fun parseMedia(lower: String): BenchCommand? {
        when (lower) {
            "take photo", "take a photo", "take picture", "take a picture", "capture photo", "snap photo", "camera" ->
                return BenchCommand.TakePhoto
            "record audio", "record voice", "record voice note", "start audio note", "voice memo" ->
                return BenchCommand.RecordAudio
            "start ocr stream", "ocr stream", "record display", "stream display", "log display", "start display stream" ->
                return BenchCommand.OpenOCRStream(null)
            "read display", "scan display", "read instrument", "read screen", "ocr", "scan readout" ->
                return BenchCommand.ReadDisplay(null)
        }
        val streamTargets = setOf("balance", "scale", "ph", "ph meter", "temperature", "temp", "incubator", "nanodrop", "od", "od600")
        for (prefix in listOf("start ocr stream ", "record display ", "stream display ", "record ", "stream ")) {
            if (lower.startsWith(prefix)) {
                val kind = lower.removePrefix(prefix).trim()
                if (kind in streamTargets) return BenchCommand.OpenOCRStream(kind)
            }
        }
        when (lower) {
            "log sensor", "log sensor reading", "save sensor", "save sensor reading", "capture sensor", "record sensor reading" ->
                return BenchCommand.LogSensorReading
            "connect sensor", "connect sensors", "bluetooth sensor", "bluetooth sensors", "ble sensor", "ble sensors", "open sensors", "open ble sensors" ->
                return BenchCommand.ConnectSensor(null)
        }
        val sensorTargets = setOf(
            "balance", "scale", "ph", "ph meter", "ph probe", "probe",
            "thermometer", "temperature probe", "pipette", "sensor"
        )
        for (prefix in listOf("connect ", "pair ")) {
            if (lower.startsWith(prefix)) {
                val target = lower.removePrefix(prefix).trim()
                if (target in sensorTargets) {
                    return BenchCommand.ConnectSensor(target)
                }
            }
        }
        val readTargets = setOf(
            "balance", "the balance", "scale", "the scale", "ph", "ph meter", "the ph",
            "temperature", "the temperature", "temp", "incubator", "the incubator",
            "nanodrop", "od", "od600", "display"
        )
        for (prefix in listOf("read ", "scan ")) {
            if (lower.startsWith(prefix)) {
                val kind = lower.removePrefix(prefix).trim()
                if (kind in readTargets) {
                    val cleanedKind = kind.removePrefix("the ").trim()
                    return BenchCommand.ReadDisplay(if (cleanedKind == "display") null else cleanedKind)
                }
            }
        }
        return null
    }

    private fun parseNoteOrVariation(original: String, lower: String): BenchCommand? {
        for (prefix in listOf("variation:", "variation ", "add variation:", "add variation ", "log variation:", "log variation ", "deviation:", "deviation ")) {
            if (lower.startsWith(prefix)) {
                val content = original.drop(prefix.length).trim(' ', ':', '-')
                if (content.isNotEmpty()) return BenchCommand.AddVariation(content)
            }
        }
        for (prefix in listOf("note:", "note ", "add note:", "add note ", "log note:", "log note ", "log:", "annotation:", "annotation ")) {
            if (lower.startsWith(prefix)) {
                val content = original.drop(prefix.length).trim(' ', ':', '-')
                if (content.isNotEmpty()) return BenchCommand.AddNote(content)
            }
        }
        return null
    }

    private fun parseMolarity(original: String, lower: String): BenchCommand? {
        val body = when {
            lower.startsWith("calculate molarity ") -> original.drop("calculate molarity ".length)
            lower.startsWith("compute molarity ") -> original.drop("compute molarity ".length)
            lower.startsWith("molarity ") -> original.drop("molarity ".length)
            else -> return null
        }

        molarityMainRegex.matchEntire(body)?.let { match ->
            val conc = parseNumberToken(match.groupValues[1]) ?: return@let
            val concUnit = normalizeUnit(match.groupValues[2]) ?: return@let
            val reagent = match.groupValues[3].trim()
            val vol = parseNumberToken(match.groupValues[4]) ?: return@let
            val volUnit = normalizeUnit(match.groupValues[5]) ?: return@let
            if (reagent.isNotEmpty()) {
                return BenchCommand.CalculateMolarity(conc, concUnit, vol, volUnit, reagent)
            }
        }

        molarityAltRegex.matchEntire(body)?.let { match ->
            val conc = parseNumberToken(match.groupValues[1]) ?: return@let
            val concUnit = normalizeUnit(match.groupValues[2]) ?: return@let
            val vol = parseNumberToken(match.groupValues[3]) ?: return@let
            val volUnit = normalizeUnit(match.groupValues[4]) ?: return@let
            val reagent = match.groupValues[5].trim()
            return BenchCommand.CalculateMolarity(conc, concUnit, vol, volUnit, reagent)
        }

        return null
    }

    private fun parseReagentDeduction(original: String): BenchCommand? {
        val match = deductionRegex.matchEntire(original) ?: return null
        val quantity = parseNumberToken(match.groupValues[1]) ?: return null
        if (quantity <= 0.0) return null
        val unit = normalizeUnit(match.groupValues[2]) ?: return null
        val reagent = match.groupValues[3].trim()
        if (reagent.isEmpty()) return null
        return BenchCommand.DeductReagent(quantity, unit, reagent)
    }

    private fun parseMetadataEdit(original: String): BenchCommand? {
        val match = metadataRegex.matchEntire(original) ?: return null
        val column = match.groupValues[1].trim()
        val value = match.groupValues[2].trim()
        if (column.isEmpty() || value.isEmpty()) return null
        return BenchCommand.SetMetadata(column, value)
    }

    fun parseNumberToken(raw: String): Double? {
        val cleaned = raw.trim().lowercase()
        cleaned.toDoubleOrNull()?.let { return it }
        numberWords[cleaned]?.let { return it }
        val parts = cleaned.split('-', ' ').filter { it.isNotEmpty() }
        if (parts.size == 2) {
            val first = numberWords[parts[0]]
            val second = numberWords[parts[1]]
            if (first != null && second != null) {
                return if (second == 100.0) first * 100.0 else first + second
            }
        }
        return null
    }

    fun normalizeUnit(raw: String): String? {
        val cleaned = raw.trim().lowercase()
        return unitAliases.firstOrNull { cleaned in it.first }?.second
    }
}
