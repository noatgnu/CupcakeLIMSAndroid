package info.proteo.cupcakelims.metadata.ui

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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnSettingsDraft
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.NewTemplateColumnDraft
import info.proteo.cupcakelims.metadata.data.TableTemplateDetailsDraft
import info.proteo.cupcakelims.metadata.data.TemplateManagementRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = TableTemplateEditorViewModel.Factory::class)
class TableTemplateEditorViewModel @AssistedInject constructor(
    @Assisted val templateId: Long,
    private val instanceRepository: InstanceRepository,
    private val repository: TemplateManagementRepository,
    labGroupRepository: LabGroupRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(templateId: Long): TableTemplateEditorViewModel
    }

    val labGroups: StateFlow<List<LabGroupEntity>> = instanceRepository.activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var template by mutableStateOf<MetadataTableTemplateDto?>(null)
        private set
    var columns by mutableStateOf<List<MetadataColumnDto>>(emptyList())
        private set
    var details by mutableStateOf<TableTemplateDetailsDraft?>(null)
        private set
    var isLoading by mutableStateOf(true)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var isSelecting by mutableStateOf(false)
        private set
    var selectedColumnIds by mutableStateOf<Set<Long>>(emptySet())
        private set
    var columnSearch by mutableStateOf("")
        private set
    var newColumn by mutableStateOf<NewTemplateColumnDraft?>(null)
        private set
    var columnSettings by mutableStateOf<MetadataColumnSettingsDraft?>(null)
        private set
    var errorTitle by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    val visibleColumns: List<MetadataColumnDto>
        get() = columnSearch.trim().let { query ->
            if (query.isEmpty()) columns else columns.filter { (it.displayName ?: it.name).contains(query, true) }
        }

    val hasUnsavedDetails: Boolean
        get() = template?.let { details != TableTemplateDetailsDraft.from(it) } == true

    init {
        viewModelScope.launch { reload(resetDetails = true) }
    }

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    private fun fail(title: String, error: Throwable) {
        errorTitle = title
        errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
    }

    private suspend fun reload(resetDetails: Boolean = false) {
        repository.tableTemplate(instanceId(), templateId).fold(
            onSuccess = { loaded ->
                template = loaded
                columns = loaded.userColumns.orEmpty().sortedBy { it.columnPosition }
                if (resetDetails || details == null) details = TableTemplateDetailsDraft.from(loaded)
            },
            onFailure = { fail("Couldn't load template", it) }
        )
        isLoading = false
    }

    private fun work(title: String, block: suspend (String?) -> Result<*>, onSuccess: suspend () -> Unit = { reload() }) {
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            block(instanceId()).fold(
                onSuccess = { onSuccess() },
                onFailure = { fail(title, it); reload() }
            )
            isBusy = false
        }
    }

    fun dismissError() {
        errorMessage = null
    }

    fun dismissNotice() {
        notice = null
    }

    fun updateDetails(transform: (TableTemplateDetailsDraft) -> TableTemplateDetailsDraft) {
        details = details?.let(transform)
    }

    fun saveDetails() {
        val draft = details ?: return
        if (!draft.canSave) return
        work("Couldn't save template", { id -> repository.updateTableTemplate(id, templateId, draft.toRequest()) }) {
            reload(resetDetails = true)
        }
    }

    fun onColumnSearchChange(value: String) {
        columnSearch = value
    }

    fun toggleSelecting() {
        isSelecting = !isSelecting
        selectedColumnIds = emptySet()
    }

    fun toggleSelected(column: MetadataColumnDto) {
        selectedColumnIds = if (column.id in selectedColumnIds) selectedColumnIds - column.id else selectedColumnIds + column.id
    }

    fun moveColumn(column: MetadataColumnDto, delta: Int) {
        val index = columns.indexOfFirst { it.id == column.id }
        val target = index + delta
        if (index < 0 || target !in columns.indices) return
        columns = columns.toMutableList().also { it.add(target, it.removeAt(index)) }
        work("Couldn't move column", { id -> repository.reorderTemplateColumn(id, templateId, column.id, target) })
    }

    fun removeColumn(column: MetadataColumnDto) {
        work("Couldn't delete column", { id -> repository.removeTemplateColumn(id, templateId, column.id) })
    }

    fun duplicateColumn(column: MetadataColumnDto) {
        work("Couldn't duplicate column", { id -> repository.duplicateTemplateColumn(id, templateId, column) })
    }

    fun bulkSetStaffOnly(staffOnly: Boolean) {
        val ids = selectedColumnIds.toList().takeIf { it.isNotEmpty() } ?: return
        work("Couldn't update columns", { id -> repository.bulkUpdateTemplateStaffOnly(id, templateId, ids, staffOnly) }) {
            selectedColumnIds = emptySet()
            reload()
        }
    }

    fun bulkDelete() {
        val ids = selectedColumnIds.toList().takeIf { it.isNotEmpty() } ?: return
        work("Couldn't delete columns", { id -> repository.bulkDeleteTemplateColumns(id, templateId, ids) }) {
            selectedColumnIds = emptySet()
            reload()
        }
    }

    fun refreshColumns() {
        viewModelScope.launch { reload() }
    }

    fun syncFromSchemas() {
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            repository.syncTemplateFromSchemas(instanceId(), templateId).fold(
                onSuccess = { result ->
                    notice = "Added ${result.added}, updated ${result.updated}, removed ${result.removed}."
                    reload()
                },
                onFailure = { fail("Couldn't sync from schemas", it) }
            )
            isBusy = false
        }
    }

    fun openNewColumn() {
        newColumn = NewTemplateColumnDraft()
    }

    fun updateNewColumn(transform: (NewTemplateColumnDraft) -> NewTemplateColumnDraft) {
        newColumn = newColumn?.let(transform)
    }

    fun dismissNewColumn() {
        newColumn = null
    }

    fun addColumn() {
        val draft = newColumn ?: return
        if (!draft.canAdd) return
        work("Couldn't add column", { id -> repository.addTemplateColumn(id, templateId, draft.toRequest(), draft.autoReorder) }) {
            newColumn = null
            reload()
        }
    }

    fun openColumnSettings(column: MetadataColumnDto) {
        columnSettings = MetadataColumnSettingsDraft.from(column)
    }

    fun updateColumnSettings(transform: (MetadataColumnSettingsDraft) -> MetadataColumnSettingsDraft) {
        columnSettings = columnSettings?.let(transform)
    }

    fun dismissColumnSettings() {
        columnSettings = null
    }

    fun saveColumnSettings() {
        val draft = columnSettings ?: return
        if (!draft.canSave) return
        work("Couldn't save column", { id -> repository.updateColumnSettings(id, draft.columnId, draft.toRequest()) }) {
            columnSettings = null
            reload()
        }
    }
}
