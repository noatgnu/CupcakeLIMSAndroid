package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.ontology.data.OntologySuggestionsResponse
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap
import retrofit2.http.Url

interface MetadataApi {
    @GET("metadata-tables/")
    suspend fun listMetadataTables(
        @Header("Authorization") authorization: String,
        @QueryMap query: Map<String, String>
    ): PaginatedResponse<MetadataTableListItemDto>

    @PATCH("metadata-tables/{id}/")
    suspend fun updateMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateMetadataTableRequest
    ): MetadataTableDto

    @DELETE("metadata-tables/{id}/")
    suspend fun deleteMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("metadata-tables/{id}/")
    suspend fun getMetadataTable(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableDto

    @POST("metadata-tables/")
    suspend fun createMetadataTable(
        @Header("Authorization") authorization: String,
        @Body body: CreateMetadataTableRequest
    ): MetadataTableDto

    @Multipart
    @POST("metadata-management/import_sdrf_file/")
    suspend fun importSdrfFileSync(
        @Header("Authorization") authorization: String,
        @Part file: MultipartBody.Part,
        @Part("metadata_table_id") metadataTableId: RequestBody,
        @Part("replace_existing") replaceExisting: RequestBody,
        @Part("create_pools") createPools: RequestBody,
        @Part("import_type") importType: RequestBody,
        @Part("override_sample_count") overrideSampleCount: RequestBody,
        @Part("async_processing") asyncProcessing: RequestBody
    ): ImportSdrfSyncResponse

    @GET("metadata-columns/{id}/")
    suspend fun getMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataColumnDto

    @POST("metadata-tables/{id}/generate_share_token/")
    suspend fun generateShareToken(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): ShareTokenResponse

    @DELETE("metadata-tables/{id}/revoke_share_token/")
    suspend fun revokeShareToken(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("metadata-tables/{id}/advanced_autofill/")
    suspend fun advancedAutofill(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AdvancedAutofillRequestDto
    ): AdvancedAutofillResponseDto

    @POST("metadata-tables/{id}/remove_samples/")
    suspend fun removeSamples(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: RemoveSamplesRequestDto
    ): SamplesRemovedResponseDto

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

    @PATCH("metadata-columns/{id}/")
    suspend fun updateMetadataColumnSettings(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateMetadataColumnSettingsRequest
    ): MetadataColumnDto

    @POST("metadata-columns/{id}/update_column_value/")
    suspend fun updateColumnValue(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateColumnValueRequest
    ): UpdateColumnValueResponse

    @POST("metadata-columns/{id}/bulk_update_sample_values/")
    suspend fun bulkUpdateSampleValues(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: BulkUpdateSampleValuesRequest
    ): BulkUpdateSampleValuesResponse

    @POST("metadata-columns/{id}/replace_value/")
    suspend fun replaceColumnValue(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: ReplaceColumnValueRequest
    ): ReplaceColumnValueResponse

    @DELETE("metadata-columns/{id}/")
    suspend fun deleteMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("metadata-columns/ontology_suggestions/")
    suspend fun columnOntologySuggestions(
        @Header("Authorization") authorization: String,
        @Query("column_id") columnId: Long,
        @Query("search") search: String,
        @Query("limit") limit: Int = 10,
        @Query("search_type") searchType: String = "icontains"
    ): OntologySuggestionsResponse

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

    @POST("metadata-table-templates/create_table_from_template/")
    suspend fun createTableFromTemplate(
        @Header("Authorization") authorization: String,
        @Body body: CreateTableFromTemplateRequest
    ): MetadataTableDto

    @GET
    suspend fun listMetadataTableTemplatesPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<MetadataTableTemplateDto>

    @GET("metadata-table-templates/{id}/")
    suspend fun getMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableTemplateDto

    @POST("metadata-table-templates/")
    suspend fun saveNewMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Body body: SaveMetadataTableTemplateRequest
    ): MetadataTableTemplateDto

    @POST("metadata-table-templates/")
    suspend fun duplicateMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Body body: DuplicateMetadataTableTemplateRequest
    ): MetadataTableTemplateDto

    @POST("metadata-table-templates/create_from_schema/")
    suspend fun createMetadataTableTemplateFromSchema(
        @Header("Authorization") authorization: String,
        @Body body: CreateTableTemplateFromSchemaRequest
    ): MetadataTableTemplateDto

    @PATCH("metadata-table-templates/{id}/")
    suspend fun updateMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: SaveMetadataTableTemplateRequest
    ): MetadataTableTemplateDto

    @DELETE("metadata-table-templates/{id}/")
    suspend fun deleteMetadataTableTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("metadata-table-templates/{id}/add_column/")
    suspend fun addTemplateColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddTemplateColumnRequest
    ): AddTemplateColumnResponse

    @POST("metadata-table-templates/{id}/add_column_with_auto_reorder/")
    suspend fun addTemplateColumnWithAutoReorder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddTemplateColumnRequest
    ): AddTemplateColumnResponse

    @POST("metadata-table-templates/{id}/remove_column/")
    suspend fun removeTemplateColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: TemplateColumnIdRequest
    ): TemplateMessageResponse

    @POST("metadata-table-templates/{id}/reorder_column/")
    suspend fun reorderTemplateColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: ReorderTemplateColumnRequest
    ): TemplateMessageResponse

    @POST("metadata-table-templates/{id}/duplicate_column/")
    suspend fun duplicateTemplateColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: DuplicateTemplateColumnRequest
    ): DuplicateTemplateColumnResponse

    @POST("metadata-table-templates/{id}/sync_from_schemas/")
    suspend fun syncTemplateFromSchemas(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: SyncTemplateFromSchemasRequest
    ): SyncTemplateFromSchemasResponse

    @POST("metadata-table-templates/{id}/bulk_delete_columns/")
    suspend fun bulkDeleteTemplateColumns(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: TemplateColumnIdsRequest
    ): TemplateMessageResponse

    @POST("metadata-table-templates/{id}/bulk_update_staff_only/")
    suspend fun bulkUpdateTemplateStaffOnly(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: BulkUpdateTemplateStaffOnlyRequest
    ): TemplateMessageResponse

    @GET("column-templates/my_templates/")
    suspend fun myColumnTemplates(
        @Header("Authorization") authorization: String
    ): List<MetadataColumnTemplateDto>

    @POST("column-templates/")
    suspend fun createColumnTemplate(
        @Header("Authorization") authorization: String,
        @Body body: SaveColumnTemplateRequest
    ): MetadataColumnTemplateDto

    @PATCH("column-templates/{id}/")
    suspend fun updateColumnTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: SaveColumnTemplateRequest
    ): MetadataColumnTemplateDto

    @DELETE("column-templates/{id}/")
    suspend fun deleteColumnTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("template-shares/")
    suspend fun columnTemplateShares(
        @Header("Authorization") authorization: String,
        @Query("template_id") templateId: Long
    ): PaginatedResponse<ColumnTemplateShareDto>

    @POST("column-templates/{id}/share_template/")
    suspend fun shareColumnTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: ShareColumnTemplateRequest
    ): TemplateMessageResponse

    @HTTP(method = "DELETE", path = "column-templates/{id}/unshare_template/", hasBody = true)
    suspend fun unshareColumnTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UnshareColumnTemplateRequest
    ): TemplateMessageResponse

    @GET("column-templates/grouped_by_column/")
    suspend fun groupedColumnTemplates(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("limit") limit: Int = 25
    ): PaginatedResponse<GroupedColumnTemplateDto>

    @GET("column-templates/")
    suspend fun searchColumnTemplatesInSchema(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("source_schema") sourceSchema: String?,
        @Query("limit") limit: Int = 1
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET("column-templates/")
    suspend fun listColumnTemplates(
        @Header("Authorization") authorization: String,
        @Query("search") search: String?,
        @Query("limit") limit: Int = 50
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET("column-templates/{id}/")
    suspend fun getColumnTemplate(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataColumnTemplateDto

    @GET("column-templates/")
    suspend fun listColumnTemplatesInSchema(
        @Header("Authorization") authorization: String,
        @Query("schema_id") schemaId: Long,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET("column-templates/")
    suspend fun searchColumnTemplatesPaged(
        @Header("Authorization") authorization: String,
        @Query("search") search: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET
    suspend fun listColumnTemplatesPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<MetadataColumnTemplateDto>

    @GET("sample-pools/")
    suspend fun listSamplePools(
        @Header("Authorization") authorization: String,
        @Query("metadata_table_id") metadataTableId: Long,
        @Query("limit") limit: Int = 50
    ): PaginatedResponse<SamplePoolDto>

    @POST("sample-pools/")
    suspend fun createSamplePool(
        @Header("Authorization") authorization: String,
        @Body body: CreateSamplePoolRequest
    ): SamplePoolDto

    @PATCH("sample-pools/{id}/")
    suspend fun updateSamplePool(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateSamplePoolRequest
    ): SamplePoolDto

    @DELETE("sample-pools/{id}/")
    suspend fun deleteSamplePool(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("favourite-options/")
    suspend fun listFavouriteMetadataOptions(
        @Header("Authorization") authorization: String,
        @Query("name") name: String?,
        @Query("user_id") userId: Long?,
        @Query("lab_group_id") labGroupId: Long?,
        @Query("is_global") isGlobal: Boolean?,
        @Query("limit") limit: Int = 50
    ): PaginatedResponse<FavouriteMetadataOptionDto>

    @GET
    suspend fun listFavouriteMetadataOptionsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<FavouriteMetadataOptionDto>

    @POST("favourite-options/")
    suspend fun createFavouriteMetadataOption(
        @Header("Authorization") authorization: String,
        @Body body: CreateFavouriteMetadataOptionRequest
    ): FavouriteMetadataOptionDto

    @DELETE("favourite-options/{id}/")
    suspend fun deleteFavouriteMetadataOption(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("schemas/")
    suspend fun listServerSchemas(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int,
        @Query("is_active") isActive: Boolean
    ): PaginatedResponse<ServerSchemaDto>

    @POST("metadata-tables/{id}/reorder_columns_by_schema_async/")
    suspend fun reorderTableColumnsBySchema(
        @Header("Authorization") authorization: String,
        @Path("id") tableId: Long,
        @Body request: ReorderBySchemaRequest
    ): ReorderBySchemaResponse

    @POST("metadata-table-templates/{id}/reorder_columns_by_schema_async/")
    suspend fun reorderTemplateColumnsBySchema(
        @Header("Authorization") authorization: String,
        @Path("id") templateId: Long,
        @Body request: ReorderBySchemaRequest
    ): ReorderBySchemaResponse

    @Multipart
    @POST("metadata-tables/{id}/suggest_column_mapping/")
    suspend fun suggestColumnMapping(
        @Header("Authorization") authorization: String,
        @Path("id") tableId: Long,
        @Part file: MultipartBody.Part,
        @Part("algorithm") algorithm: RequestBody
    ): ResponseBody

    @Multipart
    @POST("metadata-tables/{id}/preview_column_override/")
    suspend fun previewColumnOverride(
        @Header("Authorization") authorization: String,
        @Path("id") tableId: Long,
        @Part file: MultipartBody.Part,
        @Part("column_mapping") columnMapping: RequestBody,
        @Part("update_value") updateValue: RequestBody,
        @Part("update_modifiers") updateModifiers: RequestBody,
        @Part("normalize_ontology") normalizeOntology: RequestBody
    ): ResponseBody

    @Multipart
    @POST("metadata-tables/{id}/commit_column_override/")
    suspend fun commitColumnOverride(
        @Header("Authorization") authorization: String,
        @Path("id") tableId: Long,
        @Part file: MultipartBody.Part,
        @Part("column_mapping") columnMapping: RequestBody,
        @Part("update_value") updateValue: RequestBody,
        @Part("update_modifiers") updateModifiers: RequestBody,
        @Part("normalize_ontology") normalizeOntology: RequestBody
    ): ResponseBody
}
