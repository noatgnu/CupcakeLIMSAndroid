package info.proteo.cupcakelims.session.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.NotificationSocket
import info.proteo.cupcakelims.core.network.TimeKeeperEvent
import info.proteo.cupcakelims.core.network.TranscriptionEvent
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.authorKind
import info.proteo.cupcakelims.instrument.data.BookingAccess
import info.proteo.cupcakelims.instrument.data.InstrumentBookingPermissions
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionNotesRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.StepVariationEntity
import info.proteo.cupcakelims.session.data.StepVariationRepository
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.ReagentSuggestion
import info.proteo.cupcakelims.transcription.data.DictationTermContext
import info.proteo.cupcakelims.transcription.data.ProtocolTranscriptionContext
import info.proteo.cupcakelims.transcription.data.SERVER_FALLBACK_MESSAGE
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.RecordingTranslation
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobEntity
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobRequest
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import info.proteo.cupcakelims.ui.components.DurationFieldValues
import info.proteo.cupcakelims.ui.text.htmlToPlainText
import info.proteo.cupcakelims.wear.WatchSync
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = SessionDetailViewModel.Factory::class)
class SessionDetailViewModel @AssistedInject constructor(
    @Assisted val clientId: String,
    instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository,
    private val protocolRepository: ProtocolRepository,
    private val instrumentRepository: InstrumentRepository,
    private val bookingPermissions: InstrumentBookingPermissions,
    private val reagentRepository: ReagentRepository,
    private val transcriptionCoordinator: TranscriptionCoordinator,
    private val notificationSocket: NotificationSocket,
    private val onDeviceTranslator: Translator,
    private val recordingTranslation: RecordingTranslation,
    private val transcriptionStore: TranscriptionStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val wearBenchSyncManager: WatchSync,
    private val backupReplayRepository: BackupReplayRepository,
    private val benchChecklistStore: BenchChecklistStore,
    private val transcriptionQueue: TranscriptionQueue,
    private val sessionNotesRepository: SessionNotesRepository,
    private val stepVariationRepository: StepVariationRepository,
    appearanceStore: AppearanceStore
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(clientId: String): SessionDetailViewModel
    }

    val keepScreenOnEnabled: StateFlow<Boolean> = appearanceStore.keepScreenOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val checklistProgress: StateFlow<BenchSessionChecklistProgress> = activeContext
        .flatMapLatest { ctx ->
            benchChecklistStore.observeSession(
                PendingAnnotationFileStorage.contextKey(ctx.instanceIdOrNull()),
                clientId
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchSessionChecklistProgress())

    fun toggleStepCompleted(stepClientId: String) {
        val contextKey = PendingAnnotationFileStorage.contextKey(activeContext.value.instanceIdOrNull())
        viewModelScope.launch {
            benchChecklistStore.toggleStep(contextKey, clientId, stepClientId)
        }
    }

    fun toggleReagentCompleted(stepReagentClientId: String) {
        val contextKey = PendingAnnotationFileStorage.contextKey(activeContext.value.instanceIdOrNull())
        viewModelScope.launch {
            benchChecklistStore.toggleReagent(contextKey, clientId, stepReagentClientId)
        }
    }

    val watchSyncAvailable: Boolean
        get() = wearBenchSyncManager.isAvailable

    val translationAvailable: Boolean
        get() = recordingTranslation.isAvailable

    val isPinnedToWear: StateFlow<Boolean> = wearBenchSyncManager.pinnedSessionIds
        .map { clientId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), wearBenchSyncManager.isPinned(clientId))

    fun togglePinnedToWear() {
        if (!wearBenchSyncManager.isAvailable) return
        wearBenchSyncManager.togglePinned(clientId)
    }

    val session: StateFlow<SessionEntity?> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeSession(ctx.instanceIdOrNull(), clientId) }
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

    suspend fun lookupMissingProtocols(): List<DeletedResourceDto> {
        val current = session.value ?: return emptyList()
        val instanceId = activeContext.value.instanceIdOrNull()
        val available = protocolRepository.observeProtocols(instanceId).first()
            .filter { it.missingSince == null }
            .mapNotNullTo(mutableSetOf()) { it.serverId }
        val missing = current.protocolServerIds.filter { it !in available }
        return backupReplayRepository.lookupDeletedResources(missing.map { DeletedResourceQuery("protocol", it) })
    }

    val missingProtocolCount: StateFlow<Int> = combine(
        session,
        activeContext.flatMapLatest { ctx -> protocolRepository.observeProtocols(ctx.instanceIdOrNull()) }
    ) { current, cached ->
        if (current == null) return@combine 0
        val available = cached.filter { it.missingSince == null }
        val availableClientIds = available.mapTo(mutableSetOf()) { it.clientId }
        val availableServerIds = available.mapNotNullTo(mutableSetOf()) { it.serverId }
        val missingByClientId = current.protocolClientIds.count { it !in availableClientIds }
        val missingByServerId = current.protocolServerIds.count { it !in availableServerIds }
        maxOf(missingByClientId, missingByServerId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val missingProtocolTitles: StateFlow<List<String>> = combine(
        session,
        activeContext.flatMapLatest { ctx -> protocolRepository.observeProtocols(ctx.instanceIdOrNull()) }
    ) { current, cached ->
        if (current == null) return@combine emptyList()
        cached.filter { protocol ->
            protocol.missingSince != null &&
                (protocol.clientId in current.protocolClientIds || protocol.serverId?.let { it in current.protocolServerIds } == true)
        }.map { it.protocolTitle }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stepAnnotations: StateFlow<Map<String, List<StepAnnotationEntity>>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeStepAnnotations(ctx.instanceIdOrNull(), clientId) }
        .map { list -> list.groupBy { it.stepClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val missingBookingInstruments: StateFlow<Map<String, InstrumentEntity>> = activeContext
        .flatMapLatest { ctx ->
            val instanceId = ctx.instanceIdOrNull()
            combine(
                sessionRepository.observeStepAnnotations(instanceId, clientId),
                instrumentRepository.observeSyncedBookings(instanceId),
                instrumentRepository.observeInstruments(instanceId)
            ) { annotations, bookings, instruments ->
                val bookingsByServerId = bookings.associateBy { it.serverId }
                val missingInstruments = instruments.filter { it.missingSince != null }.associateBy { it.serverId }
                annotations.mapNotNull { annotation ->
                    val usageId = annotation.instrumentUsageServerId ?: return@mapNotNull null
                    val booking = bookingsByServerId[usageId] ?: return@mapNotNull null
                    missingInstruments[booking.instrumentServerId]?.let { annotation.clientId to it }
                }.toMap()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    suspend fun lookupInstrumentDeletion(instrumentServerId: Long): List<DeletedResourceDto> =
        backupReplayRepository.lookupDeletedResources(listOf(DeletedResourceQuery("instrument", instrumentServerId)))

    val transcriptionJobs: StateFlow<Map<String, TranscriptionJobEntity>> = activeContext
        .flatMapLatest { ctx -> transcriptionQueue.observe(ctx.instanceIdOrNull()) }
        .map { jobs -> jobs.associateBy { it.annotationClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val annotationAuthors: StateFlow<Map<String, String>> = activeContext
        .flatMapLatest { ctx ->
            val dao = databaseProvider.databaseFor(ctx.instanceIdOrNull()).recordAuthorDao()
            combine(
                dao.observeKind(RecordAuthorKind.StepAnnotation.raw),
                dao.observeKind(RecordAuthorKind.SessionAnnotation.raw)
            ) { step, session -> (step + session).mapNotNull { author -> author.displayName?.let { "${author.kind}:${author.recordServerId}" to it } }.toMap() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun addedBy(annotation: StepAnnotationEntity, authors: Map<String, String>): String? =
        annotation.serverId?.let { authors["${annotation.authorKind.raw}:$it"] }

    val stepReagents: StateFlow<Map<String, List<StepReagentEntity>>> = activeContext
        .flatMapLatest { ctx -> databaseProvider.databaseFor(ctx.instanceIdOrNull()).stepReagentDao().observeAll() }
        .map { list -> list.groupBy { it.stepClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    var hideScratched by mutableStateOf(false)
        private set

    val stepVariations: StateFlow<Map<Long, List<StepVariationEntity>>> = combine(activeContext, session) { ctx, current ->
        ctx.instanceIdOrNull() to current?.serverId
    }
        .distinctUntilChanged()
        .flatMapLatest { (instanceId, sessionServerId) ->
            if (sessionServerId == null) {
                flowOf(emptyList())
            } else {
                stepVariationRepository.observeForSession(instanceId, sessionServerId)
            }
        }
        .map { variations -> variations.groupBy { it.stepServerId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    var variationTargetStepServerId by mutableStateOf<Long?>(null)
        private set
    var variationDescription by mutableStateOf("")
        private set
    var variationDuration by mutableStateOf(DurationFieldValues())
        private set
    var isSavingVariation by mutableStateOf(false)
        private set
    var variationErrorMessage by mutableStateOf<String?>(null)
        private set

    val canSaveVariation: Boolean
        get() = variationDescription.isNotBlank() && variationDuration.resolvedSeconds != null && !isSavingVariation

    fun openAddVariation(stepServerId: Long) {
        variationTargetStepServerId = stepServerId
        variationDescription = ""
        variationDuration = DurationFieldValues()
        variationErrorMessage = null
    }

    fun dismissAddVariation() {
        variationTargetStepServerId = null
    }

    fun onVariationDescriptionChange(value: String) {
        variationDescription = value
    }

    fun onVariationDurationChange(value: DurationFieldValues) {
        variationDuration = value
    }

    fun saveVariation() {
        val stepServerId = variationTargetStepServerId ?: return
        val sessionServerId = session.value?.serverId ?: return
        val durationSeconds = variationDuration.resolvedSeconds ?: return
        val description = variationDescription.trim()
        if (description.isEmpty()) return
        viewModelScope.launch {
            isSavingVariation = true
            variationErrorMessage = null
            val result = stepVariationRepository.create(
                activeContext.value.instanceIdOrNull(),
                stepServerId,
                sessionServerId,
                description,
                durationSeconds
            )
            isSavingVariation = false
            result.fold(
                onSuccess = { variationTargetStepServerId = null },
                onFailure = { error -> variationErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var noteDialogStepClientId by mutableStateOf<String?>(null)
        private set
    var noteText by mutableStateOf("")
        private set
    var isSavingNote by mutableStateOf(false)
        private set
    var noteErrorMessage by mutableStateOf<String?>(null)
        private set

    var annotationPendingDelete by mutableStateOf<StepAnnotationEntity?>(null)
        private set

    private var stepAnnotationsRefreshed = false

    var showDeleteDialog by mutableStateOf(false)
        private set
    var isDeleting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            session.collect { current ->
                if (current?.serverId != null && !stepAnnotationsRefreshed) {
                    stepAnnotationsRefreshed = true
                    val instanceId = activeContext.value.instanceIdOrNull()
                    sessionRepository.refetchStepAnnotations(instanceId, clientId, current.serverId)
                    runCatching { sessionNotesRepository.refreshSessionNotes(instanceId, clientId) }
                    stepVariationRepository.refetch(instanceId, current.serverId)
                }
            }
        }
        viewModelScope.launch {
            activeContext.flatMapLatest { ctx -> notificationSocket.timeKeeperEvents(ctx.instanceIdOrNull()) }
                .collect { event -> onTimeKeeperEvent(event) }
        }
    }

    private suspend fun onTimeKeeperEvent(event: TimeKeeperEvent) {
        val sessionServerId = session.value?.serverId ?: return
        if (event.sessionServerId != sessionServerId) return
        val instanceId = activeContext.value.instanceIdOrNull()
        sessionRepository.refetchTimeKeepers(instanceId, clientId, sessionServerId)
    }

    fun toggleHideScratched() {
        hideScratched = !hideScratched
    }

    fun openAddNoteDialog(stepClientId: String) {
        noteDialogStepClientId = stepClientId
        noteText = ""
        noteErrorMessage = null
    }

    fun dismissAddNoteDialog() {
        noteDialogStepClientId = null
    }

    fun onNoteTextChange(value: String) {
        noteText = value
    }

    fun saveNote() {
        val stepClientId = noteDialogStepClientId ?: return
        if (noteText.isBlank()) return
        viewModelScope.launch {
            isSavingNote = true
            noteErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createStepAnnotation(instanceId, clientId, stepClientId, noteText.trim())
            isSavingNote = false
            result.fold(
                onSuccess = { noteDialogStepClientId = null },
                onFailure = { error -> noteErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var isSavingPhoto by mutableStateOf(false)
        private set
    var photoErrorMessage by mutableStateOf<String?>(null)
        private set

    fun addPhotoAnnotation(stepClientId: String, bytes: ByteArray) {
        viewModelScope.launch {
            isSavingPhoto = true
            photoErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createImageAnnotation(instanceId, clientId, stepClientId, bytes)
            isSavingPhoto = false
            result.fold(
                onSuccess = {
                    val sessionServerId = session.value?.serverId
                    if (sessionServerId != null) refreshAnnotations(instanceId, sessionServerId)
                },
                onFailure = { error -> photoErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun addVideoAnnotation(stepClientId: String, bytes: ByteArray, fileExtension: String) {
        viewModelScope.launch {
            isSavingPhoto = true
            photoErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createVideoAnnotation(instanceId, clientId, stepClientId, bytes, fileExtension)
            isSavingPhoto = false
            result.fold(
                onSuccess = {
                    val sessionServerId = session.value?.serverId
                    if (sessionServerId != null) refreshAnnotations(instanceId, sessionServerId)
                },
                onFailure = { error -> photoErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var calculatorDialogStepClientId by mutableStateOf<String?>(null)
        private set

    fun openCalculatorDialog(stepClientId: String) {
        calculatorDialogStepClientId = stepClientId
    }

    fun dismissCalculatorDialog() {
        calculatorDialogStepClientId = null
    }

    fun saveCalculatorAnnotation(stepClientId: String, historyJson: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createStepAnnotation(instanceId, clientId, stepClientId, historyJson, annotationType = "calculator")
            calculatorDialogStepClientId = null
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    var molarityDialogStepClientId by mutableStateOf<String?>(null)
        private set

    fun openMolarityDialog(stepClientId: String) {
        molarityDialogStepClientId = stepClientId
    }

    fun dismissMolarityDialog() {
        molarityDialogStepClientId = null
    }

    suspend fun searchReagentsWithMolecularWeight(query: String): List<ReagentSuggestion> =
        reagentRepository.searchReagentsWithMolecularWeight(activeContext.first().instanceIdOrNull(), query)

    fun saveMolarityAnnotation(stepClientId: String, historyJson: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createStepAnnotation(instanceId, clientId, stepClientId, historyJson, annotationType = "mcalculator")
            molarityDialogStepClientId = null
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    var sketchDialogStepClientId by mutableStateOf<String?>(null)
        private set
    var sketchPreview by mutableStateOf<String?>(null)
        private set
    var sketchPreviewErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openSketchDialog(stepClientId: String) {
        sketchDialogStepClientId = stepClientId
    }

    fun dismissSketchDialog() {
        sketchDialogStepClientId = null
    }

    fun saveSketchAnnotation(stepClientId: String, sketchJsonBytes: ByteArray) {
        viewModelScope.launch {
            isSavingPhoto = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createSketchAnnotation(instanceId, clientId, stepClientId, sketchJsonBytes)
            isSavingPhoto = false
            sketchDialogStepClientId = null
            result.fold(
                onSuccess = {
                    val sessionServerId = session.value?.serverId
                    if (sessionServerId != null) refreshAnnotations(instanceId, sessionServerId)
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun viewSketch(fileUrl: String) {
        viewModelScope.launch {
            sketchPreviewErrorMessage = null
            sessionRepository.fetchSketchData(fileUrl).fold(
                onSuccess = { json -> sketchPreview = json },
                onFailure = { error -> sketchPreviewErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun dismissSketchPreview() {
        sketchPreview = null
        sketchPreviewErrorMessage = null
    }

    private val bookingAccess = MutableStateFlow(BookingAccess())

    private fun refreshBookingAccess() {
        viewModelScope.launch {
            bookingAccess.value = bookingPermissions.load(activeContext.value.instanceIdOrNull())
        }
    }

    val bookableInstruments: StateFlow<List<InstrumentEntity>> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeAvailableInstruments(ctx.instanceIdOrNull()) }
        .combine(bookingAccess) { list, access -> list.filter(access::canBook) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var bookingDialogStepClientId by mutableStateOf<String?>(null)
        private set
    var isSavingBookingAnnotation by mutableStateOf(false)
        private set
    var bookingAnnotationErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openBookingDialog(stepClientId: String) {
        bookingAnnotationErrorMessage = null
        refreshBookingAccess()
        bookingDialogStepClientId = stepClientId
    }

    fun dismissBookingDialog() {
        bookingDialogStepClientId = null
    }

    fun saveBookingAnnotation(
        stepClientId: String,
        instrumentServerId: Long,
        instrumentName: String,
        timeStarted: String,
        timeEnded: String,
        usageDescription: String
    ) {
        viewModelScope.launch {
            isSavingBookingAnnotation = true
            bookingAnnotationErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createBookingAnnotation(
                instanceId, clientId, stepClientId, instrumentServerId, instrumentName, timeStarted, timeEnded, usageDescription
            )
            isSavingBookingAnnotation = false
            result.fold(
                onSuccess = { bookingDialogStepClientId = null },
                onFailure = { error -> bookingAnnotationErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var captionEditorAnnotation by mutableStateOf<StepAnnotationEntity?>(null)
        private set

    val transcribingServerIds: StateFlow<Set<Long>> = activeContext
        .flatMapLatest { ctx -> notificationSocket.transcriptionEvents(ctx.instanceIdOrNull()) }
        .scan(emptySet<Long>()) { inFlight, event ->
            when (event) {
                is TranscriptionEvent.Started -> inFlight + event.annotationServerId
                is TranscriptionEvent.Completed, is TranscriptionEvent.Failed ->
                    inFlight - event.annotationServerId
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val timeKeepers: StateFlow<Map<String, TimeKeeperEntity>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeTimeKeepers(ctx.instanceIdOrNull(), clientId) }
        .map { list -> list.mapNotNull { tk -> tk.stepClientId?.let { it to tk } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var timeKeepersRefreshed = false

    fun refreshTimeKeepers() {
        if (timeKeepersRefreshed) return
        val sessionServerId = session.value?.serverId ?: return
        timeKeepersRefreshed = true
        viewModelScope.launch {
            sessionRepository.refetchTimeKeepers(activeContext.first().instanceIdOrNull(), clientId, sessionServerId)
        }
    }

    fun startStepTimer(stepClientId: String, durationSeconds: Int) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.startStepTimer(instanceId, clientId, stepClientId, durationSeconds)
                .onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    fun stopStepTimer(timeKeeperClientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.stopStepTimer(instanceId, timeKeeperClientId)
                .onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    fun resetStepTimer(timeKeeperClientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            sessionRepository.resetStepTimer(instanceId, timeKeeperClientId)
                .onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    var retranscribingClientId by mutableStateOf<String?>(null)
        private set
    var retranscribeNotice by mutableStateOf<String?>(null)
        private set

    fun dismissRetranscribeNotice() {
        retranscribeNotice = null
    }

    fun retranscribe(annotation: StepAnnotationEntity) {
        val fileUrl = annotation.fileUrl
        if (fileUrl.isNullOrBlank()) {
            retranscribeNotice = "This annotation has no uploaded media to transcribe."
            return
        }
        viewModelScope.launch {
            retranscribingClientId = annotation.clientId
            retranscribeNotice = null
            val instanceId = activeContext.first().instanceIdOrNull()
            val extension = if (annotation.annotationType == "video") "mp4" else "m4a"
            val target = File.createTempFile("retranscribe_", ".$extension")
            try {
                val downloaded = sessionRepository.downloadAnnotationMedia(fileUrl, target)
                if (downloaded.isFailure) {
                    retranscribeNotice = "Couldn't download the recording to transcribe it."
                    return@launch
                }
                val snapshot = transcriptionCoordinator.snapshot(
                    protocolVocabulary(annotation.stepClientId),
                    dictationTermContext()
                )
                if (snapshot == null) {
                    retranscribeNotice = SERVER_FALLBACK_MESSAGE
                    return@launch
                }
                transcriptionQueue.enqueue(
                    instanceId, annotation.clientId, target,
                    TranscriptionJobRequest(snapshot, translateToEnglish = false, clipDurationSeconds = 0.0)
                )
                retranscribeNotice = "Transcribing on this device. The transcript appears when it is ready."
            } finally {
                target.delete()
                retranscribingClientId = null
            }
        }
    }

    fun openCaptionEditor(annotation: StepAnnotationEntity) {
        captionEditorAnnotation = annotation
    }

    fun dismissCaptionEditor() {
        captionEditorAnnotation = null
    }

    fun saveCaptions(clientId: String, vtt: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.updateTranscription(instanceId, clientId, vtt)
            captionEditorAnnotation = null
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    var videoRecorderStepClientId by mutableStateOf<String?>(null)
        private set

    fun openVideoRecorder(stepClientId: String) {
        videoRecorderStepClientId = stepClientId
    }

    fun dismissVideoRecorder() {
        videoRecorderStepClientId = null
    }

    fun saveRecordedVideo(stepClientId: String, bytes: ByteArray) {
        videoRecorderStepClientId = null
        viewModelScope.launch {
            isSavingPhoto = true
            photoErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val snapshot = transcriptionCoordinator.snapshot(protocolVocabulary(stepClientId), dictationTermContext())
            val videoFile = File.createTempFile("recorded_video_", ".mp4")
            val result = try {
                videoFile.writeBytes(bytes)
                sessionRepository.createVideoAnnotation(
                    instanceId, clientId, stepClientId, bytes, "mp4",
                    onPersisted = { annotationClientId ->
                        if (snapshot != null) {
                            transcriptionQueue.enqueue(
                                instanceId, annotationClientId, videoFile,
                                TranscriptionJobRequest(snapshot, translateToEnglish = false, clipDurationSeconds = 0.0)
                            )
                        }
                    }
                )
            } finally {
                videoFile.delete()
                isSavingPhoto = false
            }
            result.fold(
                onSuccess = {
                    val sessionServerId = session.value?.serverId
                    if (sessionServerId != null) refreshAnnotations(instanceId, sessionServerId)
                },
                onFailure = { error -> photoErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var audioDialogStepClientId by mutableStateOf<String?>(null)
        private set

    var audioTranscribesOnDevice by mutableStateOf(false)
        private set

    fun openAudioDialog(stepClientId: String) {
        audioDialogStepClientId = stepClientId
        viewModelScope.launch {
            audioTranscribesOnDevice = transcriptionCoordinator.supportsSelectedLanguageOnDevice()
        }
    }

    fun dismissAudioDialog() {
        audioDialogStepClientId = null
    }

    val spokenLanguage: StateFlow<String> = transcriptionStore.spokenLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "en-US")

    suspend fun translateToEnglish(text: String, sourceLanguageCode: String): Result<String> =
        onDeviceTranslator.translateToEnglish(text, sourceLanguageCode)

    private fun dictationTermContext(): DictationTermContext {
        val protocols = protocolsWithSections.value.map { it.protocol }
        return DictationTermContext(
            protocolClientIds = protocols.map { it.clientId }.toSet(),
            protocolServerIds = protocols.mapNotNull { it.serverId }.toSet(),
            projectServerIds = session.value?.projectIds.orEmpty().toSet()
        )
    }

    private fun protocolVocabulary(currentStepClientId: String?): List<String> {
        val protocols = protocolsWithSections.value
        val steps = protocols.flatMap { withSections ->
            withSections.sections.sortedBy { it.section.order }.flatMap { section -> section.steps.sortedBy { it.order } }
        }
        val reagentsByStep = stepReagents.value
        val currentStepReagentNames = currentStepClientId?.let { id -> reagentsByStep[id].orEmpty().map { it.reagentName } }.orEmpty()
        val otherReagentNames = steps
            .filter { it.clientId != currentStepClientId }
            .flatMap { step -> reagentsByStep[step.clientId].orEmpty().map { it.reagentName } }
        return ProtocolTranscriptionContext.vocabulary(
            protocolTitles = protocols.map { it.protocol.protocolTitle },
            sectionDescriptions = protocols.flatMap { withSections ->
                withSections.sections.map { it.section.sectionDescription.orEmpty() }
            },
            reagentNames = currentStepReagentNames + otherReagentNames,
            stepDescriptions = steps.map { htmlToPlainText(it.stepDescription) },
            currentStepText = steps.firstOrNull { it.clientId == currentStepClientId }?.let { htmlToPlainText(it.stepDescription) }
        )
    }

    fun saveAudioAnnotation(stepClientId: String, audioFile: File, clipDuration: Double, translateToEnglish: Boolean) {
        audioDialogStepClientId = null
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val snapshot = transcriptionCoordinator.snapshot(protocolVocabulary(stepClientId), dictationTermContext())
            val result = try {
                sessionRepository.createAudioAnnotation(
                    instanceId, clientId, stepClientId, audioFile.readBytes(),
                    onPersisted = { annotationClientId ->
                        if (snapshot != null) {
                            transcriptionQueue.enqueue(
                                instanceId, annotationClientId, audioFile,
                                TranscriptionJobRequest(snapshot, translateToEnglish && recordingTranslation.isAvailable, clipDuration)
                            )
                        }
                    }
                )
            } finally {
                audioFile.delete()
            }
            result.fold(
                onSuccess = {
                    val sessionServerId = session.value?.serverId
                    if (sessionServerId != null) refreshAnnotations(instanceId, sessionServerId)
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    private suspend fun refreshAnnotations(instanceId: String?, sessionServerId: Long) {
        sessionRepository.refetchStepAnnotations(instanceId, clientId, sessionServerId)
        runCatching { sessionNotesRepository.refreshSessionNotes(instanceId, clientId) }
    }

    fun cancelDeviceTranscription(annotation: StepAnnotationEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            if (transcriptionQueue.remove(instanceId, annotation.clientId)) {
                sessionRepository.requestServerTranscription(instanceId, annotation.clientId)
                    .onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            }
        }
    }

    fun toggleScratched(annotation: StepAnnotationEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            sessionRepository.setStepAnnotationScratched(instanceId, annotation.clientId, !annotation.scratched).fold(
                onSuccess = {},
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestDeleteAnnotation(annotation: StepAnnotationEntity) {
        annotationPendingDelete = annotation
    }

    fun dismissDeleteAnnotation() {
        annotationPendingDelete = null
    }

    fun confirmDeleteAnnotation() {
        val annotation = annotationPendingDelete ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.deleteStepAnnotation(instanceId, annotation.clientId)
            annotationPendingDelete = null
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    fun openDeleteDialog() {
        showDeleteDialog = true
    }

    fun dismissDeleteDialog() {
        showDeleteDialog = false
    }

    fun deleteSession(onDeleted: () -> Unit) {
        viewModelScope.launch {
            isDeleting = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.deleteSession(instanceId, clientId)
            isDeleting = false
            showDeleteDialog = false
            result.fold(
                onSuccess = { onDeleted() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
