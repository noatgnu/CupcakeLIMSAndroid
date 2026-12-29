package info.proteo.cupcakelims.labgroup.data

import kotlinx.serialization.Serializable

@Serializable
data class FullPathSegment(
    val id: Long,
    val name: String
)

@Serializable
data class LabGroupDto(
    val id: Long,
    val name: String,
    val description: String? = null,
    val parentGroup: Long? = null,
    val parentGroupName: String? = null,
    val fullPath: List<FullPathSegment> = emptyList(),
    val isActive: Boolean = true,
    val allowMemberInvites: Boolean = true,
    val allowProcessJobs: Boolean = false,
    val memberCount: Int = 0,
    val subGroupsCount: Int = 0,
    val isCreator: Boolean = false,
    val isMember: Boolean = false,
    val canInvite: Boolean = false,
    val canManage: Boolean = false,
    val canProcessJobs: Boolean = false
)

@Serializable
data class CreateLabGroupRequest(
    val name: String,
    val description: String?,
    val allowMemberInvites: Boolean,
    val allowProcessJobs: Boolean
)

@Serializable
data class MemberDto(
    val id: Long,
    val username: String,
    val email: String? = null,
    val firstName: String? = null,
    val lastName: String? = null
)

@Serializable
data class LabGroupInvitationDto(
    val id: Long,
    val labGroup: Long,
    val labGroupName: String? = null,
    val inviter: Long,
    val inviterName: String? = null,
    val invitedUser: Long? = null,
    val invitedEmail: String,
    val status: String,
    val message: String? = null,
    val expiresAt: String,
    val respondedAt: String? = null,
    val canAccept: Boolean = false,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
data class InviteUserRequest(
    val invitedEmail: String,
    val message: String?
)

@Serializable
data class RemoveMemberRequest(
    val userId: Long
)

@Serializable
data class AddMemberRequest(
    val userId: Long
)

@Serializable
data class AddMemberResponse(
    val message: String
)

@Serializable
data class LabGroupPermissionDto(
    val id: Long,
    val user: Long,
    val userUsername: String? = null,
    val labGroup: Long,
    val canView: Boolean = false,
    val canInvite: Boolean = false,
    val canManage: Boolean = false,
    val canProcessJobs: Boolean = false
)

@Serializable
data class LabGroupPermissionFlags(
    val canView: Boolean,
    val canInvite: Boolean,
    val canManage: Boolean,
    val canProcessJobs: Boolean
)

@Serializable
data class CreateLabGroupPermissionRequest(
    val user: Long,
    val labGroup: Long,
    val canView: Boolean,
    val canInvite: Boolean,
    val canManage: Boolean,
    val canProcessJobs: Boolean
)
