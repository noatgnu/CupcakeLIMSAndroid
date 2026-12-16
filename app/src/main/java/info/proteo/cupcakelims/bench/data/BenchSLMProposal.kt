package info.proteo.cupcakelims.bench.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BenchSLMReagentActionCall(
    @SerialName("reagent_query") val reagentQuery: String,
    val quantity: Double,
    val unit: String,
    @SerialName("action_type") val actionType: String = "reserve"
)

@Serializable
data class BenchSLMVariationCall(
    val text: String
)

@Serializable
data class BenchSLMNoteCall(
    val text: String
)

@Serializable
data class BenchSLMTimerCall(
    val action: String,
    val label: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null
)

@Serializable
data class BenchSLMMetadataCall(
    @SerialName("column_query") val columnQuery: String,
    @SerialName("value_query") val valueQuery: String
)

@Serializable
data class BenchSLMToolProposal(
    @SerialName("reagent_actions") val reagentActions: List<BenchSLMReagentActionCall> = emptyList(),
    val variations: List<BenchSLMVariationCall> = emptyList(),
    val notes: List<BenchSLMNoteCall> = emptyList(),
    val timers: List<BenchSLMTimerCall> = emptyList(),
    @SerialName("metadata_updates") val metadataUpdates: List<BenchSLMMetadataCall> = emptyList()
) {
    val isEmpty: Boolean
        get() = reagentActions.isEmpty() &&
            variations.isEmpty() &&
            notes.isEmpty() &&
            timers.isEmpty() &&
            metadataUpdates.isEmpty()

    val totalActionCount: Int
        get() = reagentActions.size + variations.size + notes.size + timers.size + metadataUpdates.size

    fun sanitized(): BenchSLMToolProposal {
        val validReagents = reagentActions.mapNotNull { call ->
            val name = call.reagentQuery.trim()
            val unit = call.unit.trim()
            if (name.isEmpty() || call.quantity <= 0.0 || unit.isEmpty()) {
                null
            } else {
                val action = if (call.actionType.equals("add", ignoreCase = true)) "add" else "reserve"
                BenchSLMReagentActionCall(
                    reagentQuery = name,
                    quantity = call.quantity,
                    unit = unit,
                    actionType = action
                )
            }
        }
        val validVariations = variations.mapNotNull { call ->
            val text = call.text.trim()
            if (text.isEmpty()) null else BenchSLMVariationCall(text)
        }
        val validNotes = notes.mapNotNull { call ->
            val text = call.text.trim()
            if (text.isEmpty()) null else BenchSLMNoteCall(text)
        }
        val validTimers = timers.mapNotNull { call ->
            val act = call.action.trim().lowercase()
            if (act !in setOf("start", "stop", "reset")) {
                null
            } else {
                val label = call.label?.trim()?.takeIf { it.isNotEmpty() }
                val duration = if (act == "start") call.durationSeconds?.takeIf { it > 0 } else null
                BenchSLMTimerCall(action = act, label = label, durationSeconds = duration)
            }
        }
        val validMetadata = metadataUpdates.mapNotNull { call ->
            val col = call.columnQuery.trim()
            val value = call.valueQuery.trim()
            if (col.isEmpty() || value.isEmpty()) null else BenchSLMMetadataCall(col, value)
        }
        return BenchSLMToolProposal(
            reagentActions = validReagents,
            variations = validVariations,
            notes = validNotes,
            timers = validTimers,
            metadataUpdates = validMetadata
        )
    }
}

data class BenchSLMContext(
    val stepDescription: String? = null,
    val stepReagentNames: List<String> = emptyList(),
    val cachedStoredReagentNames: List<String> = emptyList(),
    val editableMetadataColumns: List<String> = emptyList()
)

object BenchSLMProposalCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun buildSystemInstructions(): String =
        """
        You are an offline laboratory notebook parser for Cupcake LIMS Bench Mode.
        Convert a scientist's spoken bench narration into a strict JSON object with these five array keys:
        - "reagent_actions": [{"reagent_query": string, "quantity": number, "unit": string, "action_type": "reserve" | "add"}] where "reserve" means the reagent was used, added to the sample or reaction, or taken from stock, and "add" is only for explicitly restocking inventory (e.g. "restocked", "received a new bottle")
        - "variations": [{"text": string}] for deviations from protocol (e.g. "instead of", different volume/time/temp)
        - "notes": [{"text": string}] for observations and measurements (e.g. pH, temperature, appearance)
        - "timers": [{"action": "start" | "stop" | "reset", "label": string or null, "duration_seconds": integer or null}] (controls the active step's preset timer only; never create custom timers; set duration_seconds only to a duration the scientist stated; omit any timer action the scientist said not to do)
        - "metadata_updates": [{"column_query": string, "value_query": string}]
        Return ONLY valid JSON with no prose or markdown fences. Omit nothing stated; invent nothing unstated.
        """.trimIndent()

    fun buildUserPrompt(transcript: String, context: BenchSLMContext): String {
        val lines = mutableListOf<String>()
        context.stepDescription?.trim()?.takeIf { it.isNotEmpty() }?.let {
            lines.add("Active step: ${it.take(240)}")
        }
        if (context.stepReagentNames.isNotEmpty()) {
            lines.add("Step reagents: ${context.stepReagentNames.take(12).joinToString(", ")}")
        }
        if (context.cachedStoredReagentNames.isNotEmpty()) {
            lines.add("Inventory reagents: ${context.cachedStoredReagentNames.take(20).joinToString(", ")}")
        }
        if (context.editableMetadataColumns.isNotEmpty()) {
            lines.add("Editable metadata columns: ${context.editableMetadataColumns.take(12).joinToString(", ")}")
        }
        lines.add("Scientist utterance: \"$transcript\"")
        lines.add("JSON:")
        return lines.joinToString("\n")
    }

    fun buildFullPrompt(transcript: String, context: BenchSLMContext): String =
        buildSystemInstructions() + "\n\n" + buildUserPrompt(transcript, context)

    fun extractJSONObjectString(rawOutput: String): String? {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return null
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end < start) return null
        return trimmed.substring(start, end + 1)
    }

    fun decodeJSON(rawOutput: String): BenchSLMToolProposal {
        val jsonObject = extractJSONObjectString(rawOutput)
            ?: throw IllegalArgumentException("No JSON object found in SLM output.")
        return json.decodeFromString<BenchSLMToolProposal>(jsonObject).sanitized()
    }

    fun encodeJSON(proposal: BenchSLMToolProposal): String =
        json.encodeToString(proposal.sanitized())
}

object BenchSLMNarrationExtractor {
    private val unitMap: Map<String, String> = mapOf(
        "nanoliters" to "nL", "nanoliter" to "nL", "nanolitres" to "nL", "nanolitre" to "nL", "nl" to "nL",
        "microliters" to "µL", "microliter" to "µL", "microlitres" to "µL", "microlitre" to "µL", "µl" to "µL", "μl" to "µL", "ul" to "µL",
        "milliliters" to "mL", "milliliter" to "mL", "millilitres" to "mL", "millilitre" to "mL", "ml" to "mL",
        "liters" to "L", "liter" to "L", "litres" to "L", "litre" to "L", "l" to "L",
        "nanograms" to "ng", "nanogram" to "ng", "ng" to "ng",
        "micrograms" to "µg", "microgram" to "µg", "µg" to "µg", "μg" to "µg", "ug" to "µg",
        "milligrams" to "mg", "milligram" to "mg", "mg" to "mg",
        "grams" to "g", "gram" to "g", "g" to "g",
        "units" to "U", "unit" to "U", "u" to "U"
    )

    private val connectorRegex = Regex(
        """\s*(?:;|,|\band\s+(?=(?:start(?:ing)?|set(?:ting)?|us(?:ed|ing)|deduct(?:ed|ing)?|reserv(?:ed|ing)|log(?:ging)?|ph\b|temp(?:erature)?\b|incubat))|\bthen\s+)\s*""",
        RegexOption.IGNORE_CASE
    )

    private val reagentAndVariationRegex = Regex(
        """^(?:i\s+)?(?:used|use|added|add|deduct|deducted|reserve|reserved|took|take|pipetted)\s+(\d+(?:\.\d+)?)\s*([a-zµμ]+)\s+(?:of\s+)?(.+?)(?:\s+(instead of .+|rather than .+))?$""",
        RegexOption.IGNORE_CASE
    )

    private val startStepTimerRegex = Regex(
        """^(?:start(?:ing)?|begin(?:ning)?|resum(?:e|ing)|run(?:ning)?)\s+(?:the\s+|a\s+)?(?:step\s+)?(?:timer|incubation\b.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val startStepTimerPrefixRegex = Regex(
        """^(?:start(?:ing)?|begin(?:ning)?|resum(?:e|ing)|run(?:ning)?)\s+(?:the\s+|a\s+)?(?:step\s+)?(?:timer\s*)?""",
        RegexOption.IGNORE_CASE
    )

    private val timedIncubationRegex = Regex(
        """(?:start(?:ing)?|begin(?:ning)?|incubat(?:e|ing)\s+(?:for\s+)?|run(?:ning)?)\s+(?:a\s+)?\d+(?:\.\d+)?\s*(?:hours?|hrs?|hr|minutes?|mins?|min|seconds?|secs?|sec)\b(.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val timerTailPrefixRegex = Regex("""^(?:timer\s*)?(?:for\s*)?""", RegexOption.IGNORE_CASE)

    fun looksLikeCompoundNarration(rawTranscript: String): Boolean {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()

        if (lower.startsWith("note:") || lower.startsWith("note ") ||
            lower.startsWith("variation:") || lower.startsWith("variation ")
        ) {
            return false
        }

        if (splitClauses(trimmed).size >= 2) {
            return true
        }
        if (lower.contains(" instead of ") || lower.contains(" rather than ")) {
            return true
        }
        return false
    }

    fun extractFallback(
        transcript: String,
        @Suppress("UNUSED_PARAMETER") context: BenchSLMContext = BenchSLMContext()
    ): BenchSLMToolProposal {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return BenchSLMToolProposal()

        val clauses = splitClauses(trimmed)
        val reagentActions = mutableListOf<BenchSLMReagentActionCall>()
        val variations = mutableListOf<BenchSLMVariationCall>()
        val notes = mutableListOf<BenchSLMNoteCall>()
        val timers = mutableListOf<BenchSLMTimerCall>()
        val metadataUpdates = mutableListOf<BenchSLMMetadataCall>()

        for (clause in clauses) {
            val lower = clause.lowercase()
            var consumed = false

            extractReagentAndVariation(clause)?.let { (reagentCall, variationText) ->
                reagentActions.add(reagentCall)
                if (variationText != null) {
                    variations.add(BenchSLMVariationCall(variationText))
                }
                consumed = true
            }

            if (!consumed) {
                extractTimer(clause, lower)?.let { timerCall ->
                    timers.add(timerCall)
                    if (!timerCall.label.isNullOrEmpty()) {
                        notes.add(BenchSLMNoteCall(clause))
                    }
                    consumed = true
                }
            }

            if (!consumed) {
                when (val parsed = BenchCommandParser.parse(clause)) {
                    is BenchCommand.SetMetadata -> {
                        metadataUpdates.add(BenchSLMMetadataCall(parsed.columnQuery, parsed.valueQuery))
                        consumed = true
                    }
                    is BenchCommand.AddVariation -> {
                        variations.add(BenchSLMVariationCall(parsed.text))
                        consumed = true
                    }
                    is BenchCommand.AddNote -> {
                        notes.add(BenchSLMNoteCall(parsed.text))
                        consumed = true
                    }
                    is BenchCommand.DeductReagent -> {
                        reagentActions.add(
                            BenchSLMReagentActionCall(
                                reagentQuery = parsed.reagentQuery,
                                quantity = parsed.quantity,
                                unit = parsed.unit,
                                actionType = "reserve"
                            )
                        )
                        consumed = true
                    }
                    BenchCommand.StartTimer -> {
                        timers.add(BenchSLMTimerCall(action = "start"))
                        consumed = true
                    }
                    BenchCommand.StopTimer -> {
                        timers.add(BenchSLMTimerCall(action = "stop"))
                        consumed = true
                    }
                    BenchCommand.ResetTimer -> {
                        timers.add(BenchSLMTimerCall(action = "reset"))
                        consumed = true
                    }
                    else -> Unit
                }
            }

            if (!consumed) {
                if (lower.contains("instead of") || lower.contains("rather than") || lower.contains("substituted")) {
                    variations.add(BenchSLMVariationCall(clause))
                } else {
                    notes.add(BenchSLMNoteCall(clause))
                }
            }
        }

        return BenchSLMToolProposal(
            reagentActions = reagentActions,
            variations = variations,
            notes = notes,
            timers = timers,
            metadataUpdates = metadataUpdates
        ).sanitized()
    }

    fun clauses(text: String): List<String> = splitClauses(text)

    private fun splitClauses(text: String): List<String> {
        val normalized = connectorRegex.replace(text, "\n")
        return normalized
            .split("\n")
            .map { it.trim().trim('.', ',', ';').trim() }
            .filter { it.isNotEmpty() }
    }

    private fun extractReagentAndVariation(clause: String): Pair<BenchSLMReagentActionCall, String?>? {
        val match = reagentAndVariationRegex.find(clause) ?: return null
        val qty = match.groupValues[1].toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
        val rawUnit = match.groupValues[2].lowercase()
        val canonicalUnit = unitMap[rawUnit] ?: return null
        val reagentQuery = match.groupValues[3].trim()
        if (reagentQuery.isEmpty()) return null
        val variationText = match.groupValues[4].takeIf { it.isNotBlank() }?.let { clause }
        val call = BenchSLMReagentActionCall(
            reagentQuery = reagentQuery,
            quantity = qty,
            unit = canonicalUnit,
            actionType = "reserve"
        )
        return call to variationText
    }

    private fun extractTimer(clause: String, lower: String): BenchSLMTimerCall? {
        if (BenchNarrationGuards.timerMention(clause)?.negated == true) return null
        val spokenDuration = BenchNarrationGuards.durationSeconds(clause)
        if (lower.contains("pause timer") || lower.contains("stop timer") || lower.contains("pausing timer") || lower.contains("stopping timer")) {
            return BenchSLMTimerCall(action = "stop")
        }
        if (lower.contains("reset timer") || lower.contains("resetting timer")) {
            return BenchSLMTimerCall(action = "reset")
        }
        if (startStepTimerRegex.containsMatchIn(clause)) {
            val label = startStepTimerPrefixRegex.replace(clause, "").trim().takeIf { it.isNotEmpty() }
            return BenchSLMTimerCall(action = "start", label = label, durationSeconds = spokenDuration)
        }
        val match = timedIncubationRegex.find(clause) ?: return null
        val tail = timerTailPrefixRegex.replace(match.groupValues[1].trim(), "").trim()
        val label = tail.takeIf { it.isNotEmpty() } ?: clause
        return BenchSLMTimerCall(action = "start", label = label, durationSeconds = spokenDuration)
    }
}
