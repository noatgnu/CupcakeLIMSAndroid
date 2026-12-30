package info.proteo.cupcakelims.notification.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SystemNotificationApi {
    @GET("notifications/")
    suspend fun list(
        @Header("Authorization") authorization: String,
        @Query("system_only") systemOnly: Boolean = true,
        @Query("limit") limit: Int = 100
    ): PaginatedResponse<SystemNotificationDto>

    @GET("notifications/unread/")
    suspend fun unread(
        @Header("Authorization") authorization: String,
        @Query("system_only") systemOnly: Boolean = true,
        @Query("limit") limit: Int = 100
    ): PaginatedResponse<SystemNotificationDto>

    @POST("notifications/{id}/mark_read/")
    suspend fun markRead(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): JsonObject
}
