package info.proteo.cupcakelims.storage.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface StorageLocationApi {
    @GET("storage-objects/?stored_at__isnull=true")
    suspend fun listRootLocations(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<StorageLocationDto>

    @GET("storage-objects/")
    suspend fun listChildLocations(
        @Header("Authorization") authorization: String,
        @Query("stored_at") parentId: Long
    ): PaginatedResponse<StorageLocationDto>

    @GET
    suspend fun listLocationsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<StorageLocationDto>

    @GET("storage-objects/{id}/")
    suspend fun getLocation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): StorageLocationDto

    @POST("storage-objects/")
    suspend fun createLocation(
        @Header("Authorization") authorization: String,
        @Body body: CreateStorageLocationRequest
    ): StorageLocationDto

    @PATCH("storage-objects/{id}/")
    suspend fun updateLocation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: CreateStorageLocationRequest
    ): StorageLocationDto

    @PATCH("storage-objects/{id}/")
    suspend fun updateLocationAccess(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStorageLocationAccessRequest
    ): StorageLocationDto
}
