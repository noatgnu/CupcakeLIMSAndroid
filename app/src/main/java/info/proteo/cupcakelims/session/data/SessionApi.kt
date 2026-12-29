package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface SessionApi {
    @GET("time-keepers/")
    suspend fun listTimeKeepers(
        @Header("Authorization") authorization: String,
        @Query("session") sessionServerId: Long
    ): PaginatedResponse<TimeKeeperDto>

    @POST("time-keepers/")
    suspend fun createTimeKeeper(
        @Header("Authorization") authorization: String,
        @Body body: CreateTimeKeeperRequest
    ): TimeKeeperDto

    @POST("time-keepers/{id}/{action}/")
    suspend fun timeKeeperAction(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Path("action") action: String
    ): TimeKeeperActionResponse

    @GET("sessions/")
    suspend fun listSessions(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<SessionDto>

    @GET
    suspend fun listSessionsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<SessionDto>

    @POST("sessions/")
    suspend fun createSession(
        @Header("Authorization") authorization: String,
        @Body body: CreateSessionRequest
    ): SessionDto

    @DELETE("sessions/{id}/")
    suspend fun deleteSession(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @PATCH("sessions/{id}/")
    suspend fun updateSession(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateSessionRequest
    ): SessionDto

    @GET("session-annotations/")
    suspend fun listSessionAnnotations(
        @Header("Authorization") authorization: String,
        @Query("session") sessionId: Long
    ): PaginatedResponse<SessionAnnotationDto>

    @GET
    suspend fun listSessionAnnotationsPage(
        @Url url: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<SessionAnnotationDto>

    @POST("session-annotations/")
    suspend fun createSessionAnnotation(
        @Header("Authorization") authorization: String,
        @Body body: CreateSessionAnnotationRequest
    ): SessionAnnotationDto

    @PATCH("session-annotations/{id}/")
    suspend fun updateSessionAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStepAnnotationRequest
    ): SessionAnnotationDto

    @POST("session-annotations/{id}/retrigger_transcription/")
    suspend fun requestSessionAnnotationTranscription(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @DELETE("session-annotations/{id}/")
    suspend fun deleteSessionAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @Multipart
    @POST("upload/session-annotation-chunks/")
    suspend fun uploadSessionAnnotationFile(
        @Header("Authorization") authorization: String,
        @Part("session_id") sessionId: RequestBody,
        @Part("annotation_type") annotationType: RequestBody,
        @Part("auto_transcribe") autoTranscribe: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("filename") filename: RequestBody,
        @Part file: MultipartBody.Part
    ): AnnotationChunkedUploadResponse

    @GET("session-annotations/{id}/metadata_table/")
    suspend fun sessionAnnotationMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableDto

    @POST("session-annotations/{id}/add_metadata_column/")
    suspend fun addSessionAnnotationColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddSessionAnnotationColumnRequest
    ): SessionAnnotationColumnAddedResponse

    @PATCH("session-annotations/{id}/update_column_value/{columnId}/")
    suspend fun updateSessionAnnotationColumnValue(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Path("columnId") columnId: Long,
        @Body body: SessionAnnotationColumnValueRequest
    ): SessionAnnotationMessageResponse

    @GET("step-variations/")
    suspend fun listStepVariations(
        @Header("Authorization") authorization: String,
        @Query("session") sessionServerId: Long
    ): PaginatedResponse<StepVariationDto>

    @GET
    suspend fun listStepVariationsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<StepVariationDto>

    @POST("step-variations/")
    suspend fun createStepVariation(
        @Header("Authorization") authorization: String,
        @Body body: CreateStepVariationRequest
    ): StepVariationDto

    @GET("step-annotations/")
    suspend fun listStepAnnotationsForSession(
        @Header("Authorization") authorization: String,
        @Query("session") sessionId: Long
    ): PaginatedResponse<StepAnnotationDto>

    @GET
    suspend fun listStepAnnotationsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<StepAnnotationDto>

    @POST("step-annotations/")
    suspend fun createStepAnnotation(
        @Header("Authorization") authorization: String,
        @Body body: CreateStepAnnotationRequest
    ): StepAnnotationDto

    @PATCH("step-annotations/{id}/")
    suspend fun updateStepAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStepAnnotationRequest
    ): StepAnnotationDto

    @POST("step-annotations/{id}/retrigger_transcription/")
    suspend fun requestStepAnnotationTranscription(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @DELETE("step-annotations/{id}/")
    suspend fun deleteStepAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("instrument-usage-step-annotations/")
    suspend fun listInstrumentUsageStepAnnotations(
        @Header("Authorization") authorization: String,
        @Query("step_annotation") stepAnnotationId: Long
    ): PaginatedResponse<InstrumentUsageStepAnnotationDto>

    @POST("instrument-usage-step-annotations/")
    suspend fun linkInstrumentUsageStepAnnotation(
        @Header("Authorization") authorization: String,
        @Body body: CreateInstrumentUsageStepAnnotationRequest
    ): InstrumentUsageStepAnnotationDto

    @Multipart
    @POST("upload/step-annotation-chunks/")
    suspend fun uploadStepAnnotationFile(
        @Header("Authorization") authorization: String,
        @Part("session_id") sessionId: RequestBody,
        @Part("step_id") stepId: RequestBody,
        @Part("annotation_type") annotationType: RequestBody,
        @Part("auto_transcribe") autoTranscribe: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("filename") filename: RequestBody,
        @Part file: MultipartBody.Part
    ): AnnotationChunkedUploadResponse
}
