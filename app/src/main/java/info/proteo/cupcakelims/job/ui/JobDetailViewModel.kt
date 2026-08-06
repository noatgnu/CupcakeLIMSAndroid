package info.proteo.cupcakelims.job.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.metadata.ui.AddFieldMode
import info.proteo.cupcakelims.navigation.JobDetailRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JobDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    instanceRepository: InstanceRepository,
    private val jobRepository: JobRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    val clientId: String = savedStateHandle.toRoute<JobDetailRoute>().clientId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val job: StateFlow<JobEntity?> = activeContext
        .flatMapLatest { ctx -> jobRepository.observeJob(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var showCancelDialog by mutableStateOf(false)
        private set
    var isSubmitting by mutableStateOf(false)
        private set
    var isCancelling by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var funder by mutableStateOf("")
        private set
    var costCenter by mutableStateOf("")
        private set
    var isSavingFunding by mutableStateOf(false)
        private set
    var fundingErrorMessage by mutableStateOf<String?>(null)
        private set
    private var fundingSeeded = false

    val hasFundingChanges: Boolean
        get() {
            val current = job.value ?: return false
            return funder.trim() != current.funder.orEmpty() || costCenter.trim() != current.costCenter.orEmpty()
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
    var isSavingField by mutableStateOf(false)
        private set
    var fieldDialogErrorMessage by mutableStateOf<String?>(null)
        private set

    var addFieldMode by mutableStateOf(AddFieldMode.MANUAL)
        private set
    var columnTemplates by mutableStateOf<List<MetadataColumnTemplateDto>>(emptyList())
        private set
    var isLoadingColumnTemplates by mutableStateOf(false)
        private set
    var columnTemplateSearch by mutableStateOf("")
        private set
    var selectedColumnTemplateId by mutableStateOf<Long?>(null)
        private set
    private var columnTemplateSearchJob: Job? = null

    var editingColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var editFieldValue by mutableStateOf("")
        private set

    private var metadataRefreshed = false

    var showCreateTableDialog by mutableStateOf(false)
        private set
    var newTableName by mutableStateOf("")
        private set
    var newTableSampleCount by mutableStateOf("1")
        private set
    var isCreatingTable by mutableStateOf(false)
        private set
    var createTableErrorMessage by mutableStateOf<String?>(null)
        private set

    var tableTemplates by mutableStateOf<List<MetadataTableTemplateDto>>(emptyList())
        private set
    var isLoadingTableTemplates by mutableStateOf(false)
        private set
    var tableTemplateSearch by mutableStateOf("")
        private set
    var selectedTableTemplateId by mutableStateOf<Long?>(null)
        private set
    private var tableTemplateSearchJob: Job? = null

    init {
        viewModelScope.launch {
            job.collect { current ->
                if (current != null && !fundingSeeded) {
                    funder = current.funder.orEmpty()
                    costCenter = current.costCenter.orEmpty()
                    fundingSeeded = true
                }
                if (current?.metadataTableId != null && !metadataRefreshed) {
                    metadataRefreshed = true
                    reloadMetadata()
                }
            }
        }
    }

    fun onFunderChange(value: String) {
        funder = value
    }

    fun onCostCenterChange(value: String) {
        costCenter = value
    }

    fun saveFunderCostCenter() {
        viewModelScope.launch {
            isSavingFunding = true
            fundingErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.updateFunderCostCenter(
                instanceId,
                clientId,
                funder.trim().ifBlank { null },
                costCenter.trim().ifBlank { null }
            )
            isSavingFunding = false
            result.onFailure { error -> fundingErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    val assignableLabGroups: StateFlow<List<LabGroupEntity>> = activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .map { groups -> groups.filter { it.allowProcessJobs } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var showLabGroupPicker by mutableStateOf(false)
        private set
    var isSavingLabGroup by mutableStateOf(false)
        private set
    var labGroupErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openLabGroupPicker() {
        showLabGroupPicker = true
    }

    fun dismissLabGroupPicker() {
        showLabGroupPicker = false
    }

    fun assignLabGroup(labGroupServerId: Long?) {
        viewModelScope.launch {
            isSavingLabGroup = true
            labGroupErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.updateJobLabGroup(instanceId, clientId, labGroupServerId)
            isSavingLabGroup = false
            showLabGroupPicker = false
            result.onFailure { error -> labGroupErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    var showStaffPicker by mutableStateOf(false)
        private set
    var staffPickerMembers by mutableStateOf<List<MemberDto>>(emptyList())
        private set
    var selectedStaffUsernames by mutableStateOf<Set<String>>(emptySet())
        private set
    var isLoadingStaffPicker by mutableStateOf(false)
        private set
    var isSavingStaff by mutableStateOf(false)
        private set
    var staffErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openStaffPicker() {
        val labGroupId = job.value?.labGroupId ?: return
        showStaffPicker = true
        selectedStaffUsernames = job.value?.staffUsernames.orEmpty().toSet()
        viewModelScope.launch {
            isLoadingStaffPicker = true
            val instanceId = activeContext.value.instanceIdOrNull()
            labGroupRepository.fetchMembers(instanceId, labGroupId).fold(
                onSuccess = { staffPickerMembers = it },
                onFailure = { error -> staffErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoadingStaffPicker = false
        }
    }

    fun dismissStaffPicker() {
        showStaffPicker = false
    }

    fun toggleStaffMember(username: String) {
        selectedStaffUsernames = if (username in selectedStaffUsernames) {
            selectedStaffUsernames - username
        } else {
            selectedStaffUsernames + username
        }
    }

    fun saveStaff() {
        viewModelScope.launch {
            isSavingStaff = true
            staffErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val staffIds = staffPickerMembers.filter { it.username in selectedStaffUsernames }.map { it.id }
            val result = jobRepository.updateJobStaff(instanceId, clientId, staffIds)
            isSavingStaff = false
            result.fold(
                onSuccess = { showStaffPicker = false },
                onFailure = { error -> staffErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openCancelDialog() {
        showCancelDialog = true
    }

    fun dismissCancelDialog() {
        showCancelDialog = false
    }

    fun submitJob() {
        viewModelScope.launch {
            isSubmitting = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.submitJob(instanceId, clientId)
            isSubmitting = false
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    fun cancelJob() {
        viewModelScope.launch {
            isCancelling = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.cancelJob(instanceId, clientId)
            isCancelling = false
            showCancelDialog = false
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    private suspend fun reloadMetadata() {
        val tableId = job.value?.metadataTableId ?: return
        isLoadingMetadata = true
        metadataErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        jobRepository.fetchMetadataTable(instanceId, tableId).fold(
            onSuccess = { table -> metadataColumns = table.columns; canEditMetadata = table.canEdit },
            onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        )
        isLoadingMetadata = false
    }

    fun openAddFieldDialog() {
        newFieldName = ""
        newFieldType = METADATA_COLUMN_TYPE_OPTIONS.first()
        newFieldValue = ""
        fieldDialogErrorMessage = null
        addFieldMode = AddFieldMode.MANUAL
        columnTemplates = emptyList()
        columnTemplateSearch = ""
        selectedColumnTemplateId = null
        showAddFieldDialog = true
    }

    fun dismissAddFieldDialog() {
        showAddFieldDialog = false
        columnTemplateSearchJob?.cancel()
    }

    fun onNewFieldNameChange(value: String) {
        newFieldName = value
    }

    fun onNewFieldTypeChange(value: String) {
        newFieldType = value
    }

    fun onNewFieldValueChange(value: String) {
        newFieldValue = value
    }

    fun onAddFieldModeChange(mode: AddFieldMode) {
        addFieldMode = mode
        fieldDialogErrorMessage = null
        if (mode == AddFieldMode.TEMPLATE && columnTemplates.isEmpty() && !isLoadingColumnTemplates) {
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
            isLoadingColumnTemplates = true
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.listColumnTemplates(instanceId, columnTemplateSearch).fold(
                onSuccess = { columnTemplates = it },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoadingColumnTemplates = false
        }
    }

    fun selectColumnTemplate(templateId: Long) {
        selectedColumnTemplateId = templateId
    }

    fun saveNewField() {
        val tableId = job.value?.metadataTableId ?: return
        if (addFieldMode == AddFieldMode.TEMPLATE) {
            val template = columnTemplates.find { it.id == selectedColumnTemplateId } ?: return
            viewModelScope.launch {
                isSavingField = true
                fieldDialogErrorMessage = null
                val instanceId = activeContext.value.instanceIdOrNull()
                val result = jobRepository.addMetadataColumn(
                    instanceId, tableId, template.columnName, template.columnType, template.defaultValue
                )
                isSavingField = false
                result.fold(
                    onSuccess = { showAddFieldDialog = false; reloadMetadata() },
                    onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
            }
            return
        }
        if (newFieldName.isBlank()) return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.addMetadataColumn(
                instanceId, tableId, newFieldName.trim(), newFieldType, newFieldValue.trim().ifBlank { null }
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
        fieldDialogErrorMessage = null
    }

    fun dismissEditFieldDialog() {
        editingColumn = null
    }

    fun onEditFieldValueChange(value: String) {
        editFieldValue = value
    }

    fun saveEditedFieldValue() {
        val column = editingColumn ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = jobRepository.updateMetadataColumnValue(instanceId, column.id, editFieldValue)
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
            jobRepository.removeMetadataColumn(instanceId, column.id).fold(
                onSuccess = { reloadMetadata() },
                onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openCreateTableDialog() {
        newTableName = job.value?.jobName.orEmpty()
        newTableSampleCount = "1"
        createTableErrorMessage = null
        selectedTableTemplateId = null
        tableTemplateSearch = ""
        showCreateTableDialog = true
        loadTableTemplates()
    }

    fun dismissCreateTableDialog() {
        showCreateTableDialog = false
        tableTemplateSearchJob?.cancel()
    }

    fun onNewTableNameChange(value: String) {
        newTableName = value
    }

    fun onNewTableSampleCountChange(value: String) {
        if (value.isEmpty() || value.matches(Regex("^\\d*$"))) newTableSampleCount = value
    }

    fun onTableTemplateSearchChange(value: String) {
        tableTemplateSearch = value
        tableTemplateSearchJob?.cancel()
        tableTemplateSearchJob = viewModelScope.launch {
            delay(300)
            loadTableTemplates()
        }
    }

    private fun loadTableTemplates() {
        viewModelScope.launch {
            isLoadingTableTemplates = true
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.listMetadataTableTemplates(instanceId, tableTemplateSearch).fold(
                onSuccess = { tableTemplates = it },
                onFailure = { error -> createTableErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoadingTableTemplates = false
        }
    }

    fun selectTableTemplate(templateId: Long?) {
        selectedTableTemplateId = templateId
    }

    fun createMetadataTable() {
        val sampleCount = newTableSampleCount.toIntOrNull()
        if (sampleCount == null || sampleCount < 1) return
        val templateId = selectedTableTemplateId
        if (templateId == null && newTableName.isBlank()) return
        viewModelScope.launch {
            isCreatingTable = true
            createTableErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = if (templateId != null) {
                jobRepository.createMetadataTableFromExistingTemplate(instanceId, clientId, templateId, sampleCount)
            } else {
                jobRepository.createMetadataTable(instanceId, clientId, newTableName.trim(), sampleCount)
            }
            isCreatingTable = false
            result.fold(
                onSuccess = { showCreateTableDialog = false },
                onFailure = { error -> createTableErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
