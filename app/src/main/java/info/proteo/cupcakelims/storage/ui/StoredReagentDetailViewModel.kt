package info.proteo.cupcakelims.storage.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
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
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.ReagentSubscriptionDto
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.storage.data.StoredReagentAnnotationDto
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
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

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = StoredReagentDetailViewModel.Factory::class)
class StoredReagentDetailViewModel @AssistedInject constructor(
    @Assisted private val clientId: String,
    instanceRepository: InstanceRepository,
    private val reagentRepository: ReagentRepository,
    private val storageLocationRepository: StorageLocationRepository,
    private val labGroupRepository: LabGroupRepository,
    private val metadataColumnRepository: MetadataColumnRepository,
    private val metadataOntologySuggester: MetadataOntologySuggester,
    private val ontologyPreferencesStore: OntologyPreferencesStore,
    private val columnTemplateStore: ColumnTemplateStore,
    val nfcController: CupcakeNFCController,
    private val backupReplayRepository: BackupReplayRepository
) : ViewModel() {

    suspend fun lookupDeletion(): List<DeletedResourceDto> {
        val serverId = reagent.value?.serverId ?: return emptyList()
        return backupReplayRepository.lookupDeletedResources(listOf(DeletedResourceQuery("stored_reagent", serverId)))
    }

    @AssistedFactory
    interface Factory {
        fun create(clientId: String): StoredReagentDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val reagent: StateFlow<StoredReagentEntity?> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeStoredReagent(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val actions: StateFlow<List<ReagentActionEntity>> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeReagentActions(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allLocations: StateFlow<List<StorageLocationEntity>> = activeContext
        .flatMapLatest { ctx -> storageLocationRepository.observeAll(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val labGroups: StateFlow<List<LabGroupEntity>> = activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var locationBreadcrumb by mutableStateOf<String?>(null)
        private set
    var shareUrl by mutableStateOf<String?>(null)
        private set
    var serverBaseUrl by mutableStateOf<String?>(null)
        private set
    var showEditDialog by mutableStateOf(false)
        private set
    var showAccessDialog by mutableStateOf(false)
        private set
    var isSavingEdit by mutableStateOf(false)
        private set
    var editErrorMessage by mutableStateOf<String?>(null)
        private set
    var searchedUsers by mutableStateOf<List<UserDto>>(emptyList())
        private set
    var documents by mutableStateOf<List<StoredReagentAnnotationDto>>(emptyList())
        private set
    var subscription by mutableStateOf<ReagentSubscriptionDto?>(null)
        private set

    var showActionDialog by mutableStateOf(false)
        private set
    var actionType by mutableStateOf("add")
        private set
    var actionQuantity by mutableStateOf("")
        private set
    var actionNotes by mutableStateOf("")
        private set
    var isSavingAction by mutableStateOf(false)
        private set
    var actionErrorMessage by mutableStateOf<String?>(null)
        private set

    val canSaveAction: Boolean
        get() = actionQuantity.toDoubleOrNull()?.let { it > 0 } == true

    fun openActionDialog() {
        actionType = "add"
        actionQuantity = ""
        actionNotes = ""
        actionErrorMessage = null
        showActionDialog = true
    }

    fun dismissActionDialog() {
        showActionDialog = false
    }

    fun onActionTypeChange(value: String) {
        actionType = value
    }

    fun onActionQuantityChange(value: String) {
        if (value.isEmpty() || value.matches(Regex("^\\d*\\.?\\d*$"))) actionQuantity = value
    }

    fun onActionNotesChange(value: String) {
        actionNotes = value
    }

    fun recordAction() {
        if (!canSaveAction) return
        viewModelScope.launch {
            isSavingAction = true
            actionErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.recordAction(
                instanceId, clientId, actionType, actionQuantity.toDouble(), actionNotes.trim().ifBlank { null }
            )
            isSavingAction = false
            result.fold(
                onSuccess = { showActionDialog = false },
                onFailure = { error -> actionErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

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
    private var extrasRefreshedForServerId: Long? = null

    init {
        viewModelScope.launch {
            reagent.collect { entity ->
                val instanceId = activeContext.value.instanceIdOrNull()
                if (entity != null) {
                    locationBreadcrumb = storageLocationRepository.breadcrumb(instanceId, entity.storageLocationServerId)
                    val baseUrl = reagentRepository.baseUrl(instanceId)
                    serverBaseUrl = baseUrl
                    shareUrl = entity.serverId?.let { id ->
                        CupcakeScanPayloadParser.shareUrlForStoredReagent(baseUrl, id, entity.storageLocationServerId)
                    }
                }
                val serverId = entity?.serverId
                if (serverId != null && entity.metadataTableId != null && !metadataRefreshed) {
                    metadataRefreshed = true
                    reloadMetadata(serverId)
                }
                if (serverId != null && extrasRefreshedForServerId != serverId) {
                    extrasRefreshedForServerId = serverId
                    reagentRepository.fetchDocuments(instanceId, serverId).onSuccess { documents = it }
                    subscription = reagentRepository.fetchMySubscription(instanceId, serverId)
                }
            }
        }
    }

    fun openEditDialog() {
        editErrorMessage = null
        showEditDialog = true
    }

    fun dismissEditDialog() {
        showEditDialog = false
    }

    fun openAccessDialog() {
        editErrorMessage = null
        searchedUsers = emptyList()
        showAccessDialog = true
    }

    fun dismissAccessDialog() {
        showAccessDialog = false
    }

    fun searchUsers(query: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            searchedUsers = reagentRepository.searchUsers(instanceId, query)
        }
    }

    fun saveEdits(
        storageLocationServerId: Long,
        molecularWeight: Double?,
        notes: String?,
        barcode: String?,
        shareable: Boolean,
        accessAll: Boolean,
        pngBase64: String?,
        expirationDate: String?,
        lowStockThreshold: Double?,
        notifyOnLowStock: Boolean
    ) {
        val current = reagent.value ?: return
        viewModelScope.launch {
            isSavingEdit = true
            editErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.updateStoredReagent(
                instanceId = instanceId,
                clientId = clientId,
                storageLocationServerId = storageLocationServerId,
                molecularWeight = molecularWeight,
                notes = notes,
                barcode = barcode,
                shareable = shareable,
                accessAll = accessAll,
                accessUsers = CupcakeScanPayloadParser.parseIdCsv(current.accessUsersCsv),
                accessLabGroups = CupcakeScanPayloadParser.parseIdCsv(current.accessLabGroupsCsv),
                pngBase64 = pngBase64,
                expirationDate = expirationDate,
                lowStockThreshold = lowStockThreshold,
                notifyOnLowStock = notifyOnLowStock
            )
            isSavingEdit = false
            result.fold(
                onSuccess = { showEditDialog = false },
                onFailure = { err -> editErrorMessage = (err as? ApiError)?.userFacingMessage ?: err.message }
            )
        }
    }

    fun saveAccess(shareable: Boolean, accessAll: Boolean, accessLabGroups: List<Long>, accessUsers: List<Long>) {
        val current = reagent.value ?: return
        viewModelScope.launch {
            isSavingEdit = true
            editErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.updateStoredReagent(
                instanceId = instanceId,
                clientId = clientId,
                storageLocationServerId = current.storageLocationServerId,
                molecularWeight = current.molecularWeight,
                notes = current.notes,
                barcode = current.barcode,
                shareable = shareable,
                accessAll = accessAll,
                accessUsers = accessUsers,
                accessLabGroups = accessLabGroups,
                pngBase64 = current.pngBase64,
                expirationDate = current.expirationDate,
                lowStockThreshold = current.lowStockThreshold,
                notifyOnLowStock = current.notifyOnLowStock
            )
            isSavingEdit = false
            result.fold(
                onSuccess = { showAccessDialog = false },
                onFailure = { err -> editErrorMessage = (err as? ApiError)?.userFacingMessage ?: err.message }
            )
        }
    }

    fun deleteReagent(onDeleted: () -> Unit) {
        viewModelScope.launch {
            isSavingEdit = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.deleteStoredReagent(instanceId, clientId)
            isSavingEdit = false
            result.fold(
                onSuccess = { showEditDialog = false; onDeleted() },
                onFailure = { err -> editErrorMessage = (err as? ApiError)?.userFacingMessage ?: err.message }
            )
        }
    }

    fun deleteDocument(junctionId: Long) {
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            reagentRepository.deleteDocument(instanceId, junctionId).onSuccess {
                reagentRepository.fetchDocuments(instanceId, serverId).onSuccess { documents = it }
            }
        }
    }

    fun updateSubscription(notifyOnLowStock: Boolean, notifyOnExpiry: Boolean) {
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            reagentRepository.upsertSubscription(
                instanceId = instanceId,
                storedReagentServerId = serverId,
                existingId = subscription?.id,
                notifyOnLowStock = notifyOnLowStock,
                notifyOnExpiry = notifyOnExpiry
            ).onSuccess { subscription = it }
        }
    }

    fun refreshMetadata(serverId: Long) {
        viewModelScope.launch { reloadMetadata(serverId) }
    }

    private suspend fun reloadMetadata(serverId: Long) {
        isLoadingMetadata = true
        metadataErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        reagentRepository.fetchMetadataTable(instanceId, serverId).fold(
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
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val resolvedOntology = metadataOntologySuggester
                .resolveOntologyConfig(newFieldName.trim(), newFieldOntologyType)
                ?.ontologyType
            val result = reagentRepository.addMetadataColumn(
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
                onSuccess = { showAddFieldDialog = false; reloadMetadata(serverId) },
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
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.updateMetadataValue(instanceId, serverId, column.id, editFieldValue)
            isSavingField = false
            result.fold(
                onSuccess = { editingColumn = null; reloadMetadata(serverId) },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteMetadataField(column: MetadataColumnDto) {
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            reagentRepository.removeMetadataColumn(instanceId, serverId, column.id).fold(
                onSuccess = { reloadMetadata(serverId) },
                onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
