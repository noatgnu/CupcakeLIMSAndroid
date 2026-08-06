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
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import info.proteo.cupcakelims.navigation.LabGroupDetailRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LabGroupDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    instanceRepository: InstanceRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    val serverId: Long = savedStateHandle.toRoute<LabGroupDetailRoute>().serverId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val labGroup: StateFlow<LabGroupEntity?> = activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroup(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var members by mutableStateOf<List<MemberDto>>(emptyList())
        private set
    var isLoadingMembers by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var showInviteDialog by mutableStateOf(false)
        private set
    var inviteEmail by mutableStateOf("")
        private set
    var inviteMessage by mutableStateOf("")
        private set
    var isInviting by mutableStateOf(false)
        private set
    var inviteError by mutableStateOf<String?>(null)
        private set

    val canSaveInvite: Boolean
        get() = inviteEmail.isNotBlank()

    var memberPendingRemoval by mutableStateOf<MemberDto?>(null)
        private set
    var isRemovingMember by mutableStateOf(false)
        private set

    var showLeaveConfirm by mutableStateOf(false)
        private set
    var isLeaving by mutableStateOf(false)
        private set

    init {
        reloadMembers()
    }

    private fun reloadMembers() {
        viewModelScope.launch {
            isLoadingMembers = true
            errorMessage = null
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            labGroupRepository.fetchMembers(instanceId, serverId).fold(
                onSuccess = { members = it },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoadingMembers = false
        }
    }

    fun openInviteDialog() {
        inviteEmail = ""
        inviteMessage = ""
        inviteError = null
        showInviteDialog = true
    }

    fun dismissInviteDialog() {
        showInviteDialog = false
    }

    fun onInviteEmailChange(value: String) {
        inviteEmail = value
    }

    fun onInviteMessageChange(value: String) {
        inviteMessage = value
    }

    fun sendInvite() {
        if (!canSaveInvite) return
        viewModelScope.launch {
            isInviting = true
            inviteError = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = labGroupRepository.inviteUser(
                instanceId, serverId, inviteEmail.trim(), inviteMessage.trim().ifBlank { null }
            )
            isInviting = false
            result.fold(
                onSuccess = { showInviteDialog = false },
                onFailure = { error -> inviteError = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestRemoveMember(member: MemberDto) {
        memberPendingRemoval = member
    }

    fun dismissRemoveMember() {
        memberPendingRemoval = null
    }

    fun confirmRemoveMember() {
        val member = memberPendingRemoval ?: return
        viewModelScope.launch {
            isRemovingMember = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = labGroupRepository.removeMember(instanceId, serverId, member.id)
            isRemovingMember = false
            memberPendingRemoval = null
            result.fold(
                onSuccess = { reloadMembers() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestLeaveGroup() {
        showLeaveConfirm = true
    }

    fun dismissLeaveConfirm() {
        showLeaveConfirm = false
    }

    fun leaveGroup(onLeft: () -> Unit) {
        viewModelScope.launch {
            isLeaving = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = labGroupRepository.leaveGroup(instanceId, serverId)
            isLeaving = false
            showLeaveConfirm = false
            result.fold(
                onSuccess = { onLeft() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
