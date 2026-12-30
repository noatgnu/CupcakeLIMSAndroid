package info.proteo.cupcakelims.job.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.json.JsonObject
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

interface JobApi {
    @GET("instrument-jobs/project_column_values/")
    suspend fun projectColumnHistory(
        @Header("Authorization") authorization: String,
        @Query("job_id") jobId: Long,
        @Query("column_name") columnName: String
    ): ProjectColumnHistory

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateProject(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): JobDto

    @GET("instrument-jobs/{id}/")
    suspend fun getJob(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): JobDto

    @PATCH("instrument-jobs/{id}/")
    suspend fun attachMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): JobDto

    @GET("instrument-jobs/")
    suspend fun listJobs(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<JobDto>

    @GET
    suspend fun listJobsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<JobDto>

    @POST("instrument-jobs/")
    suspend fun createJob(
        @Header("Authorization") authorization: String,
        @Body body: CreateJobRequest
    ): JobDto

    @POST("instrument-jobs/{id}/submit/")
    suspend fun submitJob(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): JobActionResponse

    @POST("instrument-jobs/{id}/cancel/")
    suspend fun cancelJob(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): JobActionResponse

    @GET("instrument-jobs/{id}/")
    suspend fun getJobDetails(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): JobDetailsDto

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateJobDetails(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): JobDto

    @GET("instrument-jobs/autocomplete_fields/")
    suspend fun autocompleteFields(
        @Header("Authorization") authorization: String
    ): JobAutocompleteFields

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateFunderCostCenter(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): JobDto

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateLabGroup(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateLabGroupRequest
    ): JobDto

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateStaff(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateStaffRequest
    ): JobDto

    @POST("instrument-jobs/{id}/create_metadata_from_template/")
    suspend fun createMetadataFromTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: CreateMetadataFromTemplateRequest
    ): CreateMetadataFromTemplateResponse

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateInstrument(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateJobInstrumentRequest
    ): JobDto

    @GET("instrument-usage-job-annotations/")
    suspend fun listInstrumentUsageJobAnnotations(
        @Header("Authorization") authorization: String,
        @Query("instrument_job_annotation") jobAnnotationId: Long
    ): PaginatedResponse<InstrumentUsageJobAnnotationDto>

    @POST("instrument-usage-job-annotations/")
    suspend fun linkInstrumentUsageJobAnnotation(
        @Header("Authorization") authorization: String,
        @Body body: CreateInstrumentUsageJobAnnotationRequest
    ): InstrumentUsageJobAnnotationDto

    @GET("instrument-job-annotations/")
    suspend fun listJobNotes(
        @Header("Authorization") authorization: String,
        @Query("instrument_job") jobId: Long,
        @Query("limit") limit: Int = 200
    ): PaginatedResponse<JobNoteDto>

    @GET
    suspend fun listJobNotesPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<JobNoteDto>

    @GET("instrument-job-annotations/{id}/")
    suspend fun getJobNote(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): JobNoteDto

    @POST("instrument-job-annotations/")
    suspend fun createJobNote(
        @Header("Authorization") authorization: String,
        @Body body: CreateJobNoteRequest
    ): JobNoteDto

    @PATCH("instrument-job-annotations/{id}/")
    suspend fun updateJobNoteTranscription(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateJobNoteTranscriptionRequest
    ): JobNoteDto

    @PATCH("instrument-job-annotations/{id}/")
    suspend fun updateJobNoteScratched(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateJobNoteScratchedRequest
    ): JobNoteDto

    @DELETE("instrument-job-annotations/{id}/")
    suspend fun deleteJobNote(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("instrument-job-annotations/{id}/retrigger_transcription/")
    suspend fun retranscribeJobNote(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @Multipart
    @POST("upload/instrument-job-annotation-chunks/")
    suspend fun uploadJobNoteFile(
        @Header("Authorization") authorization: String,
        @Part("instrument_job_id") jobId: RequestBody,
        @Part("annotation_type") annotationType: RequestBody,
        @Part("auto_transcribe") autoTranscribe: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("filename") filename: RequestBody,
        @Part("role") role: RequestBody?,
        @Part file: MultipartBody.Part
    ): JobNoteUploadResponse
}
