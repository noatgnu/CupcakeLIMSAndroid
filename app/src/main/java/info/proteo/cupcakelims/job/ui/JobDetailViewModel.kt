package info.proteo.cupcakelims.job.ui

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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.instrument.data.BookingAccess
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentBookingPermissions
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobAutocompleteFields
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.job.data.JobBookingRepository
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachmentState
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocument
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocumentStore
import info.proteo.cupcakelims.metadata.data.MetadataTableSummary
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.computeMetadataTableSummary
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
    localSdrfDocumentStore: LocalSdrfDocumentStore,
    private val jobBookingRepository: JobBookingRepository,
    instrumentRepository: InstrumentRepository,
    private val bookingPermissions: InstrumentBookingPermissions,
    private val backupReplayRepository: BackupReplayRepository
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

    val pendingLocalSdrf: StateFlow<LocalSdrfDocument?> = localSdrfDocumentStore.documents
        .map { docs ->
            docs.firstOrNull { doc ->
                val state = doc.attachmentState
                state is LocalSdrfAttachmentState.WaitingToAttach && state.jobClientId == clientId
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), localSdrfDocumentStore.pendingDocumentForJob(clientId))

    val availableProjects = activeContext
        .flatMapLatest { projectRepository.observeAvailableProjects(it.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val linkedProjectState: StateFlow<Pair<Boolean, ProjectEntity?>> = combine(
        activeContext.flatMapLatest { jobRepository.observeJob(it.instanceIdOrNull(), clientId) },
        activeContext.flatMapLatest { projectRepository.observeProjects(it.instanceIdOrNull()) }
    ) { current, projects ->
        val linked = current?.projectClientId?.let { id -> projects.firstOrNull { it.clientId == id } }
            ?: current?.projectId?.let { id -> projects.firstOrNull { it.serverId == id } }
        val hasLink = current?.projectClientId != null || current?.projectId != null
        val missing = hasLink && (linked == null || linked.missingSince != null)
        missing to linked
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false to null)

    val isProjectMissing: StateFlow<Boolean> = linkedProjectState
        .map { it.first }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val missingProjectName: StateFlow<String?> = linkedProjectState
        .map { (missing, project) -> if (missing) project?.projectName else null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val metadataSummary: StateFlow<MetadataTableSummary?> = combine(activeContext, job) { ctx, current ->
        ctx.instanceIdOrNull() to current
    }.flatMapLatest { (instanceId, current) ->
        val tableId = current?.metadataTableId
        if (tableId == null) {
            flowOf(null)
        } else {
            jobRepository.observeMetadataTable(instanceId, tableId).map { table ->
                val name = table?.name?.takeIf { it.isNotBlank() }
                    ?: current.metadataTableName?.takeIf { it.isNotBlank() }
                    ?: "Metadata Table"
                computeMetadataTableSummary(
                    tableName = name,
                    sampleCount = table?.sampleCount ?: 0,
                    columns = table?.columns.orEmpty()
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    var showJobDetailsDialog by mutableStateOf(false)
        private set
    var jobDetailsDraft by mutableStateOf(JobDetailsDraft())
        private set
    var jobDetailsOriginal by mutableStateOf<JobDetailsDraft?>(null)
        private set
    var jobDetailsCanEdit by mutableStateOf(false)
        private set
    var isLoadingJobDetails by mutableStateOf(false)
        private set
    var isSavingJobDetails by mutableStateOf(false)
        private set
    var jobDetailsErrorMessage by mutableStateOf<String?>(null)
        private set
    var jobAutocomplete by mutableStateOf(JobAutocompleteFields())
        private set

    val canSaveJobDetails: Boolean
        get() = jobDetailsCanEdit && !isSavingJobDetails && jobDetailsDraft.toUpdate() != null &&
            jobDetailsDraft.toUpdate() != jobDetailsOriginal?.toUpdate()

    fun openJobDetails() {
        showJobDetailsDialog = true
        jobDetailsErrorMessage = null
        jobDetailsOriginal = null
        jobDetailsCanEdit = false
        isLoadingJobDetails = true
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            jobRepository.jobDetails(instanceId, clientId).fold(
                onSuccess = { details ->
                    val draft = JobDetailsDraft.from(details)
                    jobDetailsDraft = draft
                    jobDetailsOriginal = draft
                    jobDetailsCanEdit = details.canEdit
                    if (details.canEdit) {
                        jobRepository.jobAutocompleteFields(instanceId).onSuccess { jobAutocomplete = it }
                    }
                },
                onFailure = { error -> jobDetailsErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoadingJobDetails = false
        }
    }

    fun updateJobDetailsDraft(draft: JobDetailsDraft) {
        jobDetailsDraft = draft
    }

    fun closeJobDetails() {
        showJobDetailsDialog = false
    }

    fun saveJobDetails() {
        val update = jobDetailsDraft.toUpdate() ?: return
        viewModelScope.launch {
            isSavingJobDetails = true
            jobDetailsErrorMessage = null
            jobRepository.updateJobDetails(activeContext.value.instanceIdOrNull(), clientId, update).fold(
                onSuccess = { showJobDetailsDialog = false },
                onFailure = { error -> jobDetailsErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isSavingJobDetails = false
        }
    }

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

    private var refreshedTableId: Long? = null
    private var refreshedBookingsJobServerId: Long? = null

    private val instruments: StateFlow<List<InstrumentEntity>> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeInstruments(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val jobInstrument: StateFlow<InstrumentEntity?> = combine(job, instruments) { current, all ->
        current?.instrumentServerId?.let { id -> all.firstOrNull { it.serverId == id } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bookingRows: StateFlow<List<JobBookingRow>> = activeContext
        .flatMapLatest { ctx ->
            val instanceId = ctx.instanceIdOrNull()
            combine(
                jobBookingRepository.observeBookings(instanceId, clientId),
                instrumentRepository.observeSyncedBookings(instanceId),
                instruments
            ) { bookings, usages, all ->
                val usagesByServerId = usages.associateBy { it.serverId }
                val instrumentsByServerId = all.associateBy { it.serverId }
                bookings.map { booking ->
                    val usage = booking.instrumentUsageServerId?.let(usagesByServerId::get)
                    JobBookingRow(booking, usage, usage?.let { instrumentsByServerId[it.instrumentServerId] })
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    var showBookingDialog by mutableStateOf(false)
        private set
    var isSavingBooking by mutableStateOf(false)
        private set
    var bookingErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openBookingDialog() {
        bookingErrorMessage = null
        refreshBookingAccess()
        showBookingDialog = true
    }

    fun dismissBookingDialog() {
        showBookingDialog = false
    }

    fun clearBookingError() {
        bookingErrorMessage = null
    }

    fun saveBooking(instrumentServerId: Long, instrumentName: String, timeStarted: String, timeEnded: String?, description: String) {
        if (isSavingBooking) return
        isSavingBooking = true
        bookingErrorMessage = null
        viewModelScope.launch {
            val result = jobBookingRepository.book(
                activeContext.value.instanceIdOrNull(), clientId, instrumentServerId, instrumentName, timeStarted, timeEnded, description
            )
            isSavingBooking = false
            result.fold(
                onSuccess = { showBookingDialog = false },
                onFailure = { error -> bookingErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    suspend fun lookupInstrumentDeletion(instrumentServerId: Long): List<DeletedResourceDto> =
        backupReplayRepository.lookupDeletedResources(listOf(DeletedResourceQuery("instrument", instrumentServerId)))

    init {
        viewModelScope.launch {
            job.collect { current ->
                if (current != null && !fundingSeeded) {
                    funder = current.funder.orEmpty()
                    costCenter = current.costCenter.orEmpty()
                    fundingSeeded = true
                }
                val jobServerId = current?.serverId
                if (jobServerId != null && jobServerId != refreshedBookingsJobServerId) {
                    refreshedBookingsJobServerId = jobServerId
                    launch { jobBookingRepository.refresh(activeContext.value.instanceIdOrNull(), clientId) }
                }
                val tableId = current?.metadataTableId
                if (tableId != null && tableId != refreshedTableId) {
                    refreshedTableId = tableId
                    jobRepository.fetchMetadataTable(activeContext.value.instanceIdOrNull(), tableId)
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

data class JobBookingRow(
    val booking: JobBookingEntity,
    val usage: BookingEntity?,
    val instrument: InstrumentEntity?
)

