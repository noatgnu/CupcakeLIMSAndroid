package info.proteo.cupcakelims.protocol.data

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Url

interface ProtocolApi {
    @GET("protocols/")
    suspend fun listProtocols(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<ProtocolDto>

    @GET
    suspend fun listProtocolsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<ProtocolDto>

    @POST("protocols/")
    suspend fun createProtocol(
        @Header("Authorization") authorization: String,
        @Body body: CreateProtocolRequest
    ): ProtocolDto

    @POST("sections/")
    suspend fun createSection(
        @Header("Authorization") authorization: String,
        @Body body: CreateSectionRequest
    ): SectionDto

    @POST("steps/")
    suspend fun createStep(
        @Header("Authorization") authorization: String,
        @Body body: CreateStepRequest
    ): StepDto

    @DELETE("protocols/{id}/")
    suspend fun deleteProtocol(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @DELETE("sections/{id}/")
    suspend fun deleteSection(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @DELETE("steps/{id}/")
    suspend fun deleteStep(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @PATCH("protocols/{id}/")
    suspend fun updateProtocol(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: CreateProtocolRequest
    ): ProtocolDto

    @PATCH("sections/{id}/")
    suspend fun updateSection(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateSectionRequest
    ): SectionDto

    @PATCH("steps/{id}/")
    suspend fun updateStep(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStepRequest
    ): StepDto
}
