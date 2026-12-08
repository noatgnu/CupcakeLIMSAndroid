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
import info.proteo.cupcakelims.bench.data.BenchCommand
import info.proteo.cupcakelims.bench.data.BenchCommandParser
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.bench.data.BenchContextualVocabulary
import info.proteo.cupcakelims.bench.data.BenchEarconKind
import info.proteo.cupcakelims.bench.data.BenchEntityResolver
import info.proteo.cupcakelims.bench.data.BenchFavouriteCandidate
import info.proteo.cupcakelims.bench.data.BenchFeedbackVerbosity
import info.proteo.cupcakelims.bench.data.BenchLiveSpeechController
import info.proteo.cupcakelims.bench.data.BenchMediaButtonTrigger
import info.proteo.cupcakelims.bench.data.BenchMetadataColumnCandidate
import info.proteo.cupcakelims.bench.data.BenchOCRCaptureQuality
import info.proteo.cupcakelims.bench.data.BenchOCRInstrumentPreset
import info.proteo.cupcakelims.bench.data.BenchOntologyCandidate
import info.proteo.cupcakelims.bench.data.BenchReagentCandidate
import info.proteo.cupcakelims.bench.data.BenchWakeWordEngine
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.SdrfColumnOntologyMapping
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.session.data.WebVTTFormatter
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
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import info.proteo.cupcakelims.ui.text.htmlToPlainText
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
import java.util.Locale

data class BenchStepEntry(
    val sectionTitle: String,
    val step: ProtocolStepEntity
)

sealed interface PendingBenchMutation {
    val promptText: String
    val transcript: String

    data class DeductReagent(
        val storedReagentClientId: String,
        val reagentName: String,
        val quantity: Double,
        val unit: String,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String = "Deduct ${formatQty(quantity)} $unit of $reagentName. Confirm?"
    }

    data class SetMetadata(
        val columnServerId: Long,
        val columnLabel: String,
        val value: String,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String = "Set $columnLabel to $value. Confirm?"
    }

    data class AddVariation(
        val stepClientId: String,
        val text: String,
        override val transcript: String
    ) : PendingBenchMutation {
        override val promptText: String = "Log variation: $text. Confirm?"
    }

    companion object {
        private fun formatQty(value: Double): String =
            if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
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
    private val jobRepository: JobRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val ontologySuggester: MetadataOntologySuggester,
    private val offlineOntologySearch: OfflineOntologySearch,
    private val transcriptionStore: TranscriptionStore,
    private val wakeWordModelStore: BenchWakeWordModelStore,
    val audioFeedback: BenchAudioFeedback,
    val speechController: BenchLiveSpeechController,
    val wakeWordEngine: BenchWakeWordEngine,
    val mediaButtonTrigger: BenchMediaButtonTrigger,
    val nfcController: CupcakeNFCController
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(sessionClientId: String): BenchModeViewModel
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val session: StateFlow<SessionEntity?> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeSession(ctx.instanceIdOrNull(), sessionClientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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
        .flatMapLatest { ctx -> reagentRepository.observeAllStoredReagents(ctx.instanceIdOrNull()) }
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

    val wakeWordEnabled: StateFlow<Boolean> = transcriptionStore.wakeWordEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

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
    private var activeWakeConfig: Pair<String, BenchWakeWordSensitivity>? = null

    init {
        audioFeedback.ensureInitialized()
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
            resumeWakeWordJob?.cancel()
            resumeWakeWordJob = null
            wakeWordEngine.stop()
            activeWakeConfig = null
        } else {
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

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch { transcriptionStore.setWakeWordEnabled(enabled) }
    }

    fun setWakeWordSensitivity(sensitivity: BenchWakeWordSensitivity) {
        viewModelScope.launch { transcriptionStore.setWakeWordSensitivity(sensitivity) }
    }

    private fun syncWakeWordState(state: WakeCoordinatorState) {
        resumeWakeWordJob?.cancel()
        resumeWakeWordJob = null

        if (!isBenchActive || !state.enabled || !wakeWordModelStore.isDownloaded() || !wakeWordEngine.hasRecordPermission()) {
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
        val editableInstrumentColumn = tables.flatMap { it.columns }
            .firstOrNull { col ->
                !col.readonly && !col.hidden &&
                    (col.name.contains("instrument", ignoreCase = true) ||
                        col.displayName?.contains("instrument", ignoreCase = true) == true)
            }

        if (editableInstrumentColumn != null) {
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
                val ontologyCandidates = resolveOntologyCandidates(
                    editableInstrumentColumn.name,
                    editableInstrumentColumn.ontologyType,
                    instrumentName
                )
                BenchEntityResolver.resolveMetadataValue(
                    query = instrumentName,
                    columnName = editableInstrumentColumn.name,
                    favourites = favCandidates,
                    ontologyCandidates = ontologyCandidates
                ).first
            }
            val label = editableInstrumentColumn.displayName ?: editableInstrumentColumn.name
            val mutation = PendingBenchMutation.SetMetadata(
                columnServerId = editableInstrumentColumn.id,
                columnLabel = label,
                value = resolvedValue,
                transcript = "Scanned $instrumentName"
            )
            pendingConfirmation = mutation
            statusBanner = mutation.promptText
            audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
            audioFeedback.speak("Scanned $instrumentName. ${mutation.promptText}", verbosity)
            recordAudit("NFC / QR scan", "Scanned $instrumentName, proposed setting $label to $resolvedValue.")
        } else {
            val summary = "Scanned instrument: $instrumentName."
            statusBanner = summary
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak(summary, verbosity)
            recordAudit("NFC / QR scan", summary)
        }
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
                photoCaptureRequested = true
                recordAudit(label, "Opened photo capture.")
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
        val mutation = PendingBenchMutation.DeductReagent(
            storedReagentClientId = stored.clientId,
            reagentName = stored.reagentName,
            quantity = suggestion.quantity,
            unit = suggestion.unit,
            transcript = sourceLabel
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
            recordAudit("Take photo", "Saved photo to step ${currentStepIndex + 1}.")
            audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
            audioFeedback.speak("Photo saved.", verbosity)
        }
    }

    fun startTimer() {
        val step = currentStep() ?: return
        val duration = step.stepDuration?.takeIf { it > 0 } ?: 60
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
            BenchCommandTrigger.TAKE_PHOTO -> photoCaptureRequested = true
            BenchCommandTrigger.CONFIRM -> commitPendingConfirmation()
            BenchCommandTrigger.CANCEL -> cancelPendingConfirmation()
        }
    }

    fun goToNextStep() {
        val steps = orderedSteps.value
        if (currentStepIndex >= steps.lastIndex) {
            audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
            audioFeedback.speak("Already on the last step.", verbosity)
            return
        }
        currentStepIndex += 1
        statusBanner = "Step ${currentStepIndex + 1} of ${steps.size}"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
        audioFeedback.speak("Step ${currentStepIndex + 1}.", verbosity)
        viewModelScope.launch { refreshCurrentStepReagents() }
    }

    fun goToPreviousStep() {
        val steps = orderedSteps.value
        if (currentStepIndex <= 0) {
            audioFeedback.playEarcon(BenchEarconKind.ERROR, verbosity)
            audioFeedback.speak("Already on the first step.", verbosity)
            return
        }
        currentStepIndex -= 1
        statusBanner = "Step ${currentStepIndex + 1} of ${steps.size}"
        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
        audioFeedback.speak("Step ${currentStepIndex + 1}.", verbosity)
        viewModelScope.launch { refreshCurrentStepReagents() }
    }

    fun handleUtterance(transcript: String) {
        viewModelScope.launch {
            when (val cmd = BenchCommandParser.parse(transcript)) {
                BenchCommand.Confirm -> commitPendingConfirmation()
                BenchCommand.Cancel -> cancelPendingConfirmation()
                BenchCommand.UndoLast -> undoLastAction(transcript)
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
                        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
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
                    audioFeedback.speak(text, verbosity)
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
                    val instanceId = activeContext.first().instanceIdOrNull()
                    val duration = step.stepDuration?.takeIf { it > 0 } ?: 60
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
                    val step = currentStep() ?: return@launch
                    val tk = timeKeepers.value[step.clientId]
                    if (tk == null) {
                        reportError("No timer to reset on this step.", transcript)
                    } else {
                        val instanceId = activeContext.first().instanceIdOrNull()
                        sessionRepository.resetStepTimer(instanceId, tk.clientId)
                        statusBanner = "Timer reset"
                        audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                        audioFeedback.speak("Timer reset.", verbosity)
                        recordAudit(transcript, "Timer reset.")
                    }
                }
                is BenchCommand.SetTimer -> {
                    val step = currentStep() ?: return@launch
                    val instanceId = activeContext.first().instanceIdOrNull()
                    sessionRepository.startStepTimer(instanceId, sessionClientId, step.clientId, cmd.durationSeconds)
                    val summary = "Timer started for ${cmd.durationSeconds / 60}m ${cmd.durationSeconds % 60}s."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(transcript, summary)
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
                    photoCaptureRequested = true
                    statusBanner = "Opening camera"
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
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
                    if (match == null) {
                        reportError("No cached reagent matched \"${cmd.reagentQuery}\".", transcript)
                    } else {
                        val mutation = PendingBenchMutation.DeductReagent(
                            storedReagentClientId = match.clientId,
                            reagentName = match.name,
                            quantity = cmd.quantity,
                            unit = cmd.unit,
                            transcript = transcript
                        )
                        pendingConfirmation = mutation
                        statusBanner = mutation.promptText
                        audioFeedback.playEarcon(BenchEarconKind.CONFIRM_NEEDED, verbosity)
                        audioFeedback.speak(mutation.promptText, verbosity)
                    }
                }
                is BenchCommand.SetMetadata -> {
                    val instanceId = activeContext.first().instanceIdOrNull()
                    val db = databaseProvider.databaseFor(instanceId)
                    val tables = db.cachedMetadataTableDao().getAll().mapNotNull {
                        runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull()
                    }
                    val colCandidates = tables.flatMap { it.columns }
                        .filter { !it.readonly && !it.hidden }
                        .map { BenchMetadataColumnCandidate(it.id, it.name, it.displayName, it.ontologyType) }
                    val matchedCol = BenchEntityResolver.bestColumnMatch(cmd.columnQuery, colCandidates)
                    if (matchedCol == null) {
                        reportError("No cached metadata column matched \"${cmd.columnQuery}\".", transcript)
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
                            columnServerId = matchedCol.serverId,
                            columnLabel = matchedCol.displayName ?: matchedCol.name,
                            value = resolvedVal,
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
                is BenchCommand.Unknown -> {
                    reportError("Unrecognized command: \"${cmd.transcript}\"", transcript)
                }
            }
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
                    val activeStep = orderedSteps.value.getOrNull(currentStepIndex)?.step
                    val matchedStepReagent = currentStepReagents.firstOrNull { sr ->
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
                    val summary = "Reserved ${pending.quantity} ${pending.unit} of ${pending.reagentName}."
                    statusBanner = summary
                    audioFeedback.playEarcon(BenchEarconKind.CAPTURED, verbosity)
                    audioFeedback.speak(summary, verbosity)
                    recordAudit(pending.transcript, summary)
                }
                is PendingBenchMutation.SetMetadata -> {
                    jobRepository.updateMetadataColumnValue(instanceId, pending.columnServerId, pending.value)
                    val summary = "Updated ${pending.columnLabel} to ${pending.value}."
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
        val protocolTerms = protocolsWithSections.value.flatMap { proto ->
            listOf(proto.protocol.protocolTitle) + proto.sections.mapNotNull { it.section.sectionDescription }
        } + currentStepReagents.map { it.reagentName }
        val storedNames = db.storedReagentDao().allReagentNames()
        val favNames = db.favouriteMetadataOptionDao().getAll()
            .filterNot { it.pendingDeletion }
            .mapNotNull { it.displayValue ?: it.value }
        return BenchContextualVocabulary.build(protocolTerms, storedNames, favNames)
    }

    private fun currentStep(): ProtocolStepEntity? =
        orderedSteps.value.getOrNull(currentStepIndex)?.step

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
