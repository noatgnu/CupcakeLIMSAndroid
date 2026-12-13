package info.proteo.cupcakelims.wear.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

object WearBenchWireKeys {
    const val SNAPSHOT_DATA_PATH = "/cupcake/bench/snapshot"
    const val ACTION_BATCH_PATH = "/cupcake/bench/actions"
    const val AUDIO_CHANNEL_PATH_PREFIX = "/cupcake/bench/audio/"
    const val SYNC_REQUEST_PATH = "/cupcake/bench/request_sync"
    const val SNAPSHOT_JSON_KEY = "snapshot_json"
    const val SNAPSHOT_TIMESTAMP_KEY = "generated_at_epoch_ms"
    const val MAX_PINNED_SESSIONS = 3
    const val MAX_TOTAL_SESSIONS = 4
    const val MAX_RECENT_NOTES_PER_STEP = 5

    val DEFAULT_QUICK_NOTE_PRESETS = listOf(
        "Step complete",
        "On ice",
        "Checked pH",
        "Cleared supernatant",
        "Sample aliquoted"
    )
}

@Serializable
data class WearBenchSnapshot(
    val schemaVersion: Int = 1,
    val generatedAtEpochMs: Long = System.currentTimeMillis(),
    val instanceLabel: String = "Cupcake LIMS",
    val sessions: List<WearBenchSession> = emptyList(),
    val quickNotePresets: List<String> = WearBenchWireKeys.DEFAULT_QUICK_NOTE_PRESETS
)

@Serializable
data class WearBenchSession(
    val sessionClientId: String,
    val sessionServerId: Long? = null,
    val name: String,
    val activeStepIndex: Int = 0,
    val isPinned: Boolean = false,
    val metadataSummary: List<WearBenchMetadataItem> = emptyList(),
    val steps: List<WearBenchStep> = emptyList()
)

@Serializable
data class WearBenchStep(
    val stepClientId: String,
    val stepServerId: Long? = null,
    val sectionTitle: String,
    val stepNumber: Int,
    val plainInstructions: String,
    val presetDurationSeconds: Int? = null,
    val timer: WearBenchTimerState? = null,
    val reagents: List<WearBenchStepReagent> = emptyList(),
    val recentNotes: List<WearBenchNote> = emptyList()
) {
    val hasPresetTimer: Boolean
        get() = (presetDurationSeconds ?: 0) > 0
}

@Serializable
data class WearBenchTimerState(
    val timeKeeperClientId: String? = null,
    val started: Boolean = false,
    val startTimeEpochMs: Long? = null,
    val currentDurationSeconds: Int = 0,
    val originalDurationSeconds: Int = 0
) {
    fun remainingSeconds(atEpochMs: Long): Int {
        if (!started || startTimeEpochMs == null) {
            return maxOf(0, currentDurationSeconds)
        }
        val elapsedSec = maxOf(0, ((atEpochMs - startTimeEpochMs) / 1000L).toInt())
        return maxOf(0, currentDurationSeconds - elapsedSec)
    }
}

@Serializable
data class WearBenchStepReagent(
    val stepReagentServerId: Long? = null,
    val reagentName: String,
    val requiredQuantity: Double,
    val unit: String,
    val linkedStoredReagentClientId: String? = null,
    val storedReagentCurrentQuantity: Double? = null,
    val storedReagentUnit: String? = null,
    val locationBreadcrumb: String? = null
)

@Serializable
data class WearBenchNote(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class WearBenchMetadataItem(
    val label: String,
    val value: String
)

@Serializable
enum class WearBenchTimerOperation {
    START,
    PAUSE,
    RESET
}

@Serializable
sealed class WearBenchActionKind {
    @Serializable
    @SerialName("step_progress")
    data class StepProgress(val activeStepIndex: Int) : WearBenchActionKind()

    @Serializable
    @SerialName("timer")
    data class Timer(val operation: WearBenchTimerOperation) : WearBenchActionKind()

    @Serializable
    @SerialName("add_note")
    data class AddNote(val text: String) : WearBenchActionKind()

    @Serializable
    @SerialName("add_variation")
    data class AddVariation(val text: String) : WearBenchActionKind()

    @Serializable
    @SerialName("reserve_reagent")
    data class ReserveReagent(
        val stepReagentServerId: Long? = null,
        val storedReagentClientId: String,
        val reagentName: String,
        val quantity: Double,
        val unit: String
    ) : WearBenchActionKind()

    @Serializable
    @SerialName("audio_note")
    data class AudioNote(
        val audioFileName: String,
        val durationSeconds: Double
    ) : WearBenchActionKind()
}

@Serializable
data class WearBenchAction(
    val actionId: String = UUID.randomUUID().toString(),
    val sessionClientId: String,
    val stepClientId: String? = null,
    val occurredAtEpochMs: Long = System.currentTimeMillis(),
    val kind: WearBenchActionKind
)

@Serializable
data class WearBenchTileSummary(
    val sessionClientId: String,
    val sessionName: String,
    val stepNumber: Int,
    val totalSteps: Int,
    val sectionTitle: String,
    val timerRunning: Boolean,
    val timerEndEpochMs: Long? = null,
    val timerRemainingSeconds: Int? = null,
    val timerPresetSeconds: Int? = null,
    val pendingActionCount: Int = 0
)

@Serializable
data class WearBenchActiveTimer(
    val sessionClientId: String,
    val sessionName: String,
    val stepClientId: String,
    val stepNumber: Int,
    val totalSteps: Int,
    val sectionTitle: String,
    val remainingSeconds: Int,
    val endEpochMs: Long,
    val presetDurationSeconds: Int
)
