package info.proteo.cupcakelims.job.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.proteo.cupcakelims.project.data.ProjectRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.asynctask.data.AsyncTaskRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.job.data.ProjectColumnHistory
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.metadata.data.COLUMN_TEMPLATE_MIN_QUERY_LENGTH
import info.proteo.cupcakelims.metadata.data.ColumnTemplateChoice
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.metadata.data.MetadataValueSuggestion
import info.proteo.cupcakelims.metadata.data.resolveColumnTemplateChoice
import info.proteo.cupcakelims.ontology.data.ColumnTemplateStore
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.metadata.data.SamplePoolDto
import info.proteo.cupcakelims.metadata.data.formatSampleIndices
import info.proteo.cupcakelims.metadata.data.parseSampleIndices
import info.proteo.cupcakelims.metadata.ui.AddFieldMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = JobDetailViewModel.Factory::class)
class JobDetailViewModel @AssistedInject constructor(
    @Assisted val clientId: String,
    instanceRepository: InstanceRepository,
    private val jobRepository: JobRepository,
    projectRepository: ProjectRepository,
    private val labGroupRepository: LabGroupRepository,
    private val asyncTaskRepository: AsyncTaskRepository,
    private val ontologyPreferencesStore: OntologyPreferencesStore,
    private val columnTemplateStore: ColumnTemplateStore,
    private val metadataOntologySuggester: MetadataOntologySuggester
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(clientId: String): JobDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val job: StateFlow<JobEntity?> = activeContext
        .flatMapLatest { ctx -> jobRepository.observeJob(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val availableProjects = activeContext
        .flatMapLatest { projectRepository.observeProjects(it.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val isProjectMissing: StateFlow<Boolean> = combine(
        activeContext.flatMapLatest { jobRepository.observeJob(it.instanceIdOrNull(), clientId) },
        activeContext.flatMapLatest { projectRepository.observeProjects(it.instanceIdOrNull()) }
    ) { current, projects ->
        current?.projectClientId?.let { id -> projects.none { it.clientId == id } }
            ?: current?.projectId?.let { id -> projects.none { it.serverId == id } }
            ?: false
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)


    fun assignProject(projectClientId: String?) {
        viewModelScope.launch {
            jobRepository.updateProject(activeContext.value.instanceIdOrNull(), clientId, projectClientId)
                .onFailure { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
        }
    }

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
    var metadataTableSampleCount by mutableStateOf(0)
        private set

    var isExporting by mutableStateOf(false)
        private set
    var exportMessage by mutableStateOf<String?>(null)
        private set

    var showRemoveSamplesDialog by mutableStateOf(false)
        private set
    var removeSamplesText by mutableStateOf("")
        private set
    var isRemovingSamples by mutableStateOf(false)
        private set
    var removeSamplesErrorMessage by mutableStateOf<String?>(null)
        private set
    var removeSamplesResultMessage by mutableStateOf<String?>(null)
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
    var groupedColumnTemplates by mutableStateOf<List<GroupedColumnTemplateDto>>(emptyList())
        private set
    var schemaPickerGroup by mutableStateOf<GroupedColumnTemplateDto?>(null)
        private set
    var isOfflineTemplateResults by mutableStateOf(false)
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
    var newFieldSuggestions by mutableStateOf<List<MetadataValueSuggestion>>(emptyList())
        private set
    var isLoadingNewFieldSuggestions by mutableStateOf(false)
        private set
    private var newFieldSuggestionJob: Job? = null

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
    private var editFieldSuggestionJob: Job? = null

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

    var samplePools by mutableStateOf<List<SamplePoolDto>>(emptyList())
        private set
    var isLoadingSamplePools by mutableStateOf(false)
        private set
    var samplePoolsErrorMessage by mutableStateOf<String?>(null)
        private set

    var showPoolDialog by mutableStateOf(false)
        private set
    var editingPool by mutableStateOf<SamplePoolDto?>(null)
        private set
    var poolName by mutableStateOf("")
        private set
    var poolDescription by mutableStateOf("")
        private set
    var poolIsReference by mutableStateOf(false)
        private set
    var pooledOnlySamplesText by mutableStateOf("")
        private set
    var pooledAndIndependentSamplesText by mutableStateOf("")
        private set
    var isSavingPool by mutableStateOf(false)
        private set
    var poolDialogErrorMessage by mutableStateOf<String?>(null)
        private set

    val canSavePool: Boolean
        get() {
            if (poolName.isBlank()) return false
            val onlySamples = parseSampleIndices(pooledOnlySamplesText) ?: return false
            val independentSamples = parseSampleIndices(pooledAndIndependentSamplesText) ?: return false
            if (onlySamples.isEmpty() && independentSamples.isEmpty()) return false
            if (onlySamples.any { it in independentSamples }) return false
            val maxIndex = (onlySamples + independentSamples).maxOrNull() ?: 0
            return maxIndex <= metadataTableSampleCount
        }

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

    fun refreshMetadata() {
        viewModelScope.launch { reloadMetadata() }
    }

    var isShowingShareDialog by mutableStateOf(false)
        private set
    var shareToken by mutableStateOf<String?>(null)
        private set
    var isLoadingShareToken by mutableStateOf(false)
        private set
    var isGeneratingShareToken by mutableStateOf(false)
        private set
    var isRevokingShareToken by mutableStateOf(false)
        private set
    var shareTokenErrorMessage by mutableStateOf<String?>(null)
        private set

    val shareLink: String?
        get() {
            val token = shareToken ?: return null
            val instance = (activeContext.value as? ActiveContext.Instance)?.instance ?: return null
            var origin = instance.baseUrl
            for (suffix in listOf("api/v1/", "api/v1")) {
                if (origin.endsWith(suffix)) {
                    origin = origin.removeSuffix(suffix)
                    break
                }
            }
            if (!origin.endsWith("/")) origin += "/"
            return "${origin}shared/$token"
        }

    fun openShareDialog() {
        val tableId = job.value?.metadataTableId ?: return
        isShowingShareDialog = true
        shareTokenErrorMessage = null
        viewModelScope.launch {
            isLoadingShareToken = true
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.fetchMetadataTable(instanceId, tableId).fold(
                onSuccess = { table -> shareToken = table.shareToken },
                onFailure = { shareToken = null }
            )
            isLoadingShareToken = false
        }
    }

    fun dismissShareDialog() {
        isShowingShareDialog = false
    }

    fun generateShareToken() {
        val tableId = job.value?.metadataTableId ?: return
        viewModelScope.launch {
            isGeneratingShareToken = true
            shareTokenErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.generateMetadataTableShareToken(instanceId, tableId).fold(
                onSuccess = { token -> shareToken = token },
                onFailure = { error -> shareTokenErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isGeneratingShareToken = false
        }
    }

    fun revokeShareToken() {
        val tableId = job.value?.metadataTableId ?: return
        viewModelScope.launch {
            isRevokingShareToken = true
            shareTokenErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.revokeMetadataTableShareToken(instanceId, tableId).fold(
                onSuccess = { shareToken = null },
                onFailure = { error -> shareTokenErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isRevokingShareToken = false
        }
    }

    fun exportAsExcel() = submitExport(isExcel = true)

    fun exportAsSdrf() = submitExport(isExcel = false)

    fun dismissExportMessage() {
        exportMessage = null
    }

    private fun submitExport(isExcel: Boolean) {
        if (isExporting) return
        val tableId = job.value?.metadataTableId ?: return
        viewModelScope.launch {
            isExporting = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val columnIds = metadataColumns.map { it.id }
            val includePools = samplePools.isNotEmpty()
            val result = if (isExcel) {
                asyncTaskRepository.queueExcelExport(instanceId, tableId, columnIds, metadataTableSampleCount, includePools)
            } else {
                asyncTaskRepository.queueSdrfExport(instanceId, tableId, columnIds, metadataTableSampleCount, includePools)
            }
            exportMessage = result.fold(
                onSuccess = { response -> "Export queued (task ${response.taskId}). Check Async Tasks for progress and download." },
                onFailure = { error -> (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isExporting = false
        }
    }

    fun openRemoveSamplesDialog() {
        showRemoveSamplesDialog = true
        removeSamplesText = ""
        removeSamplesErrorMessage = null
    }

    fun dismissRemoveSamplesDialog() {
        showRemoveSamplesDialog = false
    }

    fun onRemoveSamplesTextChange(value: String) {
        removeSamplesText = value
    }

    fun dismissRemoveSamplesResult() {
        removeSamplesResultMessage = null
    }

    fun removeSamples() {
        val tableId = job.value?.metadataTableId ?: return
        val indices = parseSampleIndices(removeSamplesText)
        if (indices.isNullOrEmpty()) {
            removeSamplesErrorMessage = "Enter sample indices like 1-3, 5"
            return
        }
        viewModelScope.launch {
            isRemovingSamples = true
            removeSamplesErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.removeSamples(instanceId, tableId, indices).fold(
                onSuccess = { response ->
                    showRemoveSamplesDialog = false
                    removeSamplesResultMessage = "Removed ${response.removed.size} sample(s). New sample count: ${response.newSampleCount}."
                    reloadMetadata()
                },
                onFailure = { error -> removeSamplesErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isRemovingSamples = false
        }
    }

    private suspend fun reloadMetadata() {
        val tableId = job.value?.metadataTableId ?: return
        isLoadingMetadata = true
        metadataErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        jobRepository.fetchMetadataTable(instanceId, tableId).fold(
            onSuccess = { table ->
                metadataColumns = table.columns
                canEditMetadata = table.canEdit
                metadataTableSampleCount = table.sampleCount
            },
            onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        )
        isLoadingMetadata = false
        reloadSamplePools()
    }

    private suspend fun reloadSamplePools() {
        val tableId = job.value?.metadataTableId ?: return
        isLoadingSamplePools = true
        samplePoolsErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        jobRepository.listSamplePools(instanceId, tableId).fold(
            onSuccess = { samplePools = it },
            onFailure = { error -> samplePoolsErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        )
        isLoadingSamplePools = false
    }

    fun openAddPoolDialog() {
        editingPool = null
        poolName = ""
        poolDescription = ""
        poolIsReference = false
        pooledOnlySamplesText = ""
        pooledAndIndependentSamplesText = ""
        poolDialogErrorMessage = null
        showPoolDialog = true
    }

    fun openEditPoolDialog(pool: SamplePoolDto) {
        editingPool = pool
        poolName = pool.poolName
        poolDescription = pool.poolDescription.orEmpty()
        poolIsReference = pool.isReference
        pooledOnlySamplesText = formatSampleIndices(pool.pooledOnlySamples)
        pooledAndIndependentSamplesText = formatSampleIndices(pool.pooledAndIndependentSamples)
        poolDialogErrorMessage = null
        showPoolDialog = true
    }

    fun dismissPoolDialog() {
        showPoolDialog = false
    }

    fun onPoolNameChange(value: String) {
        poolName = value
    }

    fun onPoolDescriptionChange(value: String) {
        poolDescription = value
    }

    fun onPoolIsReferenceChange(value: Boolean) {
        poolIsReference = value
    }

    fun onPooledOnlySamplesTextChange(value: String) {
        pooledOnlySamplesText = value
    }

    fun onPooledAndIndependentSamplesTextChange(value: String) {
        pooledAndIndependentSamplesText = value
    }

    fun savePool() {
        val tableId = job.value?.metadataTableId ?: return
        val onlySamples = parseSampleIndices(pooledOnlySamplesText) ?: return
        val independentSamples = parseSampleIndices(pooledAndIndependentSamplesText) ?: return
        if (!canSavePool) return
        viewModelScope.launch {
            isSavingPool = true
            poolDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val existing = editingPool
            val result = if (existing != null) {
                jobRepository.updateSamplePool(
                    instanceId, existing.id, poolName.trim(), poolDescription.trim().ifBlank { null },
                    onlySamples, independentSamples, poolIsReference
                )
            } else {
                jobRepository.createSamplePool(
                    instanceId, tableId, poolName.trim(), poolDescription.trim().ifBlank { null },
                    onlySamples, independentSamples, poolIsReference
                )
            }
            isSavingPool = false
            result.fold(
                onSuccess = { showPoolDialog = false; reloadSamplePools() },
                onFailure = { error -> poolDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deletePool(pool: SamplePoolDto) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.deleteSamplePool(instanceId, pool.id).fold(
                onSuccess = { reloadSamplePools() },
                onFailure = { error -> samplePoolsErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openAddFieldDialog() {
        newFieldName = ""
        newFieldType = METADATA_COLUMN_TYPE_OPTIONS.first()
        newFieldValue = ""
        fieldDialogErrorMessage = null
        addFieldMode = AddFieldMode.MANUAL
        columnTemplates = emptyList()
        groupedColumnTemplates = emptyList()
        schemaPickerGroup = null
        isOfflineTemplateResults = false
        columnTemplateSearch = ""
        selectedColumnTemplateId = null
        newFieldSuggestions = emptyList()
        isLoadingNewFieldSuggestions = false
        showAddFieldDialog = true
    }

    fun dismissAddFieldDialog() {
        showAddFieldDialog = false
        columnTemplateSearchJob?.cancel()
        newFieldSuggestionJob?.cancel()
    }

    fun onNewFieldNameChange(value: String) {
        newFieldName = value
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
                explicitOntologyType = null,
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
            jobRepository.groupedColumnTemplates(instanceId, columnTemplateSearch).fold(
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
            val defaultSchema = ontologyPreferencesStore.effectiveSdrfSchema(activeContext.value).first()
            when (val choice = resolveColumnTemplateChoice(group, defaultSchema)) {
                is ColumnTemplateChoice.UseTemplate -> addFieldFromTemplate(choice.template)
                is ColumnTemplateChoice.UseSchema -> addFieldFromSchema(choice.columnName, choice.schema)
                is ColumnTemplateChoice.AskForSchema -> schemaPickerGroup = choice.group
            }
        }
    }

    fun dismissSchemaPicker() {
        schemaPickerGroup = null
    }

    fun chooseSchemaForGroup(schema: String) {
        val group = schemaPickerGroup ?: return
        schemaPickerGroup = null
        viewModelScope.launch { addFieldFromSchema(group.columnName, schema) }
    }

    private suspend fun addFieldFromSchema(columnName: String, schema: String) {
        val instanceId = activeContext.value.instanceIdOrNull()
        jobRepository.columnTemplateInSchema(instanceId, columnName, schema).fold(
            onSuccess = { template ->
                if (template == null) {
                    fieldDialogErrorMessage = "No template found for \"$columnName\" in schema \"$schema\"."
                } else {
                    addFieldFromTemplate(template)
                }
            },
            onFailure = { error ->
                fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        )
    }

    private suspend fun addFieldFromTemplate(template: MetadataColumnTemplateDto) {
        val tableId = job.value?.metadataTableId ?: return
        isSavingField = true
        fieldDialogErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        val result = jobRepository.addMetadataColumn(
            instanceId, tableId, template.columnName, template.columnType, template.defaultValue
        )
        isSavingField = false
        result.fold(
            onSuccess = { showAddFieldDialog = false },
            onFailure = { error ->
                fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        )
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

    var editFieldProjectHistory by mutableStateOf(ProjectColumnHistory())
        private set
    private var projectHistoryJob: Job? = null

    fun openEditFieldDialog(column: MetadataColumnDto) {
        projectHistoryJob?.cancel()
        editFieldProjectHistory = ProjectColumnHistory()
        val jobId = job.value?.serverId
        if (jobId != null && !column.readonly) {
            projectHistoryJob = viewModelScope.launch {
                editFieldProjectHistory = jobRepository.fetchProjectColumnHistory(
                    activeContext.value.instanceIdOrNull(), jobId, column.name
                )
            }
        }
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
        projectHistoryJob?.cancel()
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
