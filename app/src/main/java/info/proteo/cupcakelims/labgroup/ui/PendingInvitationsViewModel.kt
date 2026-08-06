package info.proteo.cupcakelims.labgroup.ui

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
import info.proteo.cupcakelims.labgroup.data.LabGroupInvitationDto
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PendingInvitationsViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    var invitations by mutableStateOf<List<LabGroupInvitationDto>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var respondingToId by mutableStateOf<Long?>(null)
        private set

    init {
        reload()
    }

    private suspend fun currentInstanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    private fun reload() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = currentInstanceId()
            labGroupRepository.fetchMyPendingInvitations(instanceId).fold(
                onSuccess = { invitations = it },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }

    fun accept(invitationId: Long) {
        viewModelScope.launch {
            respondingToId = invitationId
            val instanceId = currentInstanceId()
            val result = labGroupRepository.acceptInvitation(instanceId, invitationId)
            respondingToId = null
            result.fold(
                onSuccess = { reload() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun reject(invitationId: Long) {
        viewModelScope.launch {
            respondingToId = invitationId
            val instanceId = currentInstanceId()
            val result = labGroupRepository.rejectInvitation(instanceId, invitationId)
            respondingToId = null
            result.fold(
                onSuccess = { reload() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
