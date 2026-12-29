package info.proteo.cupcakelims.labgroup.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LabGroupRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private fun labGroupDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).labGroupDao()

    fun observeLabGroups(instanceId: String?): Flow<List<LabGroupEntity>> = labGroupDao(instanceId).observeAll()

    fun observeLabGroup(instanceId: String?, serverId: Long): Flow<LabGroupEntity?> =
        labGroupDao(instanceId).observeByServerId(serverId)

    suspend fun getLabGroup(instanceId: String?, serverId: Long): LabGroupEntity? =
        labGroupDao(instanceId).getByServerId(serverId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private fun dtoToEntity(dto: LabGroupDto) = LabGroupEntity(
        serverId = dto.id,
        name = dto.name,
        description = dto.description,
        parentGroupId = dto.parentGroup,
        parentGroupName = dto.parentGroupName,
        isActive = dto.isActive,
        allowMemberInvites = dto.allowMemberInvites,
        allowProcessJobs = dto.allowProcessJobs,
        memberCount = dto.memberCount,
        subGroupsCount = dto.subGroupsCount,
        isCreator = dto.isCreator,
        isMember = dto.isMember,
        canInvite = dto.canInvite,
        canManage = dto.canManage,
        canProcessJobs = dto.canProcessJobs
    )

    suspend fun createLabGroup(
        instanceId: String?,
        name: String,
        description: String?,
        allowMemberInvites: Boolean,
        allowProcessJobs: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.labGroupApi(baseUrl)
                .createLabGroup(auth, CreateLabGroupRequest(name, description, allowMemberInvites, allowProcessJobs))
        }
        return result.fold(
            onSuccess = { dto -> labGroupDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateLabGroup(
        instanceId: String?,
        serverId: Long,
        name: String,
        description: String?,
        allowMemberInvites: Boolean,
        allowProcessJobs: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.labGroupApi(baseUrl)
                .updateLabGroup(auth, serverId, CreateLabGroupRequest(name, description, allowMemberInvites, allowProcessJobs))
        }
        return result.fold(
            onSuccess = { dto -> labGroupDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun fetchMembers(instanceId: String?, serverId: Long): Result<List<MemberDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.labGroupApi(baseUrl).getMembers(auth, serverId).results
        }
    }

    suspend fun fetchPermissions(instanceId: String?, labGroupId: Long): Result<List<LabGroupPermissionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            val api = apiClientProvider.labGroupApi(baseUrl)
            val permissions = mutableListOf<LabGroupPermissionDto>()
            var page = api.listPermissions(auth, labGroupId)
            permissions += page.results
            while (true) {
                val next = page.next ?: break
                page = api.listPermissionsPage(next, auth)
                permissions += page.results
            }
            permissions
        }
    }

    suspend fun setPermission(
        instanceId: String?,
        labGroupId: Long,
        userId: Long,
        flags: LabGroupPermissionFlags
    ): Result<LabGroupPermissionDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            val api = apiClientProvider.labGroupApi(baseUrl)
            val existing = api.listPermissions(auth, labGroupId, userId).results.firstOrNull()
            if (existing != null) {
                api.updatePermission(auth, existing.id, flags)
            } else {
                api.createPermission(
                    auth,
                    CreateLabGroupPermissionRequest(userId, labGroupId, flags.canView, flags.canInvite, flags.canManage, flags.canProcessJobs)
                )
            }
        }
    }

    suspend fun inviteUser(instanceId: String?, serverId: Long, email: String, message: String?): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.labGroupApi(baseUrl).inviteUser(auth, serverId, InviteUserRequest(email, message))
        }
        return result.fold(
            onSuccess = { refetchAll(instanceId); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun removeMember(instanceId: String?, serverId: Long, userId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.labGroupApi(baseUrl).removeMember(auth, serverId, RemoveMemberRequest(userId))
        }
        return result.fold(
            onSuccess = { refetchAll(instanceId); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun addMember(instanceId: String?, serverId: Long, userId: Long): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.labGroupApi(baseUrl).addMember(auth, serverId, AddMemberRequest(userId)).message
        }
        return result.fold(
            onSuccess = { message -> refetchAll(instanceId); Result.success(message) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun leaveGroup(instanceId: String?, serverId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.labGroupApi(baseUrl).leaveLabGroup(auth, serverId) }
        return result.fold(
            onSuccess = { refetchAll(instanceId); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun fetchMyPendingInvitations(instanceId: String?): Result<List<LabGroupInvitationDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.labGroupApi(baseUrl).myPendingInvitations(auth) }
    }

    suspend fun fetchPendingGroupInvitations(instanceId: String?, labGroupId: Long): Result<List<LabGroupInvitationDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.labGroupApi(baseUrl).groupInvitations(auth, labGroupId, "pending", 100).results }
    }

    suspend fun cancelInvitation(instanceId: String?, invitationId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.labGroupApi(baseUrl).cancelInvitation(auth, invitationId) }
    }

    suspend fun acceptInvitation(instanceId: String?, invitationId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.labGroupApi(baseUrl).acceptInvitation(auth, invitationId) }
        return result.fold(
            onSuccess = { refetchAll(instanceId); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun rejectInvitation(instanceId: String?, invitationId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.labGroupApi(baseUrl).rejectInvitation(auth, invitationId) }
    }

    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.labGroupApi(baseUrl)

        val allGroups = mutableListOf<LabGroupDto>()
        var page = api.listLabGroups(auth)
        allGroups += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listLabGroupsPage(nextUrl, auth)
            allGroups += page.results
        }

        val dao = labGroupDao(instanceId)
        val seenServerIds = allGroups.map { it.id }.toSet()
        for (dto in allGroups) {
            dao.upsert(dtoToEntity(dto))
        }
        val stale = dao.allServerIds().filter { it !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByServerIds(stale)
    }
}
