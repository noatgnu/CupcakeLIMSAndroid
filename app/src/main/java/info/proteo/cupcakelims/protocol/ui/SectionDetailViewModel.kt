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
import info.proteo.cupcakelims.navigation.SectionDetailRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ReagentDto
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.SectionWithSteps
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SectionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository
) : ViewModel() {

    val clientId: String = savedStateHandle.toRoute<SectionDetailRoute>().clientId

    var reagentStepClientId by mutableStateOf<String?>(null)
        private set
    var reagentName by mutableStateOf("")
        private set
    var reagentUnit by mutableStateOf("")
        private set
    var reagentQuantity by mutableStateOf("")
        private set
    var reagentSuggestions by mutableStateOf<List<ReagentDto>>(emptyList())
        private set
    var pickedReagentServerId by mutableStateOf<Long?>(null)
        private set
    var isSavingReagent by mutableStateOf(false)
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

    val canAttachReagent: Boolean
        get() = reagentName.isNotBlank() && reagentUnit.isNotBlank() && !isSavingReagent

    fun attachReagent() {
        val stepClientId = reagentStepClientId ?: return
        val name = reagentName.trim()
        if (!canAttachReagent) return
        viewModelScope.launch {
            isSavingReagent = true
            val result = protocolRepository.attachReagentToStep(
                instanceId = activeContext.value.instanceIdOrNull(),
                stepClientId = stepClientId,
                reagentServerId = pickedReagentServerId,
                reagentName = name,
                reagentUnit = reagentUnit.trim(),
                quantity = reagentQuantity.toDoubleOrNull() ?: 0.0,
                scalable = false,
                scalableFactor = 1.0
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
    var newStepMinutes by mutableStateOf("")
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
        newStepMinutes = ""
        showAddStepDialog = true
    }

    fun openEditStepDialog(step: ProtocolStepEntity) {
        editingStepClientId = step.clientId
        newStepDescription = TextFieldValue(step.stepDescription)
        newStepMinutes = step.stepDuration?.let { (it / 60).toString() } ?: ""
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

    fun onNewStepMinutesChange(value: String) {
        if (value.isEmpty() || value.all { it.isDigit() }) newStepMinutes = value
    }

    fun saveStep() {
        if (newStepDescription.text.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val minutes = newStepMinutes.toIntOrNull()
            val editingClientId = editingStepClientId
            val description = newStepDescription.text.trim()
            val result = if (editingClientId != null) {
                protocolRepository.updateStep(instanceId, editingClientId, description, minutes)
            } else {
                protocolRepository.createStep(instanceId, clientId, description, minutes)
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
