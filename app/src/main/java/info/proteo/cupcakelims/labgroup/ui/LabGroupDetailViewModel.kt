package info.proteo.cupcakelims.labgroup.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.access.data.AccessRepository
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupInvitationDto
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = LabGroupDetailViewModel.Factory::class)
class LabGroupDetailViewModel @AssistedInject constructor(
    @Assisted val serverId: Long,
    instanceRepository: InstanceRepository,
    private val labGroupRepository: LabGroupRepository,
    private val accessRepository: AccessRepository,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(serverId: Long): LabGroupDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val labGroup: StateFlow<LabGroupEntity?> = activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroup(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val metadata: StateFlow<InstanceMetadataEntity?> = activeContext
        .flatMapLatest { ctx -> databaseProvider.databaseFor(ctx.instanceIdOrNull()).instanceMetadataDao().observe() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isStaff: StateFlow<Boolean> = metadata
        .map { it?.isStaff == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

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

    var pendingInvitations by mutableStateOf<List<LabGroupInvitationDto>>(emptyList())
        private set
    var invitationPendingCancel by mutableStateOf<LabGroupInvitationDto?>(null)
        private set
    var isCancellingInvitation by mutableStateOf(false)
        private set
    private var invitationsRequested = false

    var memberPendingRemoval by mutableStateOf<MemberDto?>(null)
        private set
    var isRemovingMember by mutableStateOf(false)
        private set

    var showLeaveConfirm by mutableStateOf(false)
        private set
    var isLeaving by mutableStateOf(false)
        private set

    var addMemberSearchText by mutableStateOf("")
        private set
    var addMemberSearchResults by mutableStateOf<List<UserDto>>(emptyList())
        private set
    var isSearchingUsersToAdd by mutableStateOf(false)
        private set
    var isAddingMember by mutableStateOf(false)
        private set
    var addMemberErrorMessage by mutableStateOf<String?>(null)
        private set
    private var addMemberSearchJob: Job? = null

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
                onSuccess = {
                    showInviteDialog = false
                    if (invitationsRequested) reloadPendingInvitations()
                },
                onFailure = { error -> inviteError = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun loadPendingInvitations() {
        if (invitationsRequested) return
        invitationsRequested = true
        reloadPendingInvitations()
    }

    private fun reloadPendingInvitations() {
        viewModelScope.launch {
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            labGroupRepository.fetchPendingGroupInvitations(instanceId, serverId).fold(
                onSuccess = { pendingInvitations = it.filter { invitation -> invitation.status == "pending" } },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestCancelInvitation(invitation: LabGroupInvitationDto) {
        invitationPendingCancel = invitation
    }

    fun dismissCancelInvitation() {
        invitationPendingCancel = null
    }

    fun confirmCancelInvitation() {
        val invitation = invitationPendingCancel ?: return
        viewModelScope.launch {
            isCancellingInvitation = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = labGroupRepository.cancelInvitation(instanceId, invitation.id)
            isCancellingInvitation = false
            invitationPendingCancel = null
            result.fold(
                onSuccess = { pendingInvitations = pendingInvitations.filterNot { it.id == invitation.id } },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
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

    fun onAddMemberSearchTextChange(value: String) {
        addMemberSearchText = value
        addMemberSearchJob?.cancel()
        if (value.isBlank()) {
            addMemberSearchResults = emptyList()
            return
        }
        addMemberSearchJob = viewModelScope.launch {
            delay(300)
            isSearchingUsersToAdd = true
            val instanceId = activeContext.value.instanceIdOrNull()
            addMemberSearchResults = accessRepository.searchUsers(instanceId, value)
            isSearchingUsersToAdd = false
        }
    }

    fun addMember(user: UserDto) {
        viewModelScope.launch {
            isAddingMember = true
            addMemberErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = labGroupRepository.addMember(instanceId, serverId, user.id)
            isAddingMember = false
            result.fold(
                onSuccess = {
                    addMemberSearchText = ""
                    addMemberSearchResults = emptyList()
                    reloadMembers()
                },
                onFailure = { error -> addMemberErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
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
