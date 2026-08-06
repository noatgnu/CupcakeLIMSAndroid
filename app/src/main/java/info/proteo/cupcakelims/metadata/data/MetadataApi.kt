package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface MetadataApi {
    @GET("metadata-tables/{id}/")
    suspend fun getMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableDto

    @POST("metadata-columns/")
    suspend fun createMetadataColumn(
        @Header("Authorization") authorization: String,
        @Body body: CreateMetadataColumnRequest
    ): MetadataColumnDto

    @PATCH("metadata-columns/{id}/")
    suspend fun updateMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: PatchMetadataColumnValueRequest
    ): MetadataColumnDto

    @DELETE("metadata-columns/{id}/")
    suspend fun deleteMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("metadata-table-templates/")
    suspend fun createMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Body body: CreateMetadataTableTemplateRequest
    ): MetadataTableTemplateDto

    @GET("metadata-table-templates/")
    suspend fun listMetadataTableTemplates(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("limit") limit: Int = 50
    ): PaginatedResponse<MetadataTableTemplateDto>

    @GET
    suspend fun listMetadataTableTemplatesPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<MetadataTableTemplateDto>

    @GET("column-templates/")
    suspend fun listColumnTemplates(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("limit") limit: Int = 50
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET
    suspend fun listColumnTemplatesPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<MetadataColumnTemplateDto>
}
