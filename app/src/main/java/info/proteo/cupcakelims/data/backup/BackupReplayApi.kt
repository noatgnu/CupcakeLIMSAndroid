package info.proteo.cupcakelims.data.backup

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

interface BackupReplayApi {
    @GET("site-config/public/")
    suspend fun publicSiteConfig(): PublicSiteConfigReplayDto

    @POST("backup-replay-requests/")
    suspend fun createRequest(
        @Header("Authorization") authorization: String,
        @Body body: CreateBackupReplayRequest
    ): BackupReplayRequestDto

    @GET("backup-replay-requests/{id}/")
    suspend fun getRequest(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): BackupReplayRequestDto

    @POST("backup-replay-requests/{id}/mark-used/")
    suspend fun markUsed(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: EmptyReplayBody = EmptyReplayBody()
    ): BackupReplayRequestDto

    @POST("resource-availability/")
    suspend fun checkAvailability(
        @Header("Authorization") authorization: String,
        @Body body: DeletedResourceLookupRequest
    ): ResourceAvailabilityResponse

    @POST("deleted-resources/lookup/")
    suspend fun lookupDeletedResources(
        @Header("Authorization") authorization: String,
        @Body body: DeletedResourceLookupRequest
    ): DeletedResourceLookupResponse
}

@Serializable
data class PublicSiteConfigReplayDto(val backupCrossAccountReplay: String? = null) {
    val allowsApproval: Boolean get() = backupCrossAccountReplay == "admin_approval"
}

@Serializable
data class CreateBackupReplayRequest(
    val sourceUsername: String,
    val operationIds: List<String>,
    val operationSummary: Map<String, Int>,
    val reason: String
)

@Serializable
class EmptyReplayBody

@Serializable
data class BackupReplayRequestDto(
    val id: Long,
    val status: String,
    val operationIds: List<String> = emptyList(),
    val sourceUsername: String = "",
    val decisionNote: String = "",
    val decidedByUsername: String? = null,
    val expiresAt: String? = null
)

@Serializable
data class DeletedResourceQuery(val type: String, val id: Long)

@Serializable
data class DeletedResourceLookupRequest(val items: List<DeletedResourceQuery>)

@Serializable
data class DeletedResourceDto(
    val type: String,
    val id: Long,
    val deletedAt: String,
    val deletedBy: String? = null
)

@Serializable
data class DeletedResourceLookupResponse(val results: List<DeletedResourceDto> = emptyList())

@Serializable
data class ResourceAvailabilityDto(
    val type: String,
    val id: Long,
    val status: String,
    val canChange: Boolean = false,
    val deletedAt: String? = null,
    val deletedBy: String? = null,
    val ownerId: Long? = null
) {
    val isAvailable: Boolean get() = status == "available"
    val isDeleted: Boolean get() = status == "deleted"
}

@Serializable
data class ResourceAvailabilityResponse(val results: List<ResourceAvailabilityDto> = emptyList())
