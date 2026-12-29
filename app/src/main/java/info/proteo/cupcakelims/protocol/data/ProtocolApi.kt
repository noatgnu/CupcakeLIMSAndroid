package info.proteo.cupcakelims.protocol.data

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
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

    @GET("protocols/{id}/")
    suspend fun getProtocol(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): ProtocolDto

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

    @GET("step-reagents/")
    suspend fun listStepReagents(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): PaginatedResponse<StepReagentDto>

    @GET("reagents/")
    suspend fun searchReagents(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("limit") limit: Int = 20
    ): PaginatedResponse<ReagentDto>

    @POST("reagents/")
    suspend fun createReagent(
        @Header("Authorization") authorization: String,
        @Body body: CreateReagentRequest
    ): ReagentDto

    @POST("step-reagents/")
    suspend fun createStepReagent(
        @Header("Authorization") authorization: String,
        @Body body: CreateStepReagentRequest
    ): StepReagentDto

    @PATCH("step-reagents/{id}/")
    suspend fun updateStepReagent(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStepReagentRequest
    ): StepReagentDto

    @DELETE("step-reagents/{id}/")
    suspend fun deleteStepReagent(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("protocols-io/protocols/import/")
    suspend fun importFromProtocolsIo(
        @Header("Authorization") authorization: String,
        @Body body: ImportProtocolFromUrlRequest
    ): ProtocolDto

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

    @GET("ratings/my_ratings/")
    suspend fun myRatings(
        @Header("Authorization") authorization: String
    ): List<ProtocolRatingDto>

    @POST("ratings/rate_protocol/")
    suspend fun rateProtocol(
        @Header("Authorization") authorization: String,
        @Body body: RateProtocolRequest
    ): RateProtocolResponse

    @GET("protocols/{id}/get_export_url/")
    suspend fun exportUrl(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): ProtocolExportUrlResponse
}
