package info.proteo.cupcakelims.job.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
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

    @PATCH("instrument-jobs/{id}/")
    suspend fun updateFunderCostCenter(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateFunderCostCenterRequest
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
}
