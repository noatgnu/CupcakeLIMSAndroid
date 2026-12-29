package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.access.data.AccessRepository
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.ColumnTemplateDraft
import info.proteo.cupcakelims.metadata.data.ColumnTemplateFilters
import info.proteo.cupcakelims.metadata.data.ColumnTemplateShareDto
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.TemplateManagementRepository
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
@HiltViewModel
class ColumnTemplatesViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: TemplateManagementRepository,
    private val accessRepository: AccessRepository,
    labGroupRepository: LabGroupRepository
) : ViewModel() {

    val labGroups: StateFlow<List<LabGroupEntity>> = instanceRepository.activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var groupedMode by mutableStateOf(false)
        private set
    var templates by mutableStateOf<List<MetadataColumnTemplateDto>>(emptyList())
        private set
    var filters by mutableStateOf(ColumnTemplateFilters())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var groupSearch by mutableStateOf("")
        private set
    var groupedResults by mutableStateOf<List<GroupedColumnTemplateDto>>(emptyList())
        private set
    var expandedGroup by mutableStateOf<String?>(null)
        private set
    var expandedVariants by mutableStateOf<List<MetadataColumnTemplateDto>>(emptyList())
        private set
    var isLoadingVariants by mutableStateOf(false)
        private set
    var editDraft by mutableStateOf<ColumnTemplateDraft?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var pendingDeletion by mutableStateOf<MetadataColumnTemplateDto?>(null)
        private set
    var sharingTemplate by mutableStateOf<MetadataColumnTemplateDto?>(null)
        private set
    var shares by mutableStateOf<List<ColumnTemplateShareDto>>(emptyList())
        private set
    var isLoadingShares by mutableStateOf(false)
        private set
    var userSearch by mutableStateOf("")
        private set
    var userResults by mutableStateOf<List<UserDto>>(emptyList())
        private set
    var errorTitle by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val visibleTemplates: List<MetadataColumnTemplateDto> get() = filters.apply(templates)

    private var groupSearchJob: Job? = null
    private var userSearchJob: Job? = null

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    private fun fail(title: String, error: Throwable) {
        errorTitle = title
        errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
    }

    fun dismissError() {
        errorMessage = null
    }

    fun reload() {
        viewModelScope.launch {
            isLoading = true
            repository.myColumnTemplates(instanceId()).fold(
                onSuccess = { templates = it },
                onFailure = { fail("Couldn't load templates", it) }
            )
            isLoading = false
        }
    }

    fun showGrouped(grouped: Boolean) {
        groupedMode = grouped
    }

    fun updateFilters(transform: (ColumnTemplateFilters) -> ColumnTemplateFilters) {
        filters = transform(filters)
    }

    fun onGroupSearchChange(value: String) {
        groupSearch = value
        groupSearchJob?.cancel()
        groupSearchJob = viewModelScope.launch {
            delay(300)
            if (value.trim().length < 3) {
                groupedResults = emptyList()
                return@launch
            }
            groupedResults = repository.groupedColumnTemplates(instanceId(), value.trim()).getOrDefault(emptyList())
        }
    }

    fun toggleGroup(group: GroupedColumnTemplateDto) {
        if (expandedGroup == group.columnName) {
            expandedGroup = null
            expandedVariants = emptyList()
            return
        }
        expandedGroup = group.columnName
        expandedVariants = emptyList()
        isLoadingVariants = true
        viewModelScope.launch {
            expandedVariants = repository.columnTemplateVariants(instanceId(), group).getOrDefault(emptyList())
            isLoadingVariants = false
        }
    }

    fun openNew() {
        editDraft = ColumnTemplateDraft()
    }

    fun openEdit(template: MetadataColumnTemplateDto) {
        editDraft = ColumnTemplateDraft.from(template)
    }

    fun updateDraft(transform: (ColumnTemplateDraft) -> ColumnTemplateDraft) {
        editDraft = editDraft?.let(transform)
    }

    fun dismissDraft() {
        editDraft = null
    }

    fun saveDraft() {
        val draft = editDraft ?: return
        if (!draft.canSave || isSaving) return
        isSaving = true
        viewModelScope.launch {
            repository.saveColumnTemplate(instanceId(), draft.id, draft.toRequest()).fold(
                onSuccess = { saved ->
                    editDraft = null
                    templates = if (templates.any { it.id == saved.id }) templates.map { if (it.id == saved.id) saved else it } else listOf(saved) + templates
                },
                onFailure = { fail("Couldn't save template", it) }
            )
            isSaving = false
        }
    }

    fun duplicate(template: MetadataColumnTemplateDto) {
        viewModelScope.launch {
            repository.saveColumnTemplate(instanceId(), null, ColumnTemplateDraft.duplicateRequest(template)).fold(
                onSuccess = { copy -> templates = listOf(copy) + templates },
                onFailure = { fail("Couldn't duplicate template", it) }
            )
        }
    }

    fun requestDelete(template: MetadataColumnTemplateDto) {
        pendingDeletion = template
    }

    fun cancelDelete() {
        pendingDeletion = null
    }

    fun confirmDelete() {
        val template = pendingDeletion ?: return
        pendingDeletion = null
        viewModelScope.launch {
            repository.deleteColumnTemplate(instanceId(), template.id).fold(
                onSuccess = {
                    templates = templates.filterNot { it.id == template.id }
                    expandedVariants = expandedVariants.filterNot { it.id == template.id }
                },
                onFailure = { fail("Couldn't delete template", it) }
            )
        }
    }

    fun openSharing(template: MetadataColumnTemplateDto) {
        sharingTemplate = template
        shares = emptyList()
        userSearch = ""
        userResults = emptyList()
        loadShares()
    }

    fun dismissSharing() {
        sharingTemplate = null
    }

    private fun loadShares() {
        val template = sharingTemplate ?: return
        viewModelScope.launch {
            isLoadingShares = true
            repository.columnTemplateShares(instanceId(), template.id).fold(
                onSuccess = { shares = it },
                onFailure = { fail("Couldn't load sharing", it) }
            )
            isLoadingShares = false
        }
    }

    fun onUserSearchChange(value: String) {
        userSearch = value
        userSearchJob?.cancel()
        userSearchJob = viewModelScope.launch {
            delay(300)
            userResults = if (value.isBlank()) emptyList() else runCatching { accessRepository.searchUsers(instanceId(), value.trim()) }.getOrDefault(emptyList())
        }
    }

    fun share(userId: Long, permissionLevel: String) {
        val template = sharingTemplate ?: return
        viewModelScope.launch {
            repository.shareColumnTemplate(instanceId(), template.id, userId, permissionLevel).fold(
                onSuccess = {
                    userSearch = ""
                    userResults = emptyList()
                    loadShares()
                },
                onFailure = { fail("Couldn't update sharing", it) }
            )
        }
    }

    fun unshare(userId: Long) {
        val template = sharingTemplate ?: return
        viewModelScope.launch {
            repository.unshareColumnTemplate(instanceId(), template.id, userId).fold(
                onSuccess = { loadShares() },
                onFailure = { fail("Couldn't update sharing", it) }
            )
        }
    }
}
