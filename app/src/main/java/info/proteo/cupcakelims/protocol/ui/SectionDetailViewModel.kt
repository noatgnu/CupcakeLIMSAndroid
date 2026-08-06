package info.proteo.cupcakelims.protocol.ui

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
import info.proteo.cupcakelims.navigation.SectionDetailRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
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

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val sectionWithSteps: StateFlow<SectionWithSteps?> = activeContext
        .flatMapLatest { ctx -> protocolRepository.observeSectionWithSteps(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var showAddStepDialog by mutableStateOf(false)
        private set
    var newStepDescription by mutableStateOf("")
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
        newStepDescription = ""
        newStepMinutes = ""
        showAddStepDialog = true
    }

    fun openEditStepDialog(step: ProtocolStepEntity) {
        editingStepClientId = step.clientId
        newStepDescription = step.stepDescription
        newStepMinutes = step.stepDuration?.let { (it / 60).toString() } ?: ""
        showAddStepDialog = true
    }

    fun dismissAddStepDialog() {
        showAddStepDialog = false
    }

    fun onNewStepDescriptionChange(value: String) {
        newStepDescription = value
    }

    fun onNewStepMinutesChange(value: String) {
        if (value.isEmpty() || value.all { it.isDigit() }) newStepMinutes = value
    }

    fun saveStep() {
        if (newStepDescription.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val minutes = newStepMinutes.toIntOrNull()
            val editingClientId = editingStepClientId
            val result = if (editingClientId != null) {
                protocolRepository.updateStep(instanceId, editingClientId, newStepDescription.trim(), minutes)
            } else {
                protocolRepository.createStep(instanceId, clientId, newStepDescription.trim(), minutes)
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
