package info.proteo.cupcakelims.instrument.ui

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
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.instrument.data.BookingAccess
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentBookingPermissions
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.instrument.data.MaintenanceLogDto
import info.proteo.cupcakelims.metadata.data.COLUMN_TEMPLATE_MIN_QUERY_LENGTH
import info.proteo.cupcakelims.metadata.data.ColumnTemplateChoice
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnRepository
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.metadata.data.MetadataValueSuggestion
import info.proteo.cupcakelims.metadata.data.resolveColumnTemplateChoice
import info.proteo.cupcakelims.metadata.ui.AddFieldMode
import info.proteo.cupcakelims.ontology.data.ColumnTemplateStore
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

val MAINTENANCE_TYPE_OPTIONS = listOf("routine", "emergency", "other")
val MAINTENANCE_STATUS_OPTIONS = listOf("pending", "in_progress", "completed", "requested", "cancelled")

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = InstrumentDetailViewModel.Factory::class)
class InstrumentDetailViewModel @AssistedInject constructor(
    @Assisted val serverId: Long,
    instanceRepository: InstanceRepository,
    private val instrumentRepository: InstrumentRepository,
    private val bookingPermissions: InstrumentBookingPermissions,
    private val metadataColumnRepository: MetadataColumnRepository,
    private val metadataOntologySuggester: MetadataOntologySuggester,
    private val ontologyPreferencesStore: OntologyPreferencesStore,
    private val columnTemplateStore: ColumnTemplateStore,
    val nfcController: CupcakeNFCController,
    private val backupReplayRepository: BackupReplayRepository
) : ViewModel() {

    suspend fun lookupDeletion(): List<DeletedResourceDto> {
        val current = instrument.value ?: return emptyList()
        return backupReplayRepository.lookupDeletedResources(listOf(DeletedResourceQuery("instrument", current.serverId)))
    }

    @AssistedFactory
    interface Factory {
        fun create(serverId: Long): InstrumentDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val instrument: StateFlow<InstrumentEntity?> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeInstrument(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bookings: StateFlow<List<BookingEntity>> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeBookings(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun serverBaseUrl(): String? = (activeContext.value as? ActiveContext.Instance)?.instance?.baseUrl

    fun shareUrl(): String {
        return CupcakeScanPayloadParser.shareUrlForInstrument(serverBaseUrl(), serverId)
    }

    private var bookingsRefreshed = false

    var maintenanceLogs by mutableStateOf<List<MaintenanceLogDto>>(emptyList())
        private set
    var isLoadingMaintenanceLogs by mutableStateOf(false)
        private set
    var maintenanceListErrorMessage by mutableStateOf<String?>(null)
        private set

    var showLogDialog by mutableStateOf(false)
        private set
    var logDate by mutableStateOf(System.currentTimeMillis())
        private set
    var logType by mutableStateOf(MAINTENANCE_TYPE_OPTIONS.first())
        private set
    var logStatus by mutableStateOf(MAINTENANCE_STATUS_OPTIONS.first())
        private set
    var logDescription by mutableStateOf("")
        private set
    var logNotes by mutableStateOf("")
        private set
    var isSavingLog by mutableStateOf(false)
        private set
    var logErrorMessage by mutableStateOf<String?>(null)
        private set

    var bookingAccess by mutableStateOf(BookingAccess())
        private set

    fun canBook(instrument: InstrumentEntity): Boolean = bookingAccess.canBook(instrument)

    var showBookingDialog by mutableStateOf(false)
        private set
    var bookingStartTime by mutableStateOf(System.currentTimeMillis())
        private set
    var bookingIsInProgress by mutableStateOf(true)
        private set
    var bookingEndTime by mutableStateOf(System.currentTimeMillis() + 60 * 60 * 1000)
        private set
    var bookingDescription by mutableStateOf("")
        private set
    var bookingMaintenance by mutableStateOf(false)
        private set
    var isSavingBooking by mutableStateOf(false)
        private set
    var bookingErrorMessage by mutableStateOf<String?>(null)
        private set

    val canSaveBooking: Boolean
        get() = bookingDescription.isNotBlank() && (bookingIsInProgress || bookingEndTime > bookingStartTime)

    private var maintenanceLogsRefreshed = false

    var metadataColumns by mutableStateOf<List<MetadataColumnDto>>(emptyList())
        private set
    var isLoadingMetadata by mutableStateOf(false)
        private set
    var metadataErrorMessage by mutableStateOf<String?>(null)
        private set
    var canEditMetadata by mutableStateOf(false)
        private set

    var showAddFieldDialog by mutableStateOf(false)
        private set
    var newFieldName by mutableStateOf("")
        private set
    var newFieldType by mutableStateOf(METADATA_COLUMN_TYPE_OPTIONS.first())
        private set
    var newFieldValue by mutableStateOf("")
        private set
    var newFieldOntologyType by mutableStateOf<String?>(null)
        private set
    var addFieldMode by mutableStateOf(AddFieldMode.MANUAL)
        private set
    var columnTemplates by mutableStateOf<List<MetadataColumnTemplateDto>>(emptyList())
        private set
    var groupedColumnTemplates by mutableStateOf<List<GroupedColumnTemplateDto>>(emptyList())
        private set
    var isLoadingColumnTemplates by mutableStateOf(false)
        private set
    var columnTemplateSearch by mutableStateOf("")
        private set
    var selectedColumnTemplateId by mutableStateOf<Long?>(null)
        private set
    var isOfflineTemplateResults by mutableStateOf(false)
        private set
    var schemaPickerGroup by mutableStateOf<GroupedColumnTemplateDto?>(null)
        private set
    var schemaPickerSchemas by mutableStateOf<List<String>>(emptyList())
        private set
    private var formTemplate: MetadataColumnTemplateDto? = null
    private var formTemplateIsOffline = false
    var newFieldSuggestions by mutableStateOf<List<MetadataValueSuggestion>>(emptyList())
        private set
    var isLoadingNewFieldSuggestions by mutableStateOf(false)
        private set
    var isSavingField by mutableStateOf(false)
        private set
    var fieldDialogErrorMessage by mutableStateOf<String?>(null)
        private set

    var editingColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var editFieldValue by mutableStateOf("")
        private set
    var editFieldSuggestions by mutableStateOf<List<MetadataValueSuggestion>>(emptyList())
        private set
    var isLoadingEditFieldSuggestions by mutableStateOf(false)
        private set
    var editFieldHasOntology by mutableStateOf(false)
        private set
    var editFieldMatchType by mutableStateOf(OntologyMatchType.CONTAINS)
        private set

    private var columnTemplateSearchJob: Job? = null
    private var newFieldSuggestionJob: Job? = null
    private var editFieldSuggestionJob: Job? = null

    private var metadataRefreshed = false

    init {
        viewModelScope.launch {
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            bookingAccess = bookingPermissions.load(instanceId)
            if (!bookingsRefreshed) {
                instrumentRepository.refetchBookings(instanceId, serverId)
                bookingsRefreshed = true
            }
            if (!maintenanceLogsRefreshed) {
                isLoadingMaintenanceLogs = true
                instrumentRepository.fetchMaintenanceLogs(instanceId, serverId).fold(
                    onSuccess = { maintenanceLogs = it },
                    onFailure = { error -> maintenanceListErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
                isLoadingMaintenanceLogs = false
                maintenanceLogsRefreshed = true
            }
        }
        viewModelScope.launch {
            instrument.collect { entity ->
                if (entity?.metadataTableId != null && !metadataRefreshed) {
                    metadataRefreshed = true
                    reloadMetadata()
                }
            }
        }
    }

    fun refreshMetadata() {
        viewModelScope.launch { reloadMetadata() }
    }

    private suspend fun reloadMetadata() {
        isLoadingMetadata = true
        metadataErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        instrumentRepository.fetchMetadataTable(instanceId, serverId).fold(
            onSuccess = { table -> metadataColumns = table.columns; canEditMetadata = table.canEdit },
            onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        )
        isLoadingMetadata = false
    }

    fun openAddFieldDialog() {
        newFieldName = ""
        newFieldType = METADATA_COLUMN_TYPE_OPTIONS.first()
        newFieldValue = ""
        newFieldOntologyType = null
        addFieldMode = AddFieldMode.MANUAL
        columnTemplates = emptyList()
        groupedColumnTemplates = emptyList()
        columnTemplateSearch = ""
        selectedColumnTemplateId = null
        isOfflineTemplateResults = false
        schemaPickerGroup = null
        formTemplate = null
        newFieldSuggestions = emptyList()
        isLoadingNewFieldSuggestions = false
        fieldDialogErrorMessage = null
        showAddFieldDialog = true
    }

    fun dismissAddFieldDialog() {
        showAddFieldDialog = false
        columnTemplateSearchJob?.cancel()
        newFieldSuggestionJob?.cancel()
    }

    fun onNewFieldNameChange(value: String) {
        newFieldName = value
        newFieldOntologyType = null
        scheduleNewFieldSuggestions()
    }

    fun onNewFieldTypeChange(value: String) {
        newFieldType = value
    }

    fun onNewFieldValueChange(value: String) {
        newFieldValue = value
        scheduleNewFieldSuggestions()
    }

    fun selectNewFieldSuggestion(suggestion: MetadataValueSuggestion) {
        newFieldSuggestionJob?.cancel()
        newFieldValue = suggestion.formattedValue
        newFieldSuggestions = emptyList()
        isLoadingNewFieldSuggestions = false
    }

    private fun scheduleNewFieldSuggestions() {
        newFieldSuggestionJob?.cancel()
        val query = newFieldValue.trim()
        val name = newFieldName.trim()
        if (query.length < 2 || name.isBlank()) {
            newFieldSuggestions = emptyList()
            isLoadingNewFieldSuggestions = false
            return
        }
        newFieldSuggestionJob = viewModelScope.launch {
            delay(250)
            isLoadingNewFieldSuggestions = true
            val instanceId = activeContext.value.instanceIdOrNull()
            newFieldSuggestions = metadataOntologySuggester.suggest(
                instanceId = instanceId,
                columnId = null,
                columnName = name,
                explicitOntologyType = newFieldOntologyType,
                query = query
            )
            isLoadingNewFieldSuggestions = false
        }
    }

    fun onAddFieldModeChange(mode: AddFieldMode) {
        addFieldMode = mode
        fieldDialogErrorMessage = null
        if (mode == AddFieldMode.TEMPLATE && groupedColumnTemplates.isEmpty() && !isLoadingColumnTemplates) {
            loadColumnTemplates()
        }
    }

    fun onColumnTemplateSearchChange(value: String) {
        columnTemplateSearch = value
        columnTemplateSearchJob?.cancel()
        columnTemplateSearchJob = viewModelScope.launch {
            delay(300)
            loadColumnTemplates()
        }
    }

    private fun loadColumnTemplates() {
        viewModelScope.launch {
            if (columnTemplateSearch.length < COLUMN_TEMPLATE_MIN_QUERY_LENGTH) {
                groupedColumnTemplates = emptyList()
                columnTemplates = emptyList()
                isOfflineTemplateResults = false
                return@launch
            }
            isLoadingColumnTemplates = true
            val instanceId = activeContext.value.instanceIdOrNull()
            metadataColumnRepository.groupedColumnTemplates(instanceId, columnTemplateSearch).fold(
                onSuccess = { groups ->
                    groupedColumnTemplates = groups
                    columnTemplates = emptyList()
                    isOfflineTemplateResults = false
                },
                onFailure = {
                    groupedColumnTemplates = emptyList()
                    val offline = columnTemplateStore.search(columnTemplateSearch)
                    columnTemplates = offline
                    isOfflineTemplateResults = offline.isNotEmpty()
                    fieldDialogErrorMessage = null
                }
            )
            isLoadingColumnTemplates = false
        }
    }

    fun selectColumnTemplateGroup(group: GroupedColumnTemplateDto) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val defaultSchema = ontologyPreferencesStore.effectiveSdrfSchema(activeContext.value).first()
            val tableSchemas = metadataColumnRepository.tableSchemas(instanceId, metadataColumns)
            when (val choice = resolveColumnTemplateChoice(group, defaultSchema, tableSchemas)) {
                is ColumnTemplateChoice.UseTemplate -> applyTemplateToManualForm(choice.template)
                is ColumnTemplateChoice.UseSchema -> loadAndApplyTemplateFromSchema(choice.group, choice.schema)
                is ColumnTemplateChoice.AskForSchema -> {
                    schemaPickerSchemas = choice.schemas
                    schemaPickerGroup = choice.group
                }
            }
        }
    }

    fun dismissSchemaPicker() {
        schemaPickerGroup = null
    }

    fun showAllSchemas() {
        schemaPickerSchemas = schemaPickerGroup?.schemas.orEmpty()
    }

    fun chooseSchemaForGroup(schema: String) {
        val group = schemaPickerGroup ?: return
        schemaPickerGroup = null
        viewModelScope.launch { loadAndApplyTemplateFromSchema(group, schema) }
    }

    private suspend fun loadAndApplyTemplateFromSchema(group: GroupedColumnTemplateDto, schema: String) {
        val instanceId = activeContext.value.instanceIdOrNull()
        val columnName = group.columnName
        metadataColumnRepository.columnTemplateInSchema(instanceId, columnName, group.columnType, schema).fold(
            onSuccess = { template ->
                if (template == null) {
                    fieldDialogErrorMessage = "No template found for \"$columnName\" in schema \"$schema\"."
                } else {
                    applyTemplateToManualForm(template)
                }
            },
            onFailure = { error ->
                fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        )
    }

    fun selectColumnTemplate(templateId: Long) {
        selectedColumnTemplateId = templateId
        val template = columnTemplates.find { it.id == templateId } ?: return
        applyTemplateToManualForm(template, offline = isOfflineTemplateResults)
    }

    private fun applyTemplateToManualForm(template: MetadataColumnTemplateDto, offline: Boolean = false) {
        formTemplate = template
        formTemplateIsOffline = offline
        newFieldName = template.columnName
        newFieldType = template.columnType
        newFieldOntologyType = template.ontologyType
        newFieldValue = template.defaultValue.orEmpty()
        newFieldSuggestions = emptyList()
        addFieldMode = AddFieldMode.MANUAL
        fieldDialogErrorMessage = null
        scheduleNewFieldSuggestions()
    }

    private fun linkedFormTemplate(): MetadataColumnTemplateDto? =
        formTemplate?.takeIf { it.columnName == newFieldName.trim() && it.columnType == newFieldType }

    fun saveNewField() {
        if (newFieldName.isBlank()) return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val resolvedOntology = metadataOntologySuggester
                .resolveOntologyConfig(newFieldName.trim(), newFieldOntologyType)
                ?.ontologyType
            val result = instrumentRepository.addMetadataColumn(
                instanceId,
                serverId,
                newFieldName.trim(),
                newFieldType,
                newFieldValue.trim().ifBlank { null },
                resolvedOntology,
                templateId = linkedFormTemplate()?.takeUnless { formTemplateIsOffline }?.id,
                linkTemplate = formTemplateIsOffline && linkedFormTemplate() != null
            )
            isSavingField = false
            result.fold(
                onSuccess = { showAddFieldDialog = false; reloadMetadata() },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openEditFieldDialog(column: MetadataColumnDto) {
        editingColumn = column
        editFieldValue = column.value.orEmpty()
        editFieldSuggestions = emptyList()
        isLoadingEditFieldSuggestions = false
        editFieldMatchType = OntologyMatchType.CONTAINS
        editFieldHasOntology = false
        fieldDialogErrorMessage = null
        viewModelScope.launch {
            editFieldHasOntology = metadataOntologySuggester.resolveOntologyConfig(column.name, column.ontologyType) != null
        }
    }

    fun dismissEditFieldDialog() {
        editingColumn = null
        editFieldSuggestionJob?.cancel()
    }

    fun onEditFieldValueChange(value: String) {
        editFieldValue = value
        scheduleEditFieldSuggestions()
    }

    fun onEditFieldMatchTypeChange(matchType: OntologyMatchType) {
        editFieldMatchType = matchType
        scheduleEditFieldSuggestions()
    }

    fun selectEditFieldSuggestion(suggestion: MetadataValueSuggestion) {
        editFieldSuggestionJob?.cancel()
        editFieldValue = suggestion.formattedValue
        editFieldSuggestions = emptyList()
        isLoadingEditFieldSuggestions = false
    }

    private fun scheduleEditFieldSuggestions() {
        editFieldSuggestionJob?.cancel()
        val column = editingColumn ?: return
        val query = editFieldValue.trim()
        if (query.length < 2 || column.readonly) {
            editFieldSuggestions = emptyList()
            isLoadingEditFieldSuggestions = false
            return
        }
        editFieldSuggestionJob = viewModelScope.launch {
            delay(250)
            isLoadingEditFieldSuggestions = true
            val instanceId = activeContext.value.instanceIdOrNull()
            editFieldSuggestions = metadataOntologySuggester.suggest(
                instanceId = instanceId,
                columnId = column.id,
                columnName = column.name,
                explicitOntologyType = column.ontologyType,
                query = query,
                matchType = editFieldMatchType
            )
            isLoadingEditFieldSuggestions = false
        }
    }

    fun saveEditedFieldValue() {
        val column = editingColumn ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.updateMetadataValue(instanceId, serverId, column.id, editFieldValue)
            isSavingField = false
            result.fold(
                onSuccess = { editingColumn = null; reloadMetadata() },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteMetadataField(column: MetadataColumnDto) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            instrumentRepository.removeMetadataColumn(instanceId, serverId, column.id).fold(
                onSuccess = { reloadMetadata() },
                onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openBookingDialog() {
        bookingStartTime = System.currentTimeMillis()
        bookingIsInProgress = true
        bookingEndTime = bookingStartTime + 60 * 60 * 1000
        bookingDescription = ""
        bookingMaintenance = false
        bookingErrorMessage = null
        showBookingDialog = true
    }

    fun dismissBookingDialog() {
        showBookingDialog = false
    }

    fun onBookingStartTimeChange(value: Long) {
        bookingStartTime = value
    }

    fun onBookingIsInProgressChange(value: Boolean) {
        bookingIsInProgress = value
    }

    fun onBookingEndTimeChange(value: Long) {
        bookingEndTime = value
    }

    fun onBookingDescriptionChange(value: String) {
        bookingDescription = value
    }

    fun onBookingMaintenanceChange(value: Boolean) {
        bookingMaintenance = value
    }

    fun saveBooking() {
        if (!canSaveBooking) return
        viewModelScope.launch {
            isSavingBooking = true
            bookingErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.createBooking(
                instanceId,
                serverId,
                bookingStartTime,
                if (bookingIsInProgress) null else bookingEndTime,
                bookingDescription.trim(),
                bookingMaintenance
            )
            isSavingBooking = false
            result.fold(
                onSuccess = { showBookingDialog = false },
                onFailure = { error -> bookingErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openLogDialog() {
        logDate = System.currentTimeMillis()
        logType = MAINTENANCE_TYPE_OPTIONS.first()
        logStatus = MAINTENANCE_STATUS_OPTIONS.first()
        logDescription = ""
        logNotes = ""
        logErrorMessage = null
        showLogDialog = true
    }

    fun dismissLogDialog() {
        showLogDialog = false
    }

    fun onLogDateChange(value: Long) {
        logDate = value
    }

    fun onLogTypeChange(value: String) {
        logType = value
    }

    fun onLogStatusChange(value: String) {
        logStatus = value
    }

    fun onLogDescriptionChange(value: String) {
        logDescription = value
    }

    fun onLogNotesChange(value: String) {
        logNotes = value
    }

    private suspend fun reloadMaintenanceLogs() {
        val instanceId = activeContext.value.instanceIdOrNull()
        instrumentRepository.fetchMaintenanceLogs(instanceId, serverId).onSuccess { maintenanceLogs = it }
    }

    fun saveMaintenanceLog() {
        viewModelScope.launch {
            isSavingLog = true
            logErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.createMaintenanceLog(
                instanceId,
                serverId,
                logDate,
                logType,
                logStatus,
                logDescription.trim().ifBlank { null },
                logNotes.trim().ifBlank { null }
            )
            isSavingLog = false
            result.fold(
                onSuccess = {
                    showLogDialog = false
                    reloadMaintenanceLogs()
                },
                onFailure = { error -> logErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun completeLog(logId: Long) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            instrumentRepository.completeMaintenanceLog(instanceId, logId).fold(
                onSuccess = { reloadMaintenanceLogs() },
                onFailure = { error -> maintenanceListErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
