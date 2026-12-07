package info.proteo.cupcakelims.storage.data

import info.proteo.cupcakelims.metadata.data.AddMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.AddMetadataColumnResponse
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.UpdateMetadataValueRequest
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface ReagentApi {
    @GET("reagents/")
    suspend fun findReagent(
        @Header("Authorization") authorization: String,
        @Query("name") name: String,
        @Query("unit") unit: String
    ): PaginatedResponse<ReagentDto>

    @GET("reagents/")
    suspend fun searchReagents(
        @Header("Authorization") authorization: String,
        @Query("search") search: String,
        @Query("limit") limit: Int = 10
    ): PaginatedResponse<ReagentDto>

    @POST("reagents/")
    suspend fun createReagent(
        @Header("Authorization") authorization: String,
        @Body body: CreateReagentRequest
    ): ReagentDto

    @GET("stored-reagents/")
    suspend fun listStoredReagents(
        @Header("Authorization") authorization: String,
        @Query("storage_object") storageObjectId: Long
    ): PaginatedResponse<StoredReagentDto>

    @GET("stored-reagents/{id}/")
    suspend fun getStoredReagent(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): StoredReagentDto

    @GET("stored-reagents/")
    suspend fun searchStoredReagentsWithMolecularWeight(
        @Header("Authorization") authorization: String,
        @Query("search") search: String,
        @Query("molecular_weight__isnull") molecularWeightIsNull: String = "false",
        @Query("limit") limit: Int = 10
    ): PaginatedResponse<StoredReagentDto>

    @GET
    suspend fun listStoredReagentsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<StoredReagentDto>

    @POST("stored-reagents/")
    suspend fun createStoredReagent(
        @Header("Authorization") authorization: String,
        @Body body: CreateStoredReagentRequest
    ): StoredReagentDto

    @PATCH("stored-reagents/{id}/")
    suspend fun patchStoredReagent(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): StoredReagentDto

    @DELETE("stored-reagents/{id}/")
    suspend fun deleteStoredReagent(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("reagent-actions/")
    suspend fun listReagentActions(
        @Header("Authorization") authorization: String,
        @Query("reagent") reagentId: Long
    ): PaginatedResponse<ReagentActionDto>

    @POST("reagent-actions/")
    suspend fun createReagentAction(
        @Header("Authorization") authorization: String,
        @Body body: CreateReagentActionRequest
    ): ReagentActionDto

    @GET("stored-reagents/{id}/metadata/")
    suspend fun getStoredReagentMetadata(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableDto

    @POST("stored-reagents/{id}/add_metadata_column/")
    suspend fun addStoredReagentMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddMetadataColumnRequest
    ): AddMetadataColumnResponse

    @DELETE("stored-reagents/{id}/remove_metadata_column/{columnId}/")
    suspend fun removeStoredReagentMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Path("columnId") columnId: Long
    )

    @PATCH("stored-reagents/{id}/update_metadata_value/")
    suspend fun updateStoredReagentMetadataValue(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateMetadataValueRequest
    )

    @GET("stored-reagents/{id}/folders/")
    suspend fun getStoredReagentFolders(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): List<StoredReagentFolderDto>

    @GET("stored-reagent-annotations/")
    suspend fun listStoredReagentAnnotations(
        @Header("Authorization") authorization: String,
        @Query("stored_reagent") storedReagentId: Long
    ): PaginatedResponse<StoredReagentAnnotationDto>

    @DELETE("stored-reagent-annotations/{id}/")
    suspend fun deleteStoredReagentAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("reagent-subscriptions/")
    suspend fun listReagentSubscriptions(
        @Header("Authorization") authorization: String,
        @Query("stored_reagent") storedReagentId: Long
    ): PaginatedResponse<ReagentSubscriptionDto>

    @POST("reagent-subscriptions/")
    suspend fun createReagentSubscription(
        @Header("Authorization") authorization: String,
        @Body body: CreateReagentSubscriptionRequest
    ): ReagentSubscriptionDto

    @PATCH("reagent-subscriptions/{id}/")
    suspend fun updateReagentSubscription(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateReagentSubscriptionRequest
    ): ReagentSubscriptionDto
}
