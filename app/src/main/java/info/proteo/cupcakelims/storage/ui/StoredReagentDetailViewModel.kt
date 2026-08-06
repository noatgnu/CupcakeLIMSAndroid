package info.proteo.cupcakelims.storage.ui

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
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.navigation.StoredReagentDetailRoute
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StoredReagentDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    instanceRepository: InstanceRepository,
    private val reagentRepository: ReagentRepository
) : ViewModel() {

    private val clientId: String = savedStateHandle.toRoute<StoredReagentDetailRoute>().clientId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val reagent: StateFlow<StoredReagentEntity?> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeStoredReagent(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val actions: StateFlow<List<ReagentActionEntity>> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeReagentActions(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
    var isSavingField by mutableStateOf(false)
        private set
    var fieldDialogErrorMessage by mutableStateOf<String?>(null)
        private set

    var editingColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var editFieldValue by mutableStateOf("")
        private set

    private var metadataRefreshed = false

    init {
        viewModelScope.launch {
            reagent.collect { entity ->
                val serverId = entity?.serverId
                if (serverId != null && entity.metadataTableId != null && !metadataRefreshed) {
                    metadataRefreshed = true
                    reloadMetadata(serverId)
                }
            }
        }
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
        fieldDialogErrorMessage = null
        showAddFieldDialog = true
    }

    fun dismissAddFieldDialog() {
        showAddFieldDialog = false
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

    fun saveNewField() {
        if (newFieldName.isBlank()) return
        val serverId = reagent.value?.serverId ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.addMetadataColumn(
                instanceId, serverId, newFieldName.trim(), newFieldType, newFieldValue.trim().ifBlank { null }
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
