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
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.labgroup.data.LabGroupPermissionFlags
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class LabGroupPermissionKind(val label: String, val tag: String) {
    View("View", "view"),
    Invite("Invite", "invite"),
    Manage("Manage", "manage"),
    ProcessJobs("Process Jobs", "processJobs")
}

private val noPermissions = LabGroupPermissionFlags(canView = false, canInvite = false, canManage = false, canProcessJobs = false)

fun LabGroupPermissionFlags.has(kind: LabGroupPermissionKind): Boolean = when (kind) {
    LabGroupPermissionKind.View -> canView
    LabGroupPermissionKind.Invite -> canInvite
    LabGroupPermissionKind.Manage -> canManage
    LabGroupPermissionKind.ProcessJobs -> canProcessJobs
}

fun LabGroupPermissionFlags.with(kind: LabGroupPermissionKind, value: Boolean): LabGroupPermissionFlags = when (kind) {
    LabGroupPermissionKind.View -> copy(canView = value)
    LabGroupPermissionKind.Invite -> copy(canInvite = value)
    LabGroupPermissionKind.Manage -> copy(canManage = value)
    LabGroupPermissionKind.ProcessJobs -> copy(canProcessJobs = value)
}

@HiltViewModel(assistedFactory = LabGroupPermissionsViewModel.Factory::class)
class LabGroupPermissionsViewModel @AssistedInject constructor(
    @Assisted val labGroupId: Long,
    private val instanceRepository: InstanceRepository,
    private val labGroupRepository: LabGroupRepository,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(labGroupId: Long): LabGroupPermissionsViewModel
    }

    var members by mutableStateOf<List<MemberDto>>(emptyList())
        private set
    var permissions by mutableStateOf<Map<Long, LabGroupPermissionFlags>>(emptyMap())
        private set
    var isLoading by mutableStateOf(true)
        private set
    var isStaff by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var errorTitle by mutableStateOf("")
        private set

    private val saveLock = Mutex()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    private fun message(error: Throwable): String? = (error as? ApiError)?.userFacingMessage ?: error.message

    private suspend fun load() {
        isLoading = true
        val instanceId = instanceId()
        isStaff = databaseProvider.databaseFor(instanceId).instanceMetadataDao().observe().first()?.isStaff == true
        val membersResult = viewModelScope.async { labGroupRepository.fetchMembers(instanceId, labGroupId) }
        val permissionsResult = viewModelScope.async { labGroupRepository.fetchPermissions(instanceId, labGroupId) }
        membersResult.await().fold(
            onSuccess = { members = it },
            onFailure = { errorTitle = "Couldn't load members"; errorMessage = message(it) }
        )
        permissionsResult.await().fold(
            onSuccess = { list ->
                permissions = list.associate {
                    it.user to LabGroupPermissionFlags(it.canView, it.canInvite, it.canManage, it.canProcessJobs)
                }
            },
            onFailure = { errorTitle = "Couldn't load permissions"; errorMessage = message(it) }
        )
        isLoading = false
    }

    fun canChange(kind: LabGroupPermissionKind): Boolean = kind != LabGroupPermissionKind.ProcessJobs || isStaff

    fun permissionFor(userId: Long): LabGroupPermissionFlags = permissions[userId] ?: noPermissions

    fun setPermission(userId: Long, kind: LabGroupPermissionKind, value: Boolean) {
        if (!canChange(kind)) return
        val previous = permissionFor(userId)
        permissions = permissions + (userId to previous.with(kind, value))
        viewModelScope.launch {
            saveLock.withLock {
                val desired = permissionFor(userId)
                labGroupRepository.setPermission(instanceId(), labGroupId, userId, desired).fold(
                    onSuccess = { saved ->
                        if (permissionFor(userId) == desired) {
                            permissions = permissions + (userId to LabGroupPermissionFlags(saved.canView, saved.canInvite, saved.canManage, saved.canProcessJobs))
                        }
                    },
                    onFailure = { error ->
                        permissions = permissions + (userId to permissionFor(userId).with(kind, !value))
                        errorTitle = "Couldn't update permission"
                        errorMessage = message(error)
                    }
                )
            }
        }
    }

    fun dismissError() {
        errorMessage = null
    }
}
