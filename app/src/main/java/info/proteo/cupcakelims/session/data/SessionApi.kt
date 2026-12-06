package info.proteo.cupcakelims.session.data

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

    @DELETE("step-annotations/{id}/")
    suspend fun deleteStepAnnotation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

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
