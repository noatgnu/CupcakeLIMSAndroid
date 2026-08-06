package info.proteo.cupcakelims.auth.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface AuthApi {
    @POST("auth/login/")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("auth/exchange-code/")
    suspend fun exchangeAuthCode(@Body body: ExchangeAuthCodeRequest): LoginResponse

    @POST("device-tokens/")
    suspend fun createDeviceToken(
        @Header("Authorization") authorization: String,
        @Body body: DeviceTokenCreateRequest
    ): DeviceTokenDto

    @POST("users/update_profile/")
    suspend fun updateProfile(
        @Header("Authorization") authorization: String,
        @Body body: UpdateProfileRequest
    ): UpdateProfileResponse

    @POST("users/change_password/")
    suspend fun changePassword(
        @Header("Authorization") authorization: String,
        @Body body: ChangePasswordRequest
    ): ChangePasswordResponse

    @GET("device-tokens/")
    suspend fun listDeviceTokens(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<DeviceTokenDto>

    @POST("device-tokens/{id}/rotate/")
    suspend fun rotateDeviceToken(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): RotateTokenResponse

    @POST("device-tokens/{id}/toggle/")
    suspend fun toggleDeviceToken(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): ToggleTokenResponse

    @DELETE("device-tokens/{id}/")
    suspend fun deleteDeviceToken(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )
}
