package info.proteo.cupcakelims.labgroup.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface LabGroupApi {
    @GET("lab-groups/")
    suspend fun listLabGroups(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<LabGroupDto>

    @GET
    suspend fun listLabGroupsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<LabGroupDto>

    @POST("lab-groups/")
    suspend fun createLabGroup(
        @Header("Authorization") authorization: String,
        @Body body: CreateLabGroupRequest
    ): LabGroupDto

    @PATCH("lab-groups/{id}/")
    suspend fun updateLabGroup(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: CreateLabGroupRequest
    ): LabGroupDto

    @GET("lab-group-permissions/")
    suspend fun listPermissions(
        @Header("Authorization") authorization: String,
        @Query("lab_group") labGroupId: Long,
        @Query("user") userId: Long? = null
    ): PaginatedResponse<LabGroupPermissionDto>

    @GET
    suspend fun listPermissionsPage(
        @Url url: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<LabGroupPermissionDto>

    @POST("lab-group-permissions/")
    suspend fun createPermission(
        @Header("Authorization") authorization: String,
        @Body body: CreateLabGroupPermissionRequest
    ): LabGroupPermissionDto

    @PATCH("lab-group-permissions/{id}/")
    suspend fun updatePermission(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: LabGroupPermissionFlags
    ): LabGroupPermissionDto

    @GET("lab-groups/{id}/members/")
    suspend fun getMembers(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): PaginatedResponse<MemberDto>

    @POST("lab-groups/{id}/invite_user/")
    suspend fun inviteUser(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: InviteUserRequest
    ): LabGroupInvitationDto

    @POST("lab-groups/{id}/remove_member/")
    suspend fun removeMember(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: RemoveMemberRequest
    )

    @POST("lab-groups/{id}/add_member/")
    suspend fun addMember(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddMemberRequest
    ): AddMemberResponse

    @POST("lab-groups/{id}/leave/")
    suspend fun leaveLabGroup(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("lab-group-invitations/my_pending_invitations/")
    suspend fun myPendingInvitations(
        @Header("Authorization") authorization: String
    ): List<LabGroupInvitationDto>

    @POST("lab-group-invitations/{id}/accept_invitation/")
    suspend fun acceptInvitation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("lab-group-invitations/{id}/reject_invitation/")
    suspend fun rejectInvitation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("lab-group-invitations/")
    suspend fun groupInvitations(
        @Header("Authorization") authorization: String,
        @Query("lab_group") labGroupId: Long,
        @Query("status") status: String,
        @Query("limit") limit: Int
    ): PaginatedResponse<LabGroupInvitationDto>

    @POST("lab-group-invitations/{id}/cancel_invitation/")
    suspend fun cancelInvitation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )
}
