package info.proteo.cupcakelims.labgroup.ui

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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.navigation.CreateLabGroupRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CreateLabGroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    private val editingServerId: Long? = savedStateHandle.toRoute<CreateLabGroupRoute>().editingServerId
    val isEditing: Boolean get() = editingServerId != null

    var name by mutableStateOf("")
        private set
    var description by mutableStateOf("")
        private set
    var allowMemberInvites by mutableStateOf(true)
        private set
    var allowProcessJobs by mutableStateOf(false)
        private set
    var isLoaded by mutableStateOf(editingServerId == null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSave: Boolean get() = name.isNotBlank()

    init {
        val id = editingServerId
        if (id != null) {
            viewModelScope.launch {
                val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
                labGroupRepository.getLabGroup(instanceId, id)?.let { entity ->
                    name = entity.name
                    description = entity.description.orEmpty()
                    allowMemberInvites = entity.allowMemberInvites
                    allowProcessJobs = entity.allowProcessJobs
                }
                isLoaded = true
            }
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onDescriptionChange(value: String) {
        description = value
    }

    fun onAllowMemberInvitesChange(value: Boolean) {
        allowMemberInvites = value
    }

    fun onAllowProcessJobsChange(value: Boolean) {
        allowProcessJobs = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val id = editingServerId
            val result = if (id != null) {
                labGroupRepository.updateLabGroup(
                    instanceId, id, name.trim(), description.trim().ifBlank { null }, allowMemberInvites, allowProcessJobs
                )
            } else {
                labGroupRepository.createLabGroup(
                    instanceId, name.trim(), description.trim().ifBlank { null }, allowMemberInvites, allowProcessJobs
                )
            }
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
