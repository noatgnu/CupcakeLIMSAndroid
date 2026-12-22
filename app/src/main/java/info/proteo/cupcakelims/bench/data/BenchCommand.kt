package info.proteo.cupcakelims.bench.data

enum class BenchFeedbackVerbosity(val wireValue: String, val label: String) {
    QUIET("quiet", "Quiet"),
    EARCONS_ONLY("earconsOnly", "Earcons Only"),
    FULL_READBACK("fullReadback", "Full Readback");

    companion object {
        fun fromWireValue(value: String?): BenchFeedbackVerbosity =
            entries.firstOrNull { it.wireValue == value } ?: FULL_READBACK
    }
}

enum class BenchEarconKind {
    LISTENING,
    CAPTURED,
    CONFIRM_NEEDED,
    ERROR,
    TIMER_WARNING,
    TIMER_DONE
}

enum class BenchCommandTrigger {
    PUSH_TO_TALK_START,
    PUSH_TO_TALK_STOP,
    PUSH_TO_TALK_TOGGLE,
    NEXT_STEP,
    PREVIOUS_STEP,
    TOGGLE_TIMER,
    TAKE_PHOTO,
    LOG_BLE_READING,
    CAPTURE_OCR,
    TOGGLE_STEP_COMPLETE,
    MARK_REAGENT_DONE,
    TOGGLE_FOCUS_MODE,
    CONFIRM,
    CANCEL
}

sealed interface BenchCommand {
    val requiresConfirmation: Boolean
        get() = false

    data object NextStep : BenchCommand
    data object PreviousStep : BenchCommand
    data class GoToStep(val stepNumber: Int) : BenchCommand
    data object ReadStep : BenchCommand
    data object ReadReagents : BenchCommand
    data object StartTimer : BenchCommand
    data object StopTimer : BenchCommand
    data object ResetTimer : BenchCommand {
        override val requiresConfirmation: Boolean = true
    }
    data class AddNote(val text: String) : BenchCommand
    data class AddVariation(val text: String) : BenchCommand {
        override val requiresConfirmation: Boolean = true
    }
    data object RecordAudio : BenchCommand
    data object TakePhoto : BenchCommand
    data class ReadDisplay(val kind: String?) : BenchCommand
    data class OpenOCRStream(val kind: String?) : BenchCommand
    data class ConnectSensor(val kind: String?) : BenchCommand
    data object LogSensorReading : BenchCommand
    data class DeductReagent(
        val quantity: Double,
        val unit: String,
        val reagentQuery: String
    ) : BenchCommand {
        override val requiresConfirmation: Boolean = true
    }
    data class SetMetadata(
        val columnQuery: String,
        val valueQuery: String
    ) : BenchCommand {
        override val requiresConfirmation: Boolean = true
    }
    data class CalculateMolarity(
        val concentration: Double,
        val concentrationUnit: String,
        val volume: Double,
        val volumeUnit: String,
        val reagentQuery: String
    ) : BenchCommand
    data class ToggleStepComplete(val completed: Boolean?) : BenchCommand
    data class MarkReagentDone(val reagentQuery: String?) : BenchCommand
    data class ToggleFocusMode(val enabled: Boolean?) : BenchCommand
    data object Confirm : BenchCommand
    data object Cancel : BenchCommand
    data object UndoLast : BenchCommand
    data class Unknown(val transcript: String) : BenchCommand
}

data class BenchReagentCandidate(
    val clientId: String,
    val name: String,
    val molecularWeight: Double? = null,
    val currentQuantity: Double = 0.0,
    val unit: String = ""
)

data class BenchMetadataColumnCandidate(
    val serverId: Long,
    val name: String,
    val displayName: String? = null,
    val ontologyType: String? = null
)

data class BenchFavouriteCandidate(
    val columnName: String,
    val value: String,
    val displayValue: String? = null
)

data class BenchOntologyCandidate(
    val displayName: String,
    val formattedValue: String
)

data class BenchMolarityCalculationResult(
    val massGrams: Double,
    val displayValue: Double,
    val displayUnit: String,
    val spokenSummary: String
)

data class BenchAuditEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val transcript: String,
    val summary: String,
    val isError: Boolean = false
)

object BenchContextualVocabulary {
    val staticCommandTerms: List<String> = listOf(
        "Next step",
        "Previous step",
        "Go to step",
        "Read step",
        "Read reagents",
        "Start timer",
        "Stop timer",
        "Pause timer",
        "Reset timer",
        "Take photo",
        "Record audio",
        "Read balance",
        "Read pH",
        "Read temperature",
        "Read display",
        "Start OCR stream",
        "Record display",
        "Connect sensor",
        "Connect balance",
        "Connect pH meter",
        "Log sensor reading",
        "Add note",
        "Variation",
        "Used",
        "Reserve",
        "Deduct",
        "Set instrument",
        "Molarity",
        "Check off step",
        "Mark step done",
        "Mark reagent done",
        "Focus mode",
        "Exit focus mode",
        "Confirm",
        "Cancel",
        "Undo last",
        "microliters",
        "milliliters",
        "micrograms",
        "milligrams",
        "millimolar",
        "micromolar"
    )

    fun build(
        protocolTerms: List<String>,
        storedReagentNames: List<String>,
        favouriteDisplayNames: List<String>,
        ontologyTerms: List<String> = emptyList()
    ): List<String> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (group in listOf(staticCommandTerms, protocolTerms, storedReagentNames, favouriteDisplayNames, ontologyTerms)) {
            for (term in group) {
                val trimmed = term.trim()
                if (trimmed.isEmpty()) continue
                if (seen.add(trimmed.lowercase())) {
                    result.add(trimmed)
                }
            }
        }
        return result
    }
}
