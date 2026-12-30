package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.CreateTableFromTemplateRequest
import info.proteo.cupcakelims.metadata.data.MetadataTableBrowserRepository
import info.proteo.cupcakelims.metadata.data.MetadataTableListItemDto
import info.proteo.cupcakelims.metadata.data.MetadataTableSearchFilters
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataTableUpdateOutcome
import info.proteo.cupcakelims.metadata.data.UpdateMetadataTableRequest
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MetadataTableEditDraft(
    val table: MetadataTableListItemDto,
    val name: String,
    val description: String,
    val sampleCount: String,
    val labGroupId: Long?,
    val isPublished: Boolean,
    val isLocked: Boolean
) {
    val sampleCountValue: Int? get() = sampleCount.trim().toIntOrNull()?.takeIf { it >= 1 }
    val canSave: Boolean get() = name.isNotBlank() && sampleCountValue != null
}

data class CreateTableFromTemplateDraft(
    val templateId: Long? = null,
    val name: String = "",
    val description: String = "",
    val sampleCount: String = "1",
    val labGroupId: Long? = null
) {
    val sampleCountValue: Int? get() = sampleCount.trim().toIntOrNull()?.takeIf { it >= 1 }
    val canCreate: Boolean get() = templateId != null && name.isNotBlank() && sampleCountValue != null
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MetadataTablesBrowserViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: MetadataTableBrowserRepository,
    labGroupRepository: LabGroupRepository,
    databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {

    val pageSize = 25

    val labGroups: StateFlow<List<LabGroupEntity>> = instanceRepository.activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isStaff: StateFlow<Boolean> = instanceRepository.activeContext
        .flatMapLatest { ctx -> databaseProvider.databaseFor(ctx.instanceIdOrNull()).instanceMetadataDao().observe() }
        .map { it?.isStaff == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var filters by mutableStateOf(MetadataTableSearchFilters())
        private set
    var tables by mutableStateOf<List<MetadataTableListItemDto>>(emptyList())
        private set
    var totalCount by mutableStateOf(0)
        private set
    var offset by mutableStateOf(0)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorTitle by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var editDraft by mutableStateOf<MetadataTableEditDraft?>(null)
        private set
    var isSavingEdit by mutableStateOf(false)
        private set
    var sampleCountConfirmation by mutableStateOf<String?>(null)
        private set
    var pendingDeletion by mutableStateOf<MetadataTableListItemDto?>(null)
        private set

    private var loadJob: Job? = null

    private fun instanceId(): String? = instanceRepository.currentContext().instanceIdOrNull()

    private fun message(error: Throwable): String? = (error as? ApiError)?.userFacingMessage ?: error.message

    fun updateFilters(transform: (MetadataTableSearchFilters) -> MetadataTableSearchFilters) {
        filters = transform(filters)
    }

    fun applyFilters(transform: (MetadataTableSearchFilters) -> MetadataTableSearchFilters = { it }) {
        filters = transform(filters).let { if (!isStaff.value) it.copy(adminView = false) else it }
        offset = 0
        reload()
    }

    private var searchDebounce: Job? = null

    fun onSearchChange(value: String) {
        filters = filters.copy(search = value)
        searchDebounce?.cancel()
        searchDebounce = viewModelScope.launch {
            delay(300)
            offset = 0
            reload()
        }
    }

    fun nextPage() {
        if (offset + pageSize >= totalCount) return
        offset += pageSize
        reload()
    }

    fun previousPage() {
        if (offset == 0) return
        offset = maxOf(0, offset - pageSize)
        reload()
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            isLoading = true
            repository.search(instanceId(), filters, pageSize, offset).fold(
                onSuccess = { page ->
                    totalCount = page.count
                    tables = page.results
                },
                onFailure = { error ->
                    errorTitle = "Couldn't load tables"
                    errorMessage = message(error)
                }
            )
            isLoading = false
        }
    }

    fun dismissError() {
        errorMessage = null
    }

    var createDraft by mutableStateOf<CreateTableFromTemplateDraft?>(null)
        private set
    var availableTemplates by mutableStateOf<List<MetadataTableTemplateDto>>(emptyList())
        private set
    var isCreatingTable by mutableStateOf(false)
        private set
    var createdTableId by mutableStateOf<Long?>(null)
        private set

    fun startCreateFromTemplate() {
        createDraft = CreateTableFromTemplateDraft()
        viewModelScope.launch {
            repository.visibleTableTemplates(instanceId()).fold(
                onSuccess = { availableTemplates = it },
                onFailure = { error ->
                    errorTitle = "Couldn't load templates"
                    errorMessage = message(error)
                }
            )
        }
    }

    fun updateCreateDraft(transform: (CreateTableFromTemplateDraft) -> CreateTableFromTemplateDraft) {
        createDraft = createDraft?.let(transform)
    }

    fun cancelCreateFromTemplate() {
        createDraft = null
    }

    fun createFromTemplate() {
        val draft = createDraft?.takeIf { it.canCreate } ?: return
        val templateId = draft.templateId ?: return
        val sampleCount = draft.sampleCountValue ?: return
        isCreatingTable = true
        viewModelScope.launch {
            repository.createTableFromTemplate(
                instanceId(),
                CreateTableFromTemplateRequest(
                    name = draft.name.trim(),
                    templateId = templateId,
                    description = draft.description.trim().ifEmpty { null },
                    sampleCount = sampleCount,
                    labGroupId = draft.labGroupId
                )
            ).fold(
                onSuccess = { table ->
                    createDraft = null
                    createdTableId = table.id
                    reload()
                },
                onFailure = { error ->
                    errorTitle = "Couldn't create table"
                    errorMessage = message(error)
                }
            )
            isCreatingTable = false
        }
    }

    fun consumeCreatedTable() {
        createdTableId = null
    }

    fun startEditing(table: MetadataTableListItemDto) {
        editDraft = MetadataTableEditDraft(
            table = table,
            name = table.name.orEmpty(),
            description = table.description.orEmpty(),
            sampleCount = table.sampleCount.toString(),
            labGroupId = table.labGroup,
            isPublished = table.isPublished,
            isLocked = table.isLocked
        )
    }

    fun updateDraft(transform: (MetadataTableEditDraft) -> MetadataTableEditDraft) {
        editDraft = editDraft?.let(transform)
    }

    fun cancelEditing() {
        editDraft = null
        sampleCountConfirmation = null
    }

    fun saveEdit(confirmed: Boolean = false) {
        val draft = editDraft ?: return
        val sampleCount = draft.sampleCountValue ?: return
        if (isSavingEdit) return
        isSavingEdit = true
        sampleCountConfirmation = null
        viewModelScope.launch {
            val request = UpdateMetadataTableRequest(
                name = draft.name.trim(),
                description = draft.description.trim().ifEmpty { null },
                sampleCount = sampleCount,
                sampleCountConfirmed = if (confirmed) true else null,
                labGroup = draft.labGroupId,
                isPublished = draft.isPublished,
                isLocked = draft.isLocked
            )
            repository.update(instanceId(), draft.table.id, request).fold(
                onSuccess = { outcome ->
                    when (outcome) {
                        MetadataTableUpdateOutcome.Saved -> {
                            editDraft = null
                            reload()
                        }
                        is MetadataTableUpdateOutcome.NeedsSampleCountConfirmation -> sampleCountConfirmation = outcome.message
                    }
                },
                onFailure = { error ->
                    errorTitle = "Couldn't save table"
                    errorMessage = message(error)
                }
            )
            isSavingEdit = false
        }
    }

    fun dismissSampleCountConfirmation() {
        sampleCountConfirmation = null
    }

    fun requestDelete(table: MetadataTableListItemDto) {
        pendingDeletion = table
    }

    fun dismissDelete() {
        pendingDeletion = null
    }

    fun confirmDelete() {
        val table = pendingDeletion ?: return
        pendingDeletion = null
        viewModelScope.launch {
            repository.delete(instanceId(), table.id).fold(
                onSuccess = {
                    if (tables.size == 1 && offset > 0) offset = maxOf(0, offset - pageSize)
                    reload()
                },
                onFailure = { error ->
                    errorTitle = "Couldn't delete table"
                    errorMessage = message(error)
                }
            )
        }
    }
}
