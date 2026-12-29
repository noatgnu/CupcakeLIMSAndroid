package info.proteo.cupcakelims.asynctask.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface AsyncTaskApi {
    @GET("async-tasks/")
    suspend fun listTasks(
        @Header("Authorization") authorization: String,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0
    ): PaginatedResponse<AsyncTaskDto>

    @DELETE("async-tasks/{id}/cancel/")
    suspend fun cancelTask(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    )

    @DELETE("async-tasks/cleanup_completed/")
    suspend fun cleanupCompleted(
        @Header("Authorization") authorization: String
    )

    @GET("async-tasks/{id}/download_url/")
    suspend fun downloadUrl(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): AsyncTaskDownloadUrlDto

    @POST("async-export/excel_template/")
    suspend fun queueExcelExport(
        @Header("Authorization") authorization: String,
        @Body request: MetadataExportRequestDto
    ): TaskCreateResponseDto

    @POST("async-export/sdrf_file/")
    suspend fun queueSdrfExport(
        @Header("Authorization") authorization: String,
        @Body request: MetadataExportRequestDto
    ): TaskCreateResponseDto

    @Multipart
    @POST("async-import/sdrf_file/")
    suspend fun queueSdrfImport(
        @Header("Authorization") authorization: String,
        @Part file: MultipartBody.Part,
        @Part("metadata_table_id") metadataTableId: RequestBody,
        @Part("replace_existing") replaceExisting: RequestBody,
        @Part("import_type") importType: RequestBody,
        @Part("validate_ontologies") validateOntologies: RequestBody,
        @Part("apply_schema_templates") applySchemaTemplates: RequestBody
    ): TaskCreateResponseDto

    @GET("async-tasks/{id}/")
    suspend fun getTask(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): AsyncTaskDetailDto

    @GET("async-validation/available_schemas/")
    suspend fun availableValidationSchemas(
        @Header("Authorization") authorization: String
    ): List<ValidationSchemaDto>

    @POST("async-validation/metadata_table/")
    suspend fun queueTableValidation(
        @Header("Authorization") authorization: String,
        @Body request: TableValidationRequestDto
    ): TaskCreateResponseDto
}
