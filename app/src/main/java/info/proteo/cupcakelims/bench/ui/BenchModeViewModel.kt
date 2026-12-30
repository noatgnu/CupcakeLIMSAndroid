package info.proteo.cupcakelims.bench.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchAudioFeedback
import info.proteo.cupcakelims.bench.data.BenchAuditEntry
import info.proteo.cupcakelims.bench.data.BenchBLEController
import info.proteo.cupcakelims.bench.data.BenchBLEReading
import info.proteo.cupcakelims.bench.data.BenchBLESessionFormatter
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchCommand
import info.proteo.cupcakelims.bench.data.BenchCommandParser
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.bench.data.BenchContextualVocabulary
import info.proteo.cupcakelims.bench.data.BenchEarconKind
import info.proteo.cupcakelims.bench.data.BenchEntityResolver
import info.proteo.cupcakelims.bench.data.BenchFavouriteCandidate
import info.proteo.cupcakelims.bench.data.BenchFeedbackVerbosity
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import info.proteo.cupcakelims.bench.data.BenchLiveSpeechController
import info.proteo.cupcakelims.bench.data.BenchMediaButtonTrigger
import info.proteo.cupcakelims.bench.data.BenchMetadataColumnCandidate
import info.proteo.cupcakelims.bench.data.BenchOCRCaptureQuality
import info.proteo.cupcakelims.bench.data.BenchOCRInstrumentPreset
import info.proteo.cupcakelims.bench.data.BenchOntologyCandidate
import info.proteo.cupcakelims.bench.data.BenchReagentCandidate
import info.proteo.cupcakelims.bench.data.BenchRunningTimerSnapshot
import info.proteo.cupcakelims.bench.data.BenchSLMContext
import info.proteo.cupcakelims.bench.data.BenchSLMNarrationExtractor
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.bench.data.BenchTimerMilestoneTracker
import info.proteo.cupcakelims.bench.data.BenchUnitConverter
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.SdrfColumnOntologyMapping
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionNotesRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import info.proteo.cupcakelims.session.ui.remainingSeconds
import info.proteo.cupcakelims.storage.data.BenchScanSuggestionCalculator
import info.proteo.cupcakelims.storage.data.BenchStepReagentInput
import info.proteo.cupcakelims.storage.data.CupcakeBenchAction
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.PendingBenchModeInterruption
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.DictationTermContext
import info.proteo.cupcakelims.transcription.data.ProtocolTranscriptionContext
import info.proteo.cupcakelims.transcription.data.TranscriptionTermRepository
import info.proteo.cupcakelims.ui.restored.locksServerRecords
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import info.proteo.cupcakelims.ui.text.htmlToPlainText
import info.proteo.cupcakelims.wear.WatchSync
import info.proteo.cupcakelims.wear.shared.CupcakeDuration
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class BenchStepEntry(
    val sectionTitle: String,
    val step: ProtocolStepEntity
)

sealed interface BenchSLMResolvedActionKind {
    data class ReagentAction(
        val storedReagentClientId: String,
        val reagentName: String,
        val quantity: Double,
        val unit: String,
        val actionType: String,
        val stepClientId: String? = null
    ) : BenchSLMResolvedActionKind

    data class AddVariation(
        val stepClientId: String,
        val text: String
    ) : BenchSLMResolvedActionKind

    data class AddNote(
        val stepClientId: String,
        val text: String
    ) : BenchSLMResolvedActionKind

    data class TimerAction(
        val action: String,
        val label: String?,
        val stepClientId: String? = null
    ) : BenchSLMResolvedActionKind

    data class SetMetadata(
        val columnName: String,
        val value: String,
        val sourceLabel: String,
        val isNewColumn: Boolean = false
    ) : BenchSLMResolvedActionKind
}

data class BenchSLMResolvedItem(
    val id: String = UUID.randomUUID().toString(),
    val isIncluded: Boolean = true,
    val title: String,
    val detail: String,
    val kind: BenchSLMResolvedActionKind
)

data class BenchSLMResolvedProposal(
    val transcript: String,
    val engineLabel: String,
    val rawJSON: String,
    val items: List<BenchSLMResolvedItem>,
    val unresolvedWarnings: List<String> = emptyList()
)

sealed interface PendingBenchMutation {
    val promptText: String
    val transcript: String

    data class DeductReagent(
        val storedReagentClientId: String,
        val reagentName: String,
        val quantity: Double,
        val unit: String,
        override val transcript: String,
        val spoken: String = "${formatQty(quantity)} $unit",
        val stepClientId: String? = null
    ) : PendingBenchMutation {
        override val promptText: String = "Reserve ${amountLabel(spoken, quantity, unit)} of $reagentName. Confirm?"
    }

    data class SetMetadata(
        val columnName: String,
        val value: String,
        val isNewColumn: Boolean,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String =
            "Set $columnName${if (isNewColumn) " (new column)" else ""} to $value. Confirm?"
    }

    data class AddVariation(
        val stepClientId: String,
        val text: String,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String = "Log variation: $text. Confirm?"
    }

    data class ResetTimer(
        val timeKeeperClientId: String,
        val stepNumber: Int,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String = "Reset timer for step $stepNumber. Confirm?"
    }

    data class SlmBatch(
        val proposal: BenchSLMResolvedProposal
    ) : PendingBenchMutation {
        override val transcript: String = proposal.transcript
        override val promptText: String
            get() {
                val count = proposal.items.count { it.isIncluded }
                return "Apply $count action${if (count == 1) "" else "s"} from narration?"
            }
    }

    companion object {
        fun formatQty(value: Double): String =
            if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

        fun amountLabel(spoken: String, quantity: Double, unit: String): String {
            val stock = "${formatQty(quantity)} $unit"
            return if (spoken == stock) stock else "$spoken ($stock from stock)"
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = BenchModeViewModel.Factory::class)
class BenchModeViewModel @AssistedInject constructor(
    @Assisted val sessionClientId: String,
    instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository,
    private val protocolRepository: ProtocolRepository,
    private val reagentRepository: ReagentRepository,
    private val storageLocationRepository: StorageLocationRepository,
    private val instrumentRepository: InstrumentRepository,
    private val sessionNotesRepository: SessionNotesRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val ontologySuggester: MetadataOntologySuggester,
    private val offlineOntologySearch: OfflineOntologySearch,
    private val appearanceStore: AppearanceStore,
    private val transcriptionStore: TranscriptionStore,
    private val benchChecklistStore: BenchChecklistStore,
    private val wakeWordModelStore: BenchWakeWordModelStore,
    private val benchSlmEngine: OnDeviceLanguageModel,
    val audioFeedback: BenchAudioFeedback,
    val speechController: BenchLiveSpeechController,
    val wakeWordEngine: WakeWordDetector,
    val mediaButtonTrigger: BenchMediaButtonTrigger,
    val nfcController: CupcakeNFCController,
    val bleController: BenchBLEController,
    private val wearBenchSyncManager: WatchSync,
    private val transcriptionTermRepository: TranscriptionTermRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(sessionClientId: String): BenchModeViewModel
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val isTutorialNotebook: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Tutorial }
        .stateIn(viewModelScope, SharingStarted.Eagerly, instanceRepository.currentContext() is ActiveContext.Tutorial)

    private fun currentChecklistContextKey(): String =
        PendingAnnotationFileStorage.contextKey(activeContext.value.instanceIdOrNull())

    val checklistProgress: StateFlow<BenchSessionChecklistProgress> = activeContext
        .flatMapLatest { ctx ->
            benchChecklistStore.observeSession(
                PendingAnnotationFileStorage.contextKey(ctx.instanceIdOrNull()),
                sessionClientId
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BenchSessionChecklistProgress())

    var isFocusMode by mutableStateOf(false)
        private set

    var showSimulatedController by mutableStateOf(false)
        private set

    fun openSimulatedController() {
        showSimulatedController = true
    }

    fun dismissSimulatedController() {
        showSimulatedController = false
    }

    fun toggleFocusMode(enabled: Boolean? = null, transcript: String = "Focus mode") {
        val next = enabled ?: !isFocusMode
        isFocusMode = next
        viewModelScope.launch {
            appearanceStore.setBenchFocusModeEnabled(next)
        }
        val summary = if (next) "Focus Mode enabled." else "Focus Mode exited."
        statusBanner = summary
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity, showsVisualCue = false)
        audioFeedback.speak(summary, verbosity)
        recordAudit(transcript, summary)
    }

    fun toggleStepComplete(completed: Boolean? = null, transcript: String = "Check off step") {
        val step = currentStep() ?: return
        val stepNum = currentStepIndex + 1
        val contextKey = currentChecklistContextKey()
        viewModelScope.launch {
            val isNowDone = if (completed == null) {
                benchChecklistStore.toggleStep(contextKey, sessionClientId, step.clientId)
            } else {
                benchChecklistStore.setStepCompleted(contextKey, sessionClientId, step.clientId, completed)
                completed
            }
            val summary = if (isNowDone) "Step $stepNum marked done." else "Step $stepNum marked not done."
            statusBanner = summary
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak(summary, verbosity)
            recordAudit(transcript, summary)
        }
    }

    fun toggleReagentComplete(
        stepReagent: StepReagentEntity,
        completed: Boolean? = null,
        transcript: String = "Mark reagent done"
    ) {
        val contextKey = currentChecklistContextKey()
        viewModelScope.launch {
            val isNowDone = if (completed == null) {
                benchChecklistStore.toggleReagent(contextKey, sessionClientId, stepReagent.clientId)
            } else {
                benchChecklistStore.setReagentCompleted(contextKey, sessionClientId, stepReagent.clientId, completed)
                completed
            }
            val summary = if (isNowDone) {
                "${stepReagent.reagentName} marked done."
            } else {
                "${stepReagent.reagentName} marked not done."
            }
            statusBanner = summary
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak(summary, verbosity)
            recordAudit(transcript, summary)
        }
    }

    fun markReagentDone(reagentQuery: String?, transcript: String = "Mark reagent done") {
        val reagents = currentStepReagents
        if (reagents.isEmpty()) {
            reportError("No reagents attached to this step.", transcript)
            return
        }
        val progress = checklistProgress.value
        val target = if (reagentQuery.isNullOrBlank()) {
            reagents.firstOrNull { !progress.isReagentCompleted(it.clientId) }
        } else {
            val q = reagentQuery.trim().lowercase()
            reagents.firstOrNull { it.reagentName.equals(q, ignoreCase = true) }
                ?: reagents.firstOrNull { it.reagentName.lowercase().contains(q) }
                ?: reagents.firstOrNull { q.contains(it.reagentName.lowercase()) }
        }
        if (target == null) {
            val msg = if (reagentQuery.isNullOrBlank()) {
                "All reagents on this step are already marked done."
            } else {
                "No step reagent matched \"$reagentQuery\"."
            }
            reportError(msg, transcript)
            return
        }
        toggleReagentComplete(target, completed = true, transcript = transcript)
    }

    fun requestResetTimer(timeKeeperClientId: String? = null, transcript: String = "Reset timer") {
        val step = currentStep() ?: return
        val tk = timeKeeperClientId?.let { id -> timeKeepers.value.values.firstOrNull { it.clientId == id } }
            ?: timeKeepers.value[step.clientId]
        if (tk == null) {
            reportError("No timer to reset on this step.", transcript)
            return
        }
        val mutation = PendingBenchMutation.ResetTimer(
            timeKeeperClientId = tk.clientId,
            stepNumber = currentStepIndex + 1,
            transcript = transcript
        )
        pendingConfirmation = mutation
        statusBanner = mutation.promptText
        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
        audioFeedback.speak(mutation.promptText, verbosity)
    }

    fun triggerPhotoCapture(transcript: String = "Take photo") {
        if (isTutorialNotebook.value) {
            val step = currentStep() ?: return
            viewModelScope.launch {
                val instanceId = activeContext.first().instanceIdOrNull()
                sessionRepository.createImageAnnotation(instanceId, sessionClientId, step.clientId, SIMULATED_TUTORIAL_PNG)
                statusBanner = "Simulated photo saved."
                recordAudit(transcript, "Saved simulated tutorial photo to step ${currentStepIndex + 1}.")
                audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                audioFeedback.speak("Simulated photo saved.", verbosity)
            }
            return
        }
        photoCaptureRequested = true
        statusBanner = "Opening camera"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
    }

    val session: StateFlow<SessionEntity?> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeSession(ctx.instanceIdOrNull(), sessionClientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sessionNotes: StateFlow<List<StepAnnotationEntity>> = activeContext
        .flatMapLatest { ctx -> sessionNotesRepository.observeSessionNotes(ctx.instanceIdOrNull(), sessionClientId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var valuesTargetClientId by mutableStateOf<String?>(null)
        private set

    val valuesTarget: StepAnnotationEntity?
        get() {
            val notes = sessionNotes.value
            return valuesTargetClientId?.let { id -> notes.firstOrNull { it.clientId == id } }
                ?: notes.firstOrNull {
                    it.annotationType == "text" && it.annotationText.trim() == SessionNotesRepository.BENCH_VALUES_TITLE
                }
        }

    val valuesTargetLabel: String
        get() = valuesTarget?.let(::noteLabel) ?: "New \"${SessionNotesRepository.BENCH_VALUES_TITLE}\" note"

    fun noteLabel(note: StepAnnotationEntity): String {
        val text = note.annotationText.trim().lineSequence().firstOrNull().orEmpty()
        return when {
            text.isNotEmpty() -> text.take(40)
            note.annotationType == "text" -> "Untitled note"
            else -> "${note.annotationType.replaceFirstChar { it.uppercase() }} note"
        }
    }

    fun selectValuesTarget(noteClientId: String?) {
        valuesTargetClientId = noteClientId
        sessionNotesRepository.setBenchValuesTarget(activeContext.value.instanceIdOrNull(), sessionClientId, noteClientId)
    }

    private suspend fun valuesTargetColumns(instanceId: String?): List<MetadataColumnDto> {
        val target = valuesTarget ?: return emptyList()
        return sessionNotesRepository.loadNoteTable(instanceId, target.clientId)?.columns.orEmpty()
            .filter { !it.readonly && !it.hidden }
    }

    private data class BenchColumnTarget(val name: String, val ontologyType: String?, val isNew: Boolean)

    private suspend fun resolveBenchColumn(instanceId: String?, query: String): BenchColumnTarget? {
        val candidates = valuesTargetColumns(instanceId).map {
            BenchMetadataColumnCandidate(it.id, it.name, it.displayName, it.ontologyType)
        }
        BenchEntityResolver.bestColumnMatch(query, candidates)?.let {
            return BenchColumnTarget(it.name, it.ontologyType, false)
        }
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return null
        return BenchColumnTarget(cleaned.replaceFirstChar { it.uppercase() }, null, true)
    }

    private suspend fun recordBenchValue(instanceId: String?, columnName: String, value: String): String? {
        val existing = valuesTarget
        if (existing != null && existing.serverId != null && activeContext.value.locksServerRecords) return null
        val noteClientId = runCatching {
            sessionNotesRepository.recordBenchValue(instanceId, sessionClientId, existing?.clientId, columnName, value)
        }.getOrElse { if (it is CancellationException) throw it else return null }
        if (existing == null) valuesTargetClientId = noteClientId
        return "Set $columnName to $value in $valuesTargetLabel."
    }

    val protocolsWithSections: StateFlow<List<ProtocolWithSectionsAndSteps>> = session
        .map { it?.protocolClientIds.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { protocolClientIds ->
            val instanceId = activeContext.value.instanceIdOrNull()
            if (protocolClientIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(protocolClientIds.map { protocolRepository.observeProtocolWithSectionsAndSteps(instanceId, it) }) { array ->
                    array.filterNotNull().toList()
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val orderedSteps: StateFlow<List<BenchStepEntry>> = protocolsWithSections
        .map { list ->
            list.flatMap { proto ->
                proto.sections.sortedBy { it.section.order }.flatMap { sec ->
                    val title = sec.section.sectionDescription?.takeIf { it.isNotBlank() } ?: proto.protocol.protocolTitle
                    sec.steps.sortedBy { it.order }.map { BenchStepEntry(title, it) }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stepAnnotations: StateFlow<Map<String, List<StepAnnotationEntity>>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeStepAnnotations(ctx.instanceIdOrNull(), sessionClientId) }
        .map { list -> list.filterNot { it.scratched }.groupBy { it.stepClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val timeKeepers: StateFlow<Map<String, TimeKeeperEntity>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeTimeKeepers(ctx.instanceIdOrNull(), sessionClientId) }
        .map { list -> list.mapNotNull { tk -> tk.stepClientId?.let { it to tk } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val allStoredReagents: StateFlow<List<StoredReagentEntity>> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeAllAvailableStoredReagents(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allStorageLocations: StateFlow<List<StorageLocationEntity>> = activeContext
        .flatMapLatest { ctx -> storageLocationRepository.observeAll(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var currentStepIndex by mutableIntStateOf(0)
        private set

    var currentStepReagents by mutableStateOf<List<StepReagentEntity>>(emptyList())
        private set

    var verbosity by mutableStateOf(BenchFeedbackVerbosity.FULL_READBACK)
        private set

    var statusBanner by mutableStateOf("Ready for voice or hotkey command")
        private set

    var pendingConfirmation by mutableStateOf<PendingBenchMutation?>(null)
        private set

    var auditLog by mutableStateOf<List<BenchAuditEntry>>(emptyList())
        private set

    var manualCommandText by mutableStateOf("")
        private set

    var photoCaptureRequested by mutableStateOf(false)
        private set

    var isProcessingSLM by mutableStateOf(false)
        private set

    val benchSlmEnabled: StateFlow<Boolean> = transcriptionStore.benchSlmEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setBenchSlmEnabled(enabled: Boolean) {
        viewModelScope.launch { transcriptionStore.setBenchSlmEnabled(enabled) }
    }

    fun toggleSlmProposalItem(id: String) {
        val current = pendingConfirmation as? PendingBenchMutation.SlmBatch ?: return
        val updatedItems = current.proposal.items.map { item ->
            if (item.id == id) item.copy(isIncluded = !item.isIncluded) else item
        }
        pendingConfirmation = PendingBenchMutation.SlmBatch(current.proposal.copy(items = updatedItems))
    }

    val wakeWordEnabled: StateFlow<Boolean> = transcriptionStore.wakeWordEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val hapticsEnabled: StateFlow<Boolean> = transcriptionStore.benchHapticsEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val benchInputConfig: StateFlow<BenchInputConfiguration> = appearanceStore.benchInputConfig
        .stateIn(viewModelScope, SharingStarted.Eagerly, BenchInputConfiguration.DEFAULT)

    val wakeWordPhrase: StateFlow<String> = transcriptionStore.wakeWordPhrase
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchWakeWordModelStore.DEFAULT_PHRASE)

    val wakeWordSensitivity: StateFlow<BenchWakeWordSensitivity> = transcriptionStore.wakeWordSensitivity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchWakeWordSensitivity.NORMAL_LAB)

    val ocrCaptureQuality: StateFlow<BenchOCRCaptureQuality> = transcriptionStore.ocrCaptureQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchOCRCaptureQuality.MAXIMUM)

    fun setOCRCaptureQuality(quality: BenchOCRCaptureQuality) {
        viewModelScope.launch { transcriptionStore.setOCRCaptureQuality(quality) }
    }

    val isWakeWordModelDownloaded: Boolean
        get() = wakeWordModelStore.isDownloaded()

    private var lastAddedNoteClientId: String? = null
    private var isBenchActive = false
    private var resumeWakeWordJob: Job? = null
    private var timerMilestoneJob: Job? = null
    private val timerMilestoneTracker = BenchTimerMilestoneTracker()
    private var activeWakeConfig: Pair<String, BenchWakeWordSensitivity>? = null

    init {
        audioFeedback.ensureInitialized()
        viewModelScope.launch {
            appearanceStore.benchFocusModeEnabled.collect { enabled ->
                isFocusMode = enabled
            }
        }
        viewModelScope.launch {
            hapticsEnabled.collect { audioFeedback.hapticsEnabled = it }
        }
        valuesTargetClientId = sessionNotesRepository.benchValuesTarget(instanceRepository.currentContext().instanceIdOrNull(), sessionClientId)
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            runCatching { sessionNotesRepository.refreshSessionNotes(instanceId, sessionClientId) }
                .onFailure { if (it is CancellationException) throw it }
        }
        viewModelScope.launch {
            orderedSteps.collect { steps ->
                if (steps.isNotEmpty()) {
                    currentStepIndex = currentStepIndex.coerceIn(0, steps.lastIndex)
                    refreshCurrentStepReagents()
                }
            }
        }
        viewModelScope.launch {
            combine(
                wakeWordEnabled,
                wakeWordPhrase,
                wakeWordSensitivity,
                speechController.isListening,
                audioFeedback.isSpeaking
            ) { enabled, phrase, sensitivity, listening, speaking ->
                WakeCoordinatorState(enabled, phrase, sensitivity, listening, speaking)
            }.collect { state ->
                syncWakeWordState(state)
            }
        }
    }

    private data class WakeCoordinatorState(
        val enabled: Boolean,
        val phrase: String,
        val sensitivity: BenchWakeWordSensitivity,
        val isListening: Boolean,
        val isSpeaking: Boolean
    )

    fun setBenchActive(active: Boolean) {
        isBenchActive = active
        if (!active) {
            timerMilestoneJob?.cancel()
            timerMilestoneJob = null
            timerMilestoneTracker.reset()
            resumeWakeWordJob?.cancel()
            resumeWakeWordJob = null
            wakeWordEngine.stop()
            activeWakeConfig = null
        } else {
            startTimerMilestoneMonitor()
            syncWakeWordState(
                WakeCoordinatorState(
                    enabled = wakeWordEnabled.value,
                    phrase = wakeWordPhrase.value,
                    sensitivity = wakeWordSensitivity.value,
                    isListening = speechController.isListening.value,
                    isSpeaking = audioFeedback.isSpeaking.value
                )
            )
        }
    }

    private fun startTimerMilestoneMonitor() {
        timerMilestoneJob?.cancel()
        timerMilestoneJob = viewModelScope.launch {
            while (isBenchActive) {
                evaluateRunningTimerMilestones()
                delay(1000L)
            }
        }
    }

    private fun evaluateRunningTimerMilestones() {
        val nowMillis = System.currentTimeMillis()
        val stepsList = orderedSteps.value
        val runningSnapshots = timeKeepers.value.values.mapNotNull { tk ->
            if (!tk.started || tk.startTime.isNullOrBlank()) return@mapNotNull null
            val remaining = remainingSeconds(tk, nowMillis)
            val stepIdx = tk.stepClientId?.let { id -> stepsList.indexOfFirst { it.step.clientId == id } } ?: -1
            val stepLabel = if (stepIdx >= 0) "Step ${stepIdx + 1}" else "active step"
            BenchRunningTimerSnapshot(
                id = tk.clientId,
                stepLabel = stepLabel,
                runSignature = "${tk.startTime}#${tk.currentDuration}",
                totalDurationSeconds = tk.currentDuration,
                remainingSeconds = remaining
            )
        }
        val events = timerMilestoneTracker.evaluate(runningSnapshots)
        for (event in events) {
            statusBanner = event.message
            audioFeedback.playEarcon(event.earconKind, verbosity)
            audioFeedback.speak(event.message, verbosity)
            recordAudit("Timer milestone", event.message)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { transcriptionStore.setBenchHapticsEnabled(enabled) }
    }

    val wakeWordAvailable: Boolean
        get() = wakeWordEngine.isAvailable

    val slmAvailable: Boolean
        get() = benchSlmEngine.isAvailable

    val watchSyncAvailable: Boolean
        get() = wearBenchSyncManager.isAvailable

    fun setWakeWordEnabled(enabled: Boolean) {
        if (!wakeWordEngine.isAvailable) return
        viewModelScope.launch { transcriptionStore.setWakeWordEnabled(enabled) }
    }

    fun setWakeWordSensitivity(sensitivity: BenchWakeWordSensitivity) {
        if (!wakeWordEngine.isAvailable) return
        viewModelScope.launch { transcriptionStore.setWakeWordSensitivity(sensitivity) }
    }

    fun syncToWearWatch() {
        if (!wearBenchSyncManager.isAvailable) return
        wearBenchSyncManager.requestSnapshotPush(
            activeSessionClientId = sessionClientId,
            activeStepIndex = currentStepIndex
        )
    }

    private fun syncWakeWordState(state: WakeCoordinatorState) {
        resumeWakeWordJob?.cancel()
        resumeWakeWordJob = null

        if (!wakeWordEngine.isAvailable || !isBenchActive || !state.enabled || !wakeWordModelStore.isDownloaded() || !wakeWordEngine.hasRecordPermission()) {
            wakeWordEngine.stop()
            activeWakeConfig = null
            return
        }

        if (state.isListening || state.isSpeaking || ocrCaptureMode != null || showScanStand) {
            wakeWordEngine.pause()
            return
        }

        val desiredConfig = state.phrase to state.sensitivity
        val configChanged = activeWakeConfig != null && activeWakeConfig != desiredConfig
        if (configChanged) {
            wakeWordEngine.stop()
            activeWakeConfig = null
        }

        if (wakeWordEngine.isPaused.value && activeWakeConfig == desiredConfig) {
            resumeWakeWordJob = viewModelScope.launch {
                delay(450L)
                if (isBenchActive && wakeWordEnabled.value && ocrCaptureMode == null && !showScanStand && !speechController.isListening.value && !audioFeedback.isSpeaking.value) {
                    wakeWordEngine.resume()
                }
            }
        } else if (!wakeWordEngine.isArmed.value) {
            resumeWakeWordJob = viewModelScope.launch {
                delay(250L)
                if (isBenchActive && wakeWordEnabled.value && ocrCaptureMode == null && !showScanStand && !speechController.isListening.value && !audioFeedback.isSpeaking.value) {
                    activeWakeConfig = desiredConfig
                    wakeWordEngine.start(state.phrase, state.sensitivity) { keyword ->
                        handleWakeWordTriggered(keyword)
                    }
                }
            }
        }
    }

    private fun handleWakeWordTriggered(keyword: String) {
        resumeWakeWordJob?.cancel()
        statusBanner = "Heard \"$keyword\". Listening…"
        if (!speechController.isListening.value) {
            togglePushToTalk()
        }
    }

    override fun onCleared() {
        resumeWakeWordJob?.cancel()
        wakeWordEngine.stop()
        speechController.release()
        audioFeedback.stopSpeaking()
        mediaButtonTrigger.deactivate()
        bleController.disconnect()
        super.onCleared()
    }

    fun onVerbosityChange(newVerbosity: BenchFeedbackVerbosity) {
        verbosity = newVerbosity
    }

    fun onManualCommandChange(text: String) {
        manualCommandText = text
    }

    fun submitManualCommand() {
        val text = manualCommandText.trim()
        if (text.isEmpty()) return
        manualCommandText = ""
        handleUtterance(text)
    }

    fun consumePhotoCaptureRequest() {
        photoCaptureRequested = false
    }

    var ocrCaptureMode by mutableStateOf<BenchOCRCaptureMode?>(null)
        private set

    var ocrCapturePreset by mutableStateOf(BenchOCRInstrumentPreset.GENERAL)
        private set

    var showScanStand by mutableStateOf(false)
        private set

    var showBleSensors by mutableStateOf(false)
        private set

    fun openBleSensors() {
        showBleSensors = true
    }

    fun dismissBleSensors() {
        showBleSensors = false
        bleController.stopScan()
    }

    fun logBleSnapshotReadings(readings: List<BenchBLEReading>, transcript: String = "BLE sensor") {
        val step = currentStep() ?: return
        if (readings.isEmpty()) return
        val noteText = BenchBLESessionFormatter.formatSnapshotNote(readings)
        if (noteText.isEmpty()) return
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.createStepAnnotation(instanceId, sessionClientId, step.clientId, noteText)
            val spokenValues = readings.joinToString(", ") { it.formattedValue }
            statusBanner = "Logged BLE reading: $spokenValues"
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak("Logged $spokenValues.", verbosity)
            recordAudit(transcript, noteText)
        }
    }

    fun logBleContinuousStream(deviceName: String, readings: List<BenchBLEReading>) {
        val step = currentStep() ?: return
        if (readings.isEmpty()) return
        val noteText = BenchBLESessionFormatter.formatContinuousLogNote(deviceName, readings)
        if (noteText.isEmpty()) return
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.createStepAnnotation(instanceId, sessionClientId, step.clientId, noteText)
            val summary = "Saved BLE stream (${readings.size} readings) from $deviceName."
            statusBanner = summary
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak("Saved ${readings.size} sensor readings from $deviceName.", verbosity)
            recordAudit("BLE stream", noteText)
        }
    }

    var unmatchedScanStandBarcode by mutableStateOf<String?>(null)
        private set

    fun openScanStand() {
        unmatchedScanStandBarcode = null
        showScanStand = true
        wakeWordEngine.pause()
    }

    fun dismissScanStand() {
        showScanStand = false
        syncWakeWordState(
            WakeCoordinatorState(
                enabled = wakeWordEnabled.value,
                phrase = wakeWordPhrase.value,
                sensitivity = wakeWordSensitivity.value,
                isListening = speechController.isListening.value,
                isSpeaking = audioFeedback.isSpeaking.value
            )
        )
    }

    fun clearUnmatchedScanStandBarcode() {
        unmatchedScanStandBarcode = null
    }

    val pendingBenchModeInterruption: StateFlow<PendingBenchModeInterruption?> = nfcController.pendingBenchModeInterruption

    fun dismissBenchModeInterruption(): PendingBenchModeInterruption? =
        nfcController.consumePendingBenchModeInterruption()

    suspend fun resolveReagentClientIdForInterruption(serverId: Long): String? {
        val instanceId = activeContext.first().instanceIdOrNull()
        return reagentRepository.getStoredReagentByServerId(instanceId, serverId)?.clientId
    }

    fun handleScannedPayload(raw: String) {
        val payload = CupcakeScanPayloadParser.parse(raw) ?: return
        unmatchedScanStandBarcode = null
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            when (payload) {
                is CupcakeScanPayload.BenchAction -> executeBenchActionCard(payload.action)
                is CupcakeScanPayload.StoredReagent -> {
                    val matched = reagentRepository.getStoredReagentByServerId(instanceId, payload.serverId)
                    if (matched != null) {
                        proposeScannedReagentDeduction(instanceId, matched, "QR scan #${payload.serverId}")
                    } else {
                        reportError("Stored reagent #${payload.serverId} is not in local cache.", "QR scan")
                    }
                }
                is CupcakeScanPayload.Barcode -> {
                    val matched = reagentRepository.findByBarcode(instanceId, payload.value).firstOrNull()
                    if (matched != null) {
                        proposeScannedReagentDeduction(instanceId, matched, "Barcode ${payload.value}")
                    } else {
                        unmatchedScanStandBarcode = payload.value
                        reportError("Barcode ${payload.value} not found in cached inventory.", "Barcode scan")
                    }
                }
                is CupcakeScanPayload.StorageObject -> {
                    val name = storageLocationRepository.getLocation(instanceId, payload.serverId)?.name
                        ?: "Storage #${payload.serverId}"
                    val summary = "Scanned storage location: $name."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit("QR scan", summary)
                }
                is CupcakeScanPayload.Instrument -> {
                    handleScannedInstrument(instanceId, payload.serverId)
                }
                is CupcakeScanPayload.SessionAnnotation -> Unit
            }
        }
    }

    private suspend fun handleScannedInstrument(instanceId: String?, serverId: Long) {
        val instrument = instrumentRepository.observeInstrument(instanceId, serverId).first()
        val instrumentName = instrument?.name ?: "Instrument #$serverId"
        val db = databaseProvider.databaseFor(instanceId)
        val tables = db.cachedMetadataTableDao().getAll().mapNotNull {
            runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull()
        }
        val instrumentColumn = valuesTargetColumns(instanceId).firstOrNull { col ->
            col.name.contains("instrument", ignoreCase = true) ||
                col.displayName?.contains("instrument", ignoreCase = true) == true
        }
        val columnName = instrumentColumn?.name ?: "Instrument"
        val instrumentSpec = instrument?.metadataTableId?.let { tableId ->
            tables.firstOrNull { it.id == tableId }?.columns
                ?.firstOrNull { it.name.contains("instrument", ignoreCase = true) && !it.value.isNullOrBlank() }
                ?.value
        }
        val resolvedValue = if (!instrumentSpec.isNullOrBlank()) {
            instrumentSpec
        } else {
            val favCandidates = db.favouriteMetadataOptionDao().getAll()
                .filterNot { it.pendingDeletion }
                .map { BenchFavouriteCandidate(it.name, it.value.orEmpty(), it.displayValue) }
            val ontologyCandidates = resolveOntologyCandidates(columnName, instrumentColumn?.ontologyType, instrumentName)
            BenchEntityResolver.resolveMetadataValue(
                query = instrumentName,
                columnName = columnName,
                favourites = favCandidates,
                ontologyCandidates = ontologyCandidates
            ).first
        }
        val mutation = PendingBenchMutation.SetMetadata(
            columnName = columnName,
            value = resolvedValue,
            isNewColumn = instrumentColumn == null,
            transcript = "Scanned $instrumentName"
        )
        pendingConfirmation = mutation
        statusBanner = mutation.promptText
        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
        audioFeedback.speak("Scanned $instrumentName. ${mutation.promptText}", verbosity)
        recordAudit("NFC / QR scan", "Scanned $instrumentName, proposed setting $columnName to $resolvedValue in $valuesTargetLabel.")
    }

    private fun executeBenchActionCard(action: CupcakeBenchAction) {
        val label = "QR Card: ${action.displayTitle}"
        when (action) {
            CupcakeBenchAction.NEXT_STEP -> {
                goToNextStep()
                recordAudit(label, "Moved to step ${currentStepIndex + 1}.")
            }
            CupcakeBenchAction.PREVIOUS_STEP -> {
                goToPreviousStep()
                recordAudit(label, "Moved to step ${currentStepIndex + 1}.")
            }
            CupcakeBenchAction.TIMER_TOGGLE -> {
                toggleCurrentTimer()
                recordAudit(label, "Toggled step timer.")
            }
            CupcakeBenchAction.TAKE_PHOTO -> {
                dismissScanStand()
                triggerPhotoCapture(label)
            }
            CupcakeBenchAction.START_NOTE -> {
                dismissScanStand()
                if (!speechController.isListening.value) {
                    togglePushToTalk()
                }
                recordAudit(label, "Started voice note capture.")
            }
            CupcakeBenchAction.READ_DISPLAY -> {
                dismissScanStand()
                openOCRCapture(BenchOCRCaptureMode.STATIC_DISPLAY, BenchOCRInstrumentPreset.GENERAL)
                statusBanner = "Instrument OCR ready"
                audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                audioFeedback.speak("Instrument display reader ready.", verbosity)
                recordAudit(label, "Opened display OCR reader.")
            }
            CupcakeBenchAction.CONFIRM -> commitPendingConfirmation()
            CupcakeBenchAction.CANCEL -> cancelPendingConfirmation()
        }
    }

    private suspend fun proposeScannedReagentDeduction(
        instanceId: String?,
        stored: StoredReagentEntity,
        sourceLabel: String
    ) {
        val activeStep = currentStep()
        val sessionId = session.value?.serverId
        val inputs = currentStepReagents.map { sr ->
            BenchStepReagentInput(
                stepReagentServerId = sr.serverId,
                reagentServerId = sr.reagentServerId,
                reagentName = sr.reagentName,
                requiredQuantity = sr.quantity,
                unit = sr.reagentUnit
            )
        }
        val reservedByStepReagent = mutableMapOf<Long, Double>()
        if (activeStep?.serverId != null) {
            val actions = reagentRepository.observeReagentActions(instanceId, stored.clientId).first()
            actions.filter { act ->
                act.actionType == "reserve" &&
                    act.stepServerId == activeStep.serverId &&
                    (sessionId == null || act.sessionServerId == sessionId)
            }.forEach { act ->
                val srId = act.stepReagentServerId ?: return@forEach
                reservedByStepReagent[srId] = (reservedByStepReagent[srId] ?: 0.0) + act.quantity
            }
        }

        val suggestion = BenchScanSuggestionCalculator.suggest(
            storedReagentServerId = stored.reagentServerId,
            storedReagentName = stored.reagentName,
            storedReagentUnit = stored.reagentUnit,
            stepReagents = inputs,
            alreadyReservedByStepReagentId = reservedByStepReagent
        )
        val stock = BenchUnitConverter.convert(suggestion.quantity, suggestion.unit, stored.reagentUnit)
        if (stock == null) {
            reportError(
                "${stored.reagentName} is stocked in ${stockUnitLabel(stored.reagentUnit)}, so ${PendingBenchMutation.formatQty(suggestion.quantity)} ${suggestion.unit} can't be reserved.",
                sourceLabel
            )
            return
        }
        val mutation = PendingBenchMutation.DeductReagent(
            storedReagentClientId = stored.clientId,
            reagentName = stored.reagentName,
            quantity = stock,
            unit = stored.reagentUnit,
            transcript = sourceLabel,
            spoken = "${PendingBenchMutation.formatQty(suggestion.quantity)} ${suggestion.unit}",
            stepClientId = currentStep()?.clientId
        )
        pendingConfirmation = mutation
        val currentQty = stored.currentQuantity ?: stored.quantity
        val stepNote = if (suggestion.matchesActiveStep) " Matches current step." else ""
        val spoken = "Scanned ${stored.reagentName}. $currentQty ${stored.reagentUnit} remaining.$stepNote ${mutation.promptText}"
        statusBanner = mutation.promptText
        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
        audioFeedback.speak(spoken, verbosity)
        recordAudit(sourceLabel, "Scanned ${stored.reagentName}, proposed deducting ${suggestion.quantity} ${suggestion.unit}.")
    }

    fun bindBarcodeToReagent(reagent: StoredReagentEntity, barcode: String) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            val result = reagentRepository.updateStoredReagent(
                instanceId = instanceId,
                clientId = reagent.clientId,
                storageLocationServerId = reagent.storageLocationServerId,
                molecularWeight = reagent.molecularWeight,
                notes = reagent.notes,
                barcode = barcode.trim(),
                shareable = reagent.shareable,
                accessAll = reagent.accessAll,
                accessUsers = CupcakeScanPayloadParser.parseIdCsv(reagent.accessUsersCsv),
                accessLabGroups = CupcakeScanPayloadParser.parseIdCsv(reagent.accessLabGroupsCsv),
                pngBase64 = reagent.pngBase64,
                expirationDate = reagent.expirationDate,
                lowStockThreshold = reagent.lowStockThreshold,
                notifyOnLowStock = reagent.notifyOnLowStock
            )
            if (result.isSuccess) {
                val summary = "Bound barcode $barcode to ${reagent.reagentName}."
                statusBanner = summary
                audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                audioFeedback.speak(summary, verbosity)
                recordAudit("Bind barcode", summary)
            } else {
                reportError("Could not bind barcode $barcode to ${reagent.reagentName}.", "Bind barcode")
            }
        }
    }

    fun openOCRCapture(
        mode: BenchOCRCaptureMode,
        preset: BenchOCRInstrumentPreset = BenchOCRInstrumentPreset.GENERAL
    ) {
        ocrCapturePreset = preset
        ocrCaptureMode = mode
        wakeWordEngine.pause()
    }

    fun dismissOCRCapture() {
        ocrCaptureMode = null
        syncWakeWordState(
            WakeCoordinatorState(
                enabled = wakeWordEnabled.value,
                phrase = wakeWordPhrase.value,
                sensitivity = wakeWordSensitivity.value,
                isListening = speechController.isListening.value,
                isSpeaking = audioFeedback.isSpeaking.value
            )
        )
    }

    fun onOCRStaticSaved(noteText: String, proofJpeg: ByteArray?) {
        val step = currentStep() ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            sessionRepository.createStepAnnotation(instanceId, sessionClientId, step.clientId, "[OCR] $noteText")
            if (proofJpeg != null && proofJpeg.isNotEmpty()) {
                sessionRepository.createImageAnnotation(instanceId, sessionClientId, step.clientId, proofJpeg)
            }
            val summary = "Saved OCR reading: $noteText"
            statusBanner = summary
            recordAudit("Read display", summary)
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak("Saved reading $noteText.", verbosity)
        }
    }

    fun onOCRStreamSaved(videoBytes: ByteArray, fileExtension: String, vtt: String) {
        val step = currentStep() ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            sessionRepository.createVideoAnnotation(
                instanceId = instanceId,
                sessionClientId = sessionClientId,
                stepClientId = step.clientId,
                videoBytes = videoBytes,
                fileExtension = fileExtension,
                transcription = vtt
            )
            val cueCount = WebVTTFormatter.parse(vtt).size
            val summary = "Saved OCR stream video with $cueCount WebVTT cues."
            statusBanner = summary
            recordAudit("OCR stream", summary)
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak(summary, verbosity)
        }
    }

    fun onPhotoCaptured(bytes: ByteArray) {
        val step = currentStep() ?: return
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.createImageAnnotation(instanceId, sessionClientId, step.clientId, bytes)
            statusBanner = "Photo saved."
            recordAudit("Take photo", "Saved photo to step ${currentStepIndex + 1}.")
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak("Photo saved.", verbosity)
        }
    }

    fun startTimer() {
        val step = currentStep() ?: return
        val duration = step.stepDuration?.takeIf { it > 0 } ?: return
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.startStepTimer(instanceId, sessionClientId, step.clientId, duration)
        }
    }

    fun stopTimer(clientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.stopStepTimer(instanceId, clientId)
        }
    }

    fun resetTimer(clientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.resetStepTimer(instanceId, clientId)
        }
    }

    fun togglePushToTalk() {
        if (speechController.isListening.value) {
            speechController.stopListening(deliverPartial = true)
            return
        }
        val wasWakeArmed = wakeWordEngine.isArmed.value
        resumeWakeWordJob?.cancel()
        wakeWordEngine.pause()
        audioFeedback.stopSpeaking()
        audioFeedback.playEarcon(BenchEarconKind.LISTENING, verbosity)
        viewModelScope.launch {
            if (wasWakeArmed) {
                delay(120L)
            }
            val vocab = buildContextualVocabulary()
            speechController.startListening(
                languageCode = Locale.getDefault().toLanguageTag(),
                vocabulary = vocab
            ) { transcript ->
                handleUtterance(transcript)
            }
        }
    }

    fun handleHardwareTrigger(trigger: BenchCommandTrigger) {
        when (trigger) {
            BenchCommandTrigger.PUSH_TO_TALK_TOGGLE -> togglePushToTalk()
            BenchCommandTrigger.PUSH_TO_TALK_START -> if (!speechController.isListening.value) togglePushToTalk()
            BenchCommandTrigger.PUSH_TO_TALK_STOP -> if (speechController.isListening.value) speechController.stopListening(deliverPartial = true)
            BenchCommandTrigger.NEXT_STEP -> goToNextStep()
            BenchCommandTrigger.PREVIOUS_STEP -> goToPreviousStep()
            BenchCommandTrigger.TOGGLE_TIMER -> toggleCurrentTimer()
            BenchCommandTrigger.TAKE_PHOTO -> triggerPhotoCapture("External controller")
            BenchCommandTrigger.LOG_BLE_READING -> {
                val readings = bleController.latestReadings.value
                if (readings.isNotEmpty()) {
                    logBleSnapshotReadings(readings, "External controller")
                } else {
                    val message = "No BLE sensor reading available to log."
                    statusBanner = message
                    audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
                    audioFeedback.speak(message, verbosity)
                    recordAudit("External controller", message, isError = true)
                }
            }
            BenchCommandTrigger.CAPTURE_OCR -> {
                openOCRCapture(BenchOCRCaptureMode.STATIC_DISPLAY)
                statusBanner = "Instrument OCR ready"
                audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                audioFeedback.speak("Instrument display reader ready.", verbosity)
                recordAudit("External controller", "Opened display OCR reader.")
            }
            BenchCommandTrigger.TOGGLE_STEP_COMPLETE -> toggleStepComplete(completed = null, transcript = "External controller")
            BenchCommandTrigger.MARK_REAGENT_DONE -> markReagentDone(reagentQuery = null, transcript = "External controller")
            BenchCommandTrigger.TOGGLE_FOCUS_MODE -> toggleFocusMode(enabled = null, transcript = "External controller")
            BenchCommandTrigger.CONFIRM -> commitPendingConfirmation()
            BenchCommandTrigger.CANCEL -> cancelPendingConfirmation()
        }
    }

    fun goToNextStep() {
        val steps = orderedSteps.value
        if (currentStepIndex >= steps.lastIndex) {
            statusBanner = "Already on the last step."
            audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
            audioFeedback.speak("Already on the last step.", verbosity)
            return
        }
        currentStepIndex += 1
        statusBanner = "Step ${currentStepIndex + 1} of ${steps.size}"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity, showsVisualCue = false)
        audioFeedback.speak("Step ${currentStepIndex + 1}.", verbosity)
        viewModelScope.launch { refreshCurrentStepReagents() }
    }

    fun goToPreviousStep() {
        val steps = orderedSteps.value
        if (currentStepIndex <= 0) {
            statusBanner = "Already on the first step."
            audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
            audioFeedback.speak("Already on the first step.", verbosity)
            return
        }
        currentStepIndex -= 1
        statusBanner = "Step ${currentStepIndex + 1} of ${steps.size}"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity, showsVisualCue = false)
        audioFeedback.speak("Step ${currentStepIndex + 1}.", verbosity)
        viewModelScope.launch { refreshCurrentStepReagents() }
    }

    fun handleUtterance(transcript: String) {
        viewModelScope.launch {
            val cmd = BenchCommandParser.parse(transcript)
            when (cmd) {
                BenchCommand.Confirm -> {
                    commitPendingConfirmation()
                    return@launch
                }
                BenchCommand.Cancel -> {
                    cancelPendingConfirmation()
                    return@launch
                }
                BenchCommand.UndoLast -> {
                    undoLastAction(transcript)
                    return@launch
                }
                else -> Unit
            }

            if (benchSlmEnabled.value && BenchSLMNarrationExtractor.looksLikeCompoundNarration(transcript)) {
                handleSLMNarration(transcript)
                return@launch
            }

            when (cmd) {
                BenchCommand.Confirm, BenchCommand.Cancel, BenchCommand.UndoLast -> Unit
                BenchCommand.NextStep -> {
                    goToNextStep()
                    recordAudit(transcript, "Moved to step ${currentStepIndex + 1}.")
                }
                BenchCommand.PreviousStep -> {
                    goToPreviousStep()
                    recordAudit(transcript, "Moved to step ${currentStepIndex + 1}.")
                }
                is BenchCommand.GoToStep -> {
                    val steps = orderedSteps.value
                    if (cmd.stepNumber in 1..steps.size) {
                        currentStepIndex = cmd.stepNumber - 1
                        refreshCurrentStepReagents()
                        statusBanner = "Step ${cmd.stepNumber} of ${steps.size}"
                        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity, showsVisualCue = false)
                        audioFeedback.speak("Step ${cmd.stepNumber}.", verbosity)
                        recordAudit(transcript, "Jumped to step ${cmd.stepNumber}.")
                    } else {
                        reportError("Step ${cmd.stepNumber} is out of range.", transcript)
                    }
                }
                BenchCommand.ReadStep -> {
                    val step = currentStep() ?: return@launch
                    val text = StepTemplateRenderer.renderPlainText(step.stepDescription, currentStepReagents)
                    statusBanner = "Reading step ${currentStepIndex + 1}"
                    audioFeedback.speak(text, verbosity, announceWhenScreenReaderActive = true)
                    recordAudit(transcript, "Read step ${currentStepIndex + 1}.")
                }
                BenchCommand.ReadReagents -> {
                    val summary = if (currentStepReagents.isEmpty()) {
                        "No reagents attached to this step."
                    } else {
                        currentStepReagents.joinToString(", ") { "${it.quantity} ${it.reagentUnit} ${it.reagentName}" }
                    }
                    statusBanner = summary
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(transcript, summary)
                }
                BenchCommand.StartTimer -> {
                    val step = currentStep() ?: return@launch
                    val duration = step.stepDuration?.takeIf { it > 0 }
                    if (duration == null) {
                        reportError("This step has no preset timer.", transcript)
                        return@launch
                    }
                    val instanceId = activeContext.first().instanceIdOrNull()
                    sessionRepository.startStepTimer(instanceId, sessionClientId, step.clientId, duration)
                    statusBanner = "Timer started"
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Timer started.", verbosity)
                    recordAudit(transcript, "Timer started.")
                }
                BenchCommand.StopTimer -> {
                    val step = currentStep() ?: return@launch
                    val tk = timeKeepers.value[step.clientId]
                    if (tk == null) {
                        reportError("No active timer on this step.", transcript)
                    } else {
                        val instanceId = activeContext.first().instanceIdOrNull()
                        sessionRepository.stopStepTimer(instanceId, tk.clientId)
                        statusBanner = "Timer paused"
                        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                        audioFeedback.speak("Timer paused.", verbosity)
                        recordAudit(transcript, "Timer paused.")
                    }
                }
                BenchCommand.ResetTimer -> {
                    requestResetTimer(transcript = transcript)
                }
                is BenchCommand.AddNote -> {
                    val step = currentStep() ?: return@launch
                    val instanceId = activeContext.first().instanceIdOrNull()
                    sessionRepository.createStepAnnotation(instanceId, sessionClientId, step.clientId, cmd.text)
                    lastAddedNoteClientId = stepAnnotations.value[step.clientId]?.firstOrNull()?.clientId
                    val summary = "Added note to step ${currentStepIndex + 1}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(transcript, summary)
                }
                is BenchCommand.AddVariation -> {
                    val step = currentStep() ?: return@launch
                    val mutation = PendingBenchMutation.AddVariation(step.clientId, cmd.text, transcript)
                    pendingConfirmation = mutation
                    statusBanner = mutation.promptText
                    audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
                    audioFeedback.speak(mutation.promptText, verbosity)
                }
                BenchCommand.TakePhoto -> {
                    triggerPhotoCapture(transcript)
                }
                BenchCommand.RecordAudio -> {
                    statusBanner = "Use push-to-talk to dictate notes in Bench Mode"
                    audioFeedback.speak("Use push to talk to dictate a note.", verbosity)
                }
                is BenchCommand.ReadDisplay -> {
                    val preset = BenchOCRInstrumentPreset.fromQuery(cmd.kind)
                    openOCRCapture(BenchOCRCaptureMode.STATIC_DISPLAY, preset)
                    statusBanner = "Instrument OCR ready (${preset.title})"
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Instrument display reader ready.", verbosity)
                    recordAudit(transcript, "Opened OCR reader (${preset.title}).")
                }
                is BenchCommand.OpenOCRStream -> {
                    val preset = BenchOCRInstrumentPreset.fromQuery(cmd.kind)
                    openOCRCapture(BenchOCRCaptureMode.CONTINUOUS_STREAM, preset)
                    statusBanner = "OCR stream ready (${preset.title})"
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Continuous display OCR ready.", verbosity)
                    recordAudit(transcript, "Opened OCR stream (${preset.title}).")
                }
                is BenchCommand.ConnectSensor -> {
                    openBleSensors()
                    val label = cmd.kind ?: "BLE sensor"
                    statusBanner = "BLE sensors ready ($label)"
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Bluetooth lab sensors ready.", verbosity)
                    recordAudit(transcript, "Opened BLE sensors ($label).")
                }
                BenchCommand.LogSensorReading -> {
                    val live = bleController.latestReadings.value
                    if (live.isEmpty()) {
                        if (bleController.connectionState.value.isConnected) {
                            reportError("No BLE reading received yet from connected sensor.", transcript)
                        } else {
                            openBleSensors()
                            reportError("No BLE sensor connected. Select a sensor first.", transcript)
                        }
                    } else {
                        logBleSnapshotReadings(live, transcript)
                    }
                }
                is BenchCommand.DeductReagent -> {
                    val instanceId = activeContext.first().instanceIdOrNull()
                    val stored = databaseProvider.databaseFor(instanceId).storedReagentDao().getAll()
                    val candidates = stored.map {
                        BenchReagentCandidate(
                            clientId = it.clientId,
                            name = it.reagentName,
                            molecularWeight = it.molecularWeight,
                            currentQuantity = it.currentQuantity ?: it.quantity,
                            unit = it.reagentUnit
                        )
                    }
                    val match = BenchEntityResolver.bestReagentMatch(cmd.reagentQuery, candidates)
                    val stock = match?.let { BenchUnitConverter.convert(cmd.quantity, cmd.unit, it.unit) }
                    if (match == null) {
                        reportError("No cached reagent matched \"${cmd.reagentQuery}\".", transcript)
                    } else if (stock == null) {
                        reportError(
                            "${match.name} is stocked in ${stockUnitLabel(match.unit)}, so ${PendingBenchMutation.formatQty(cmd.quantity)} ${cmd.unit} can't be reserved.",
                            transcript
                        )
                    } else {
                        val mutation = PendingBenchMutation.DeductReagent(
                            storedReagentClientId = match.clientId,
                            reagentName = match.name,
                            quantity = stock,
                            unit = match.unit,
                            transcript = transcript,
                            spoken = "${PendingBenchMutation.formatQty(cmd.quantity)} ${cmd.unit}",
                            stepClientId = currentStep()?.clientId
                        )
                        pendingConfirmation = mutation
                        statusBanner = mutation.promptText
                        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
                        audioFeedback.speak(mutation.promptText, verbosity)
                    }
                }
                is BenchCommand.SetMetadata -> {
                    val instanceId = activeContext.first().instanceIdOrNull()
                    if (activeContext.value.locksServerRecords && valuesTarget?.serverId != null) {
                        reportError("${valuesTargetLabel} is read-only in this restored copy.", transcript)
                        return@launch
                    }
                    val db = databaseProvider.databaseFor(instanceId)
                    val matchedCol = resolveBenchColumn(instanceId, cmd.columnQuery)
                    if (matchedCol == null) {
                        reportError("Say which column the value belongs to.", transcript)
                    } else {
                        val favCandidates = db.favouriteMetadataOptionDao().getAll()
                            .filterNot { it.pendingDeletion }
                            .map { BenchFavouriteCandidate(it.name, it.value.orEmpty(), it.displayValue) }
                        val ontologyCandidates = resolveOntologyCandidates(matchedCol.name, matchedCol.ontologyType, cmd.valueQuery)
                        val (resolvedVal, _) = BenchEntityResolver.resolveMetadataValue(
                            query = cmd.valueQuery,
                            columnName = matchedCol.name,
                            favourites = favCandidates,
                            ontologyCandidates = ontologyCandidates
                        )
                        val mutation = PendingBenchMutation.SetMetadata(
                            columnName = matchedCol.name,
                            value = resolvedVal,
                            isNewColumn = matchedCol.isNew,
                            transcript = transcript
                        )
                        pendingConfirmation = mutation
                        statusBanner = mutation.promptText
                        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
                        audioFeedback.speak(mutation.promptText, verbosity)
                    }
                }
                is BenchCommand.CalculateMolarity -> {
                    val instanceId = activeContext.first().instanceIdOrNull()
                    val stored = databaseProvider.databaseFor(instanceId).storedReagentDao().getAll()
                    val candidates = stored.map {
                        BenchReagentCandidate(it.clientId, it.reagentName, it.molecularWeight)
                    }
                    val match = BenchEntityResolver.bestReagentMatch(cmd.reagentQuery, candidates)
                    val mw = match?.molecularWeight ?: COMMON_BUFFER_MW[cmd.reagentQuery.lowercase()]
                    val result = mw?.let {
                        BenchEntityResolver.calculateMolarityMass(
                            cmd.concentration,
                            cmd.concentrationUnit,
                            cmd.volume,
                            cmd.volumeUnit,
                            it,
                            match?.name ?: cmd.reagentQuery.ifBlank { null }
                        )
                    }
                    if (result == null) {
                        reportError("Need molecular weight for \"${cmd.reagentQuery}\".", transcript)
                    } else {
                        statusBanner = result.spokenSummary
                        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                        audioFeedback.speak(result.spokenSummary, verbosity)
                        recordAudit(transcript, result.spokenSummary)
                    }
                }
                is BenchCommand.ToggleStepComplete -> {
                    toggleStepComplete(completed = cmd.completed, transcript = transcript)
                }
                is BenchCommand.MarkReagentDone -> {
                    markReagentDone(reagentQuery = cmd.reagentQuery, transcript = transcript)
                }
                is BenchCommand.ToggleFocusMode -> {
                    toggleFocusMode(enabled = cmd.enabled, transcript = transcript)
                }
                is BenchCommand.Unknown -> {
                    if (benchSlmEnabled.value) {
                        handleSLMNarration(cmd.transcript)
                    } else {
                        reportError("Unrecognized command: \"${cmd.transcript}\"", transcript)
                    }
                }
            }
        }
    }

    private suspend fun handleSLMNarration(transcript: String) {
        isProcessingSLM = true
        statusBanner = "Analyzing narration on-device…"
        try {
            val instanceId = activeContext.first().instanceIdOrNull()
            val db = databaseProvider.databaseFor(instanceId)
            val storedList = db.storedReagentDao().getAll()
            val editableCols = valuesTargetColumns(instanceId)
            val activeStep = currentStep()

            val slmContext = BenchSLMContext(
                stepDescription = activeStep?.let { StepTemplateRenderer.renderPlainText(it.stepDescription, currentStepReagents) },
                stepReagentNames = currentStepReagents.map { it.reagentName },
                cachedStoredReagentNames = storedList.map { it.reagentName },
                editableMetadataColumns = editableCols.map { it.displayName ?: it.name }
            )

            val result = benchSlmEngine.parseNarration(transcript, slmContext)
            val proposal = result.proposal
            val items = mutableListOf<BenchSLMResolvedItem>()
            val warnings = mutableListOf<String>()

            val reagentCandidates = storedList.map {
                BenchReagentCandidate(
                    clientId = it.clientId,
                    name = it.reagentName,
                    molecularWeight = it.molecularWeight,
                    currentQuantity = it.currentQuantity ?: it.quantity,
                    unit = it.reagentUnit
                )
            }

            for (call in proposal.reagentActions) {
                val match = BenchEntityResolver.bestReagentMatch(call.reagentQuery, reagentCandidates)
                val stock = match?.let { BenchUnitConverter.convert(call.quantity, call.unit, it.unit) }
                if (match != null && stock == null) {
                    warnings.add("${match.name} is stocked in ${stockUnitLabel(match.unit)}, so ${PendingBenchMutation.formatQty(call.quantity)} ${call.unit} can't be applied.")
                } else if (match != null && stock != null) {
                    val verb = if (call.actionType == "add") "Add" else "Reserve"
                    val amount = PendingBenchMutation.amountLabel("${PendingBenchMutation.formatQty(call.quantity)} ${call.unit}", stock, match.unit)
                    items.add(
                        BenchSLMResolvedItem(
                            title = "$verb $amount of ${match.name}",
                            detail = if (call.actionType == "add") "Restock inventory" else "Inventory reservation",
                            kind = BenchSLMResolvedActionKind.ReagentAction(
                                storedReagentClientId = match.clientId,
                                reagentName = match.name,
                                quantity = stock,
                                unit = match.unit,
                                actionType = call.actionType,
                                stepClientId = activeStep?.clientId
                            )
                        )
                    )
                } else {
                    warnings.add("Reagent \"${call.reagentQuery}\" was not found in cached inventory.")
                }
            }

            if (activeStep != null) {
                for (variation in proposal.variations) {
                    items.add(
                        BenchSLMResolvedItem(
                            title = "Log variation",
                            detail = variation.text,
                            kind = BenchSLMResolvedActionKind.AddVariation(activeStep.clientId, variation.text)
                        )
                    )
                }
                for (note in proposal.notes) {
                    items.add(
                        BenchSLMResolvedItem(
                            title = "Add step note",
                            detail = note.text,
                            kind = BenchSLMResolvedActionKind.AddNote(activeStep.clientId, note.text)
                        )
                    )
                }
            }

            for (timerCall in proposal.timers) {
                val presetDuration = activeStep?.stepDuration?.takeIf { it > 0 }
                if (presetDuration == null) {
                    warnings.add("This step has no preset timer.")
                    continue
                }
                val durationLabel = formatTimerLabel(presetDuration)
                val title = when (timerCall.action) {
                    "stop" -> "Pause step timer"
                    "reset" -> "Reset step timer"
                    else -> "Start step timer ($durationLabel)"
                }
                var detail = timerCall.label ?: "Preset step timer"
                var included = true
                val spoken = timerCall.durationSeconds
                if (timerCall.action == "start" && spoken != null && spoken != presetDuration) {
                    val spokenLabel = formatTimerLabel(spoken)
                    detail = "You said $spokenLabel; this step's timer is $durationLabel. Tick to start it anyway."
                    included = false
                    warnings.add("You said $spokenLabel, but the step timer is $durationLabel, so it isn't started unless you tick it.")
                }
                items.add(
                    BenchSLMResolvedItem(
                        isIncluded = included,
                        title = title,
                        detail = detail,
                        kind = BenchSLMResolvedActionKind.TimerAction(
                            action = timerCall.action,
                            label = timerCall.label,
                            stepClientId = activeStep?.clientId
                        )
                    )
                )
            }

            if (proposal.metadataUpdates.isNotEmpty()) {
                val favCandidates = db.favouriteMetadataOptionDao().getAll()
                    .filterNot { it.pendingDeletion }
                    .map { BenchFavouriteCandidate(it.name, it.value.orEmpty(), it.displayValue) }

                for (update in proposal.metadataUpdates) {
                    val matchedCol = resolveBenchColumn(instanceId, update.columnQuery)
                    if (matchedCol != null) {
                        val ontologyOptions = resolveOntologyCandidates(matchedCol.name, matchedCol.ontologyType, update.valueQuery)
                        val (resolvedVal, sourceLabel) = BenchEntityResolver.resolveMetadataValue(
                            query = update.valueQuery,
                            columnName = matchedCol.name,
                            favourites = favCandidates,
                            ontologyCandidates = ontologyOptions
                        )
                        val label = matchedCol.name + if (matchedCol.isNew) " (new column)" else ""
                        items.add(
                            BenchSLMResolvedItem(
                                title = "Set $label to $resolvedVal",
                                detail = "$sourceLabel · $valuesTargetLabel",
                                kind = BenchSLMResolvedActionKind.SetMetadata(
                                    columnName = matchedCol.name,
                                    value = resolvedVal,
                                    sourceLabel = sourceLabel,
                                    isNewColumn = matchedCol.isNew
                                )
                            )
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                if (activeStep != null) {
                    items.add(
                        BenchSLMResolvedItem(
                            title = "Add step note",
                            detail = transcript,
                            kind = BenchSLMResolvedActionKind.AddNote(activeStep.clientId, transcript)
                        )
                    )
                } else {
                    reportError("Could not extract actionable items from narration.", transcript)
                    return
                }
            }

            val resolvedProposal = BenchSLMResolvedProposal(
                transcript = transcript,
                engineLabel = result.engineLabel,
                rawJSON = result.rawJSON,
                items = items,
                unresolvedWarnings = warnings
            )
            val mutation = PendingBenchMutation.SlmBatch(resolvedProposal)
            pendingConfirmation = mutation
            statusBanner = mutation.promptText
            val spokenItems = items.take(4).joinToString("; ") { it.title }
            val spoken = "Proposed ${items.size} action${if (items.size == 1) "" else "s"}: $spokenItems. Confirm or cancel?"
            audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
            audioFeedback.speak(CupcakeDuration.speakable(spoken), verbosity)
            val fallbackNote = result.fallbackReason?.let { " (Fallback: $it)" }.orEmpty()
            recordAudit(
                transcript,
                "[${result.engineLabel}] Proposed ${items.size} action${if (items.size == 1) "" else "s"}.$fallbackNote"
            )
        } finally {
            isProcessingSLM = false
        }
    }

    fun commitPendingConfirmation() {
        val pending = pendingConfirmation ?: return
        pendingConfirmation = null
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            when (pending) {
                is PendingBenchMutation.DeductReagent -> {
                    val stored = reagentRepository.getStoredReagent(instanceId, pending.storedReagentClientId)
                    val activeStep = stepWithClientId(pending.stepClientId)
                    val matchedStepReagent = stepReagentsFor(instanceId, activeStep?.clientId).firstOrNull { sr ->
                        (stored?.reagentServerId != null && sr.reagentServerId == stored.reagentServerId) ||
                            sr.reagentName.equals(pending.reagentName, ignoreCase = true)
                    }
                    reagentRepository.recordAction(
                        instanceId = instanceId,
                        storedReagentClientId = pending.storedReagentClientId,
                        actionType = "reserve",
                        quantity = pending.quantity,
                        notes = "Bench voice command: ${pending.transcript}",
                        sessionServerId = session.value?.serverId,
                        stepServerId = activeStep?.serverId,
                        stepReagentServerId = matchedStepReagent?.serverId
                    )
                    val summary = "Reserved ${PendingBenchMutation.amountLabel(pending.spoken, pending.quantity, pending.unit)} of ${pending.reagentName}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(pending.transcript, summary)
                }
                is PendingBenchMutation.SetMetadata -> {
                    val summary = recordBenchValue(instanceId, pending.columnName, pending.value)
                        ?: "${valuesTargetLabel} is read-only in this restored copy."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(pending.transcript, summary)
                }
                is PendingBenchMutation.AddVariation -> {
                    sessionRepository.createStepAnnotation(
                        instanceId = instanceId,
                        sessionClientId = sessionClientId,
                        stepClientId = pending.stepClientId,
                        text = "Variation: ${pending.text}"
                    )
                    val summary = "Logged variation on step ${currentStepIndex + 1}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(pending.transcript, summary)
                }
                is PendingBenchMutation.ResetTimer -> {
                    sessionRepository.resetStepTimer(instanceId, pending.timeKeeperClientId)
                    val summary = "Timer reset on step ${pending.stepNumber}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Timer reset.", verbosity)
                    recordAudit(pending.transcript, summary)
                }
                is PendingBenchMutation.SlmBatch -> {
                    val batch = pending.proposal
                    val selected = batch.items.filter { it.isIncluded }
                    if (selected.isEmpty()) return@launch
                    val completedSummaries = mutableListOf<String>()
                    val activeStep = orderedSteps.value.getOrNull(currentStepIndex)?.step

                    for (item in selected) {
                        when (val kind = item.kind) {
                            is BenchSLMResolvedActionKind.ReagentAction -> {
                                val stored = reagentRepository.getStoredReagent(instanceId, kind.storedReagentClientId)
                                val boundStep = stepWithClientId(kind.stepClientId)
                                val matchedStepReagent = stepReagentsFor(instanceId, boundStep?.clientId).firstOrNull { sr ->
                                    (stored?.reagentServerId != null && sr.reagentServerId == stored.reagentServerId) ||
                                        sr.reagentName.equals(kind.reagentName, ignoreCase = true)
                                }
                                reagentRepository.recordAction(
                                    instanceId = instanceId,
                                    storedReagentClientId = kind.storedReagentClientId,
                                    actionType = kind.actionType,
                                    quantity = kind.quantity,
                                    notes = "Bench SLM (${batch.engineLabel}): ${batch.transcript}",
                                    sessionServerId = session.value?.serverId,
                                    stepServerId = boundStep?.serverId,
                                    stepReagentServerId = matchedStepReagent?.serverId
                                )
                                val verb = if (kind.actionType == "add") "Added" else "Reserved"
                                completedSummaries.add("$verb ${PendingBenchMutation.formatQty(kind.quantity)} ${kind.unit} ${kind.reagentName}")
                            }
                            is BenchSLMResolvedActionKind.AddVariation -> {
                                sessionRepository.createStepAnnotation(
                                    instanceId = instanceId,
                                    sessionClientId = sessionClientId,
                                    stepClientId = kind.stepClientId,
                                    text = "Variation: ${kind.text}\n[Transcript: ${batch.transcript}]"
                                )
                                completedSummaries.add("Logged variation")
                            }
                            is BenchSLMResolvedActionKind.AddNote -> {
                                sessionRepository.createStepAnnotation(
                                    instanceId = instanceId,
                                    sessionClientId = sessionClientId,
                                    stepClientId = kind.stepClientId,
                                    text = kind.text
                                )
                                completedSummaries.add("Added note")
                            }
                            is BenchSLMResolvedActionKind.TimerAction -> {
                                val step = stepWithClientId(kind.stepClientId) ?: activeStep
                                if (step != null) {
                                    when (kind.action) {
                                        "stop" -> {
                                            timeKeepers.value[step.clientId]?.let { tk ->
                                                sessionRepository.stopStepTimer(instanceId, tk.clientId)
                                            }
                                        }
                                        "reset" -> {
                                            timeKeepers.value[step.clientId]?.let { tk ->
                                                sessionRepository.resetStepTimer(instanceId, tk.clientId)
                                            }
                                        }
                                        else -> {
                                            val duration = step.stepDuration?.takeIf { it > 0 }
                                            if (duration != null) {
                                                sessionRepository.startStepTimer(instanceId, sessionClientId, step.clientId, duration)
                                            }
                                        }
                                    }
                                    completedSummaries.add(item.title)
                                }
                            }
                            is BenchSLMResolvedActionKind.SetMetadata -> {
                                if (recordBenchValue(instanceId, kind.columnName, kind.value) != null) {
                                    completedSummaries.add("Set ${kind.columnName}")
                                }
                            }
                        }
                    }

                    val summary = "Applied ${completedSummaries.size} action${if (completedSummaries.size == 1) "" else "s"}: ${completedSummaries.joinToString(", ")}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak("Applied ${completedSummaries.size} action${if (completedSummaries.size == 1) "" else "s"}.", verbosity)
                    recordAudit(batch.transcript, "[${batch.engineLabel}] $summary")
                }
            }
        }
    }

    fun cancelPendingConfirmation() {
        if (pendingConfirmation == null) return
        pendingConfirmation = null
        statusBanner = "Cancelled"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
        audioFeedback.speak("Cancelled.", verbosity)
    }

    private suspend fun undoLastAction(transcript: String) {
        val noteId = lastAddedNoteClientId
        if (noteId == null) {
            reportError("Nothing to undo.", transcript)
            return
        }
        lastAddedNoteClientId = null
        val instanceId = activeContext.first().instanceIdOrNull()
        sessionRepository.deleteStepAnnotation(instanceId, noteId)
        statusBanner = "Undid last note"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
        audioFeedback.speak("Undid last note.", verbosity)
        recordAudit(transcript, "Undid last note.")
    }

    private fun toggleCurrentTimer() {
        val step = currentStep() ?: return
        val existing = timeKeepers.value[step.clientId]
        if (existing?.started == true) {
            stopTimer(existing.clientId)
        } else {
            startTimer()
        }
    }

    private suspend fun refreshCurrentStepReagents() {
        val step = currentStep()
        if (step == null) {
            currentStepReagents = emptyList()
            return
        }
        val instanceId = activeContext.first().instanceIdOrNull()
        currentStepReagents = protocolRepository.observeStepReagents(instanceId, step.clientId).first()
    }

    private suspend fun buildContextualVocabulary(): List<String> {
        val instanceId = activeContext.first().instanceIdOrNull()
        val db = databaseProvider.databaseFor(instanceId)
        val protocols = protocolsWithSections.value
        val automaticTerms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = protocols.map { it.protocol.protocolTitle },
            sectionDescriptions = protocols.flatMap { proto -> proto.sections.mapNotNull { it.section.sectionDescription } },
            reagentNames = currentStepReagents.map { it.reagentName },
            stepDescriptions = protocols.flatMap { proto -> proto.sections.flatMap { section -> section.steps.map { it.stepDescription } } },
            currentStepText = currentStep()?.stepDescription
        )
        val protocolTerms = transcriptionTermRepository.vocabulary(
            instanceId,
            DictationTermContext(
                protocolClientIds = protocols.map { it.protocol.clientId }.toSet(),
                protocolServerIds = protocols.mapNotNull { it.protocol.serverId }.toSet(),
                projectServerIds = session.value?.projectIds.orEmpty().toSet()
            ),
            automaticTerms
        )
        val storedNames = db.storedReagentDao().allReagentNames()
        val favNames = db.favouriteMetadataOptionDao().getAll()
            .filterNot { it.pendingDeletion }
            .mapNotNull { it.displayValue ?: it.value }
        return BenchContextualVocabulary.build(protocolTerms, storedNames, favNames)
    }

    private fun currentStep(): ProtocolStepEntity? =
        orderedSteps.value.getOrNull(currentStepIndex)?.step

    private fun stepWithClientId(clientId: String?): ProtocolStepEntity? =
        clientId?.let { id -> orderedSteps.value.firstOrNull { it.step.clientId == id }?.step }

    private suspend fun stepReagentsFor(instanceId: String?, stepClientId: String?): List<StepReagentEntity> {
        if (stepClientId == null) return emptyList()
        if (stepClientId == currentStep()?.clientId) return currentStepReagents
        return protocolRepository.observeStepReagents(instanceId, stepClientId).first()
    }

    private fun stockUnitLabel(unit: String?): String = unit?.takeIf { it.isNotBlank() } ?: "no unit"

    private fun formatTimerLabel(seconds: Int): String = CupcakeDuration.compact(seconds)

    private suspend fun resolveOntologyCandidates(columnName: String, explicitOntologyType: String?, query: String): List<BenchOntologyCandidate> {
        val config = ontologySuggester.resolveOntologyConfig(columnName, explicitOntologyType) ?: return emptyList()
        return offlineOntologySearch.search(query, setOf(config.ontologyType), OntologyMatchType.CONTAINS, limitPerType = 10)
            .firstOrNull { it.typeKey == config.ontologyType }
            ?.terms
            .orEmpty()
            .map { term ->
                val isSpecies = term.typeKey == "species"
                val resolvedAccession = if (isSpecies) null else term.accession?.takeIf { it.isNotBlank() }
                val resolvedName = if (isSpecies) null else term.title
                BenchOntologyCandidate(
                    displayName = term.title,
                    formattedValue = SdrfColumnOntologyMapping.formatSuggestionValue(term.title, resolvedName, resolvedAccession)
                )
            }
    }

    private fun reportError(message: String, transcript: String) {
        statusBanner = message
        audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
        audioFeedback.speak(message, verbosity)
        recordAudit(transcript, message, isError = true)
    }

    private fun recordAudit(transcript: String, summary: String, isError: Boolean = false) {
        auditLog = listOf(BenchAuditEntry(transcript = transcript, summary = summary, isError = isError)) + auditLog.take(19)
    }

    companion object {
        private val SIMULATED_TUTORIAL_PNG = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x02, 0x00, 0x00, 0x00, 0x90.toByte(), 0x77, 0x53,
            0xDE.toByte(), 0x00, 0x00, 0x00, 0x0C, 0x49, 0x44, 0x41,
            0x54, 0x08, 0xD7.toByte(), 0x63, 0x60, 0x60, 0xF8.toByte(), 0x0F,
            0x00, 0x01, 0x04, 0x01, 0x00, 0xB8.toByte(), 0x48, 0xE7.toByte(),
            0x18, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E,
            0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )

        private val COMMON_BUFFER_MW = mapOf(
            "tris" to 121.14,
            "nacl" to 58.44,
            "sodium chloride" to 58.44,
            "hepes" to 238.30,
            "edta" to 292.24,
            "dtt" to 154.25,
            "iaa" to 184.96,
            "iodoacetamide" to 184.96,
            "urea" to 60.06,
            "sds" to 288.38,
            "ammonium bicarbonate" to 79.06
        )
    }
}
