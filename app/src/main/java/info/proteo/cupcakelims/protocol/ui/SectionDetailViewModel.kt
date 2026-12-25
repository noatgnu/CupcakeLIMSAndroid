package info.proteo.cupcakelims.protocol.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.navigation.SectionDetailRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ReagentDto
import info.proteo.cupcakelims.protocol.data.SectionWithSteps
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.ui.components.DurationFieldValues
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SectionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository,
    private val backupReplayRepository: BackupReplayRepository
) : ViewModel() {

    suspend fun lookupMissingStepReagents(serverIds: List<Long>): List<DeletedResourceDto> =
        backupReplayRepository.lookupDeletedResources(serverIds.map { DeletedResourceQuery("step_reagent", it) })

    val clientId: String = savedStateHandle.toRoute<SectionDetailRoute>().clientId

    val allowsLocalReagentTokens: Boolean
        get() = instanceRepository.currentContext() is ActiveContext.Tutorial

    val showsReagentSyncStatus: Boolean
        get() = instanceRepository.currentContext() is ActiveContext.Instance

    var reagentStepClientId by mutableStateOf<String?>(null)
        private set
    var reagentName by mutableStateOf("")
        private set
    var reagentUnit by mutableStateOf("")
        private set
    var reagentQuantity by mutableStateOf("")
        private set
    var reagentScalable by mutableStateOf(false)
        private set
    var reagentScalableFactor by mutableStateOf("1")
        private set
    var reagentSuggestions by mutableStateOf<List<ReagentDto>>(emptyList())
        private set
    var pickedReagentServerId by mutableStateOf<Long?>(null)
        private set
    var isSavingReagent by mutableStateOf(false)
        private set
    var editingStepReagent by mutableStateOf<StepReagentEntity?>(null)
        private set
    var editReagentQuantity by mutableStateOf("")
        private set
    var editReagentScalable by mutableStateOf(false)
        private set
    var editReagentScalableFactor by mutableStateOf("1")
        private set
    var isUpdatingReagent by mutableStateOf(false)
        private set

    private var reagentSearchJob: Job? = null

    fun stepReagents(stepClientId: String): Flow<List<StepReagentEntity>> =
        activeContext.flatMapLatest { context ->
            protocolRepository.observeStepReagents(context.instanceIdOrNull(), stepClientId)
        }

    fun openAttachReagentDialog(stepClientId: String) {
        reagentStepClientId = stepClientId
        reagentName = ""
        reagentUnit = ""
        reagentQuantity = ""
        reagentScalable = false
        reagentScalableFactor = "1"
        pickedReagentServerId = null
        reagentSuggestions = emptyList()
    }

    fun dismissAttachReagentDialog() {
        reagentStepClientId = null
        reagentSearchJob?.cancel()
    }

    fun onReagentNameChange(value: String) {
        reagentName = value
        pickedReagentServerId = null
        reagentSearchJob?.cancel()
        if (value.length < 2) {
            reagentSuggestions = emptyList()
            return
        }
        reagentSearchJob = viewModelScope.launch {
            delay(300)
            reagentSuggestions = protocolRepository.searchReagents(
                activeContext.value.instanceIdOrNull(), value
            )
        }
    }

    fun pickReagentSuggestion(reagent: ReagentDto) {
        reagentName = reagent.name
        reagentUnit = reagent.unit
        pickedReagentServerId = reagent.id
        reagentSuggestions = emptyList()
    }

    fun onReagentUnitChange(value: String) {
        reagentUnit = value
    }

    fun onReagentQuantityChange(value: String) {
        reagentQuantity = value
    }

    fun onReagentScalableChange(value: Boolean) {
        reagentScalable = value
    }

    fun onReagentScalableFactorChange(value: String) {
        reagentScalableFactor = value
    }

    val canAttachReagent: Boolean
        get() = reagentName.isNotBlank() &&
            reagentUnit.isNotBlank() &&
            (!reagentScalable || (reagentScalableFactor.toDoubleOrNull()?.let { it > 0.0 } == true)) &&
            !isSavingReagent

    fun attachReagent() {
        val stepClientId = reagentStepClientId ?: return
        val name = reagentName.trim()
        if (!canAttachReagent) return
        viewModelScope.launch {
            isSavingReagent = true
            val factor = if (reagentScalable) (reagentScalableFactor.toDoubleOrNull() ?: 1.0) else 1.0
            val result = protocolRepository.attachReagentToStep(
                instanceId = activeContext.value.instanceIdOrNull(),
                stepClientId = stepClientId,
                reagentServerId = pickedReagentServerId,
                reagentName = name,
                reagentUnit = reagentUnit.trim(),
                quantity = reagentQuantity.toDoubleOrNull() ?: 0.0,
                scalable = reagentScalable,
                scalableFactor = factor
            )
            isSavingReagent = false
            result.fold(
                onSuccess = { dismissAttachReagentDialog() },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    fun openEditReagentDialog(reagent: StepReagentEntity) {
        editingStepReagent = reagent
        editReagentQuantity = formatNumberInput(reagent.quantity)
        editReagentScalable = reagent.scalable
        editReagentScalableFactor = formatNumberInput(reagent.scalableFactor)
    }

    fun dismissEditReagentDialog() {
        editingStepReagent = null
    }

    fun onEditReagentQuantityChange(value: String) {
        editReagentQuantity = value
    }

    fun onEditReagentScalableChange(value: Boolean) {
        editReagentScalable = value
    }

    fun onEditReagentScalableFactorChange(value: String) {
        editReagentScalableFactor = value
    }

    val canSaveEditedReagent: Boolean
        get() {
            val quantity = editReagentQuantity.toDoubleOrNull() ?: return false
            if (quantity <= 0.0) return false
            if (editReagentScalable) {
                val factor = editReagentScalableFactor.toDoubleOrNull() ?: return false
                if (factor <= 0.0) return false
            }
            return !isUpdatingReagent
        }

    fun saveEditedReagent() {
        val target = editingStepReagent ?: return
        val quantity = editReagentQuantity.toDoubleOrNull() ?: return
        val factor = if (editReagentScalable) (editReagentScalableFactor.toDoubleOrNull() ?: 1.0) else 1.0
        if (!canSaveEditedReagent) return
        viewModelScope.launch {
            isUpdatingReagent = true
            val result = protocolRepository.updateStepReagent(
                instanceId = activeContext.value.instanceIdOrNull(),
                clientId = target.clientId,
                quantity = quantity,
                scalable = editReagentScalable,
                scalableFactor = factor
            )
            isUpdatingReagent = false
            result.fold(
                onSuccess = { dismissEditReagentDialog() },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    private fun formatNumberInput(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    fun detachReagent(clientId: String) {
        viewModelScope.launch {
            protocolRepository.deleteStepReagent(activeContext.value.instanceIdOrNull(), clientId)
        }
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val sectionWithSteps: StateFlow<SectionWithSteps?> = activeContext
        .flatMapLatest { ctx -> protocolRepository.observeSectionWithSteps(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var showAddStepDialog by mutableStateOf(false)
        private set
    var newStepDescription by mutableStateOf(TextFieldValue(""))
        private set
    var newStepDuration by mutableStateOf(DurationFieldValues())
        private set
    var editingStepClientId by mutableStateOf<String?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun openAddStepDialog() {
        editingStepClientId = null
        newStepDescription = TextFieldValue("")
        newStepDuration = DurationFieldValues()
        showAddStepDialog = true
    }

    fun openEditStepDialog(step: ProtocolStepEntity) {
        editingStepClientId = step.clientId
        newStepDescription = TextFieldValue(step.stepDescription)
        newStepDuration = DurationFieldValues.fromTotalSeconds(step.stepDuration)
        showAddStepDialog = true
    }

    fun dismissAddStepDialog() {
        showAddStepDialog = false
    }

    fun onNewStepDescriptionChange(value: TextFieldValue) {
        newStepDescription = value
    }

    fun insertReagentToken(token: String) {
        val current = newStepDescription
        val range = current.selection
        val newText = current.text.replaceRange(range.min, range.max, token)
        val newCursor = range.min + token.length
        newStepDescription = TextFieldValue(newText, TextRange(newCursor))
    }

    fun onNewStepDurationChange(value: DurationFieldValues) {
        newStepDuration = value
    }

    fun saveStep() {
        if (newStepDescription.text.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val durationSeconds = newStepDuration.totalSeconds
            val editingClientId = editingStepClientId
            val description = newStepDescription.text.trim()
            val result = if (editingClientId != null) {
                protocolRepository.updateStep(instanceId, editingClientId, description, durationSeconds)
            } else {
                protocolRepository.createStep(instanceId, clientId, description, durationSeconds)
            }
            isSaving = false
            result.fold(
                onSuccess = { showAddStepDialog = false },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteStep(stepClientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            protocolRepository.deleteStep(instanceId, stepClientId).onFailure { error ->
                errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        }
    }
}
