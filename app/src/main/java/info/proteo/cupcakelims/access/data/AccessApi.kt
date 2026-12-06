package info.proteo.cupcakelims.access.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class AccessResponseDto(
    val id: Long,
    val ownerUsername: String? = null,
    val editors: List<Long> = emptyList(),
    val editorsUsernames: List<String> = emptyList(),
    val viewers: List<Long> = emptyList(),
    val viewersUsernames: List<String> = emptyList()
)

interface AccessApi {
    @GET("users/")
    suspend fun searchUsers(
        @Header("Authorization") authorization: String,
        @Query("search") search: String
    ): PaginatedResponse<UserDto>

    @GET("protocols/{id}/")
    suspend fun getProtocolAccess(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): AccessResponseDto

    @PATCH("protocols/{id}/")
    suspend fun updateProtocolAccess(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateAccessRequest
    ): AccessResponseDto

    @GET("sessions/{id}/")
    suspend fun getSessionAccess(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): AccessResponseDto

    @PATCH("sessions/{id}/")
    suspend fun updateSessionAccess(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateAccessRequest
    ): AccessResponseDto
}
