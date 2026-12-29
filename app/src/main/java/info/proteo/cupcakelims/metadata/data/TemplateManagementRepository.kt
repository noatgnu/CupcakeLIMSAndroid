package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class TemplateManagementRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun api(instanceId: String?): Pair<MetadataApi, String>? {
        val baseUrl = instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl } ?: return null
        val auth = secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) } ?: return null
        return apiClientProvider.metadataApi(baseUrl) to auth
    }

    private suspend fun <T> call(instanceId: String?, block: suspend (MetadataApi, String) -> T): Result<T> {
        val (api, auth) = api(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { block(api, auth) }
    }

    suspend fun editableTableTemplates(instanceId: String?): Result<List<MetadataTableTemplateDto>> = call(instanceId) { api, auth ->
        val all = mutableListOf<MetadataTableTemplateDto>()
        var page = api.listMetadataTableTemplates(auth, null, 100)
        all += page.results
        while (page.next != null) {
            page = api.listMetadataTableTemplatesPage(page.next!!, auth)
            all += page.results
        }
        all.filter { it.canEdit }
    }

    suspend fun tableTemplate(instanceId: String?, id: Long) = call(instanceId) { api, auth -> api.getMetadataTableTemplate(auth, id) }

    suspend fun createBlankTableTemplate(instanceId: String?, name: String, description: String?, labGroupId: Long?) = call(instanceId) { api, auth ->
        api.saveNewMetadataTableTemplate(
            auth,
            SaveMetadataTableTemplateRequest(name, description, labGroupId, if (labGroupId == null) "private" else "group")
        )
    }

    suspend fun createTableTemplateFromSchemas(
        instanceId: String?,
        name: String,
        schemas: List<String>,
        description: String?,
        labGroupId: Long?
    ) = call(instanceId) { api, auth ->
        api.createMetadataTableTemplateFromSchema(auth, CreateTableTemplateFromSchemaRequest(name, schemas, description, labGroupId, if (labGroupId == null) "private" else "group"))
    }

    suspend fun updateTableTemplate(instanceId: String?, id: Long, request: SaveMetadataTableTemplateRequest) = call(instanceId) { api, auth ->
        api.updateMetadataTableTemplate(auth, id, request)
    }

    suspend fun deleteTableTemplate(instanceId: String?, id: Long) = call(instanceId) { api, auth -> api.deleteMetadataTableTemplate(auth, id) }

    suspend fun duplicateTableTemplate(instanceId: String?, id: Long) = call(instanceId) { api, auth ->
        val source = api.getMetadataTableTemplate(auth, id)
        api.duplicateMetadataTableTemplate(
            auth,
            DuplicateMetadataTableTemplateRequest(
                name = "${source.name} (Copy)",
                description = source.description,
                userColumnIds = source.userColumns.orEmpty().map { it.id },
                visibility = "private"
            )
        )
    }

    suspend fun addTemplateColumn(instanceId: String?, templateId: Long, column: TemplateColumnDataRequest, autoReorder: Boolean) =
        call(instanceId) { api, auth ->
            if (autoReorder) {
                api.addTemplateColumnWithAutoReorder(auth, templateId, AddTemplateColumnRequest(column, true)).column
            } else {
                api.addTemplateColumn(auth, templateId, AddTemplateColumnRequest(column, null)).column
            }
        }

    suspend fun removeTemplateColumn(instanceId: String?, templateId: Long, columnId: Long) = call(instanceId) { api, auth ->
        api.removeTemplateColumn(auth, templateId, TemplateColumnIdRequest(columnId))
    }

    suspend fun reorderTemplateColumn(instanceId: String?, templateId: Long, columnId: Long, newPosition: Int) = call(instanceId) { api, auth ->
        api.reorderTemplateColumn(auth, templateId, ReorderTemplateColumnRequest(columnId, newPosition))
    }

    suspend fun duplicateTemplateColumn(instanceId: String?, templateId: Long, column: MetadataColumnDto) = call(instanceId) { api, auth ->
        api.duplicateTemplateColumn(auth, templateId, DuplicateTemplateColumnRequest(column.id, "${column.name} (Copy)")).column
    }

    suspend fun syncTemplateFromSchemas(instanceId: String?, templateId: Long) = call(instanceId) { api, auth ->
        api.syncTemplateFromSchemas(auth, templateId, SyncTemplateFromSchemasRequest(addNew = true, updateExisting = true, removeOrphans = false))
    }

    suspend fun bulkDeleteTemplateColumns(instanceId: String?, templateId: Long, columnIds: List<Long>) = call(instanceId) { api, auth ->
        api.bulkDeleteTemplateColumns(auth, templateId, TemplateColumnIdsRequest(columnIds))
    }

    suspend fun bulkUpdateTemplateStaffOnly(instanceId: String?, templateId: Long, columnIds: List<Long>, staffOnly: Boolean) =
        call(instanceId) { api, auth ->
            api.bulkUpdateTemplateStaffOnly(auth, templateId, BulkUpdateTemplateStaffOnlyRequest(columnIds, staffOnly))
        }

    suspend fun updateColumnSettings(instanceId: String?, columnId: Long, request: UpdateMetadataColumnSettingsRequest) = call(instanceId) { api, auth ->
        api.updateMetadataColumnSettings(auth, columnId, request)
    }

    suspend fun myColumnTemplates(instanceId: String?) = call(instanceId) { api, auth -> api.myColumnTemplates(auth) }

    suspend fun groupedColumnTemplates(instanceId: String?, query: String) = call(instanceId) { api, auth ->
        api.groupedColumnTemplates(auth, query, 20).results
    }

    suspend fun columnTemplateVariants(instanceId: String?, group: GroupedColumnTemplateDto) = call(instanceId) { api, auth ->
        group.schemas.mapNotNull { schema ->
            runCatching { api.searchColumnTemplatesInSchema(auth, group.columnName, schema, 1).results.firstOrNull() }.getOrNull()
        }
    }

    suspend fun saveColumnTemplate(instanceId: String?, id: Long?, request: SaveColumnTemplateRequest) = call(instanceId) { api, auth ->
        if (id == null) api.createColumnTemplate(auth, request) else api.updateColumnTemplate(auth, id, request)
    }

    suspend fun deleteColumnTemplate(instanceId: String?, id: Long) = call(instanceId) { api, auth -> api.deleteColumnTemplate(auth, id) }

    suspend fun columnTemplateShares(instanceId: String?, id: Long) = call(instanceId) { api, auth -> api.columnTemplateShares(auth, id).results }

    suspend fun shareColumnTemplate(instanceId: String?, id: Long, userId: Long, permissionLevel: String) = call(instanceId) { api, auth ->
        api.shareColumnTemplate(auth, id, ShareColumnTemplateRequest(userId, permissionLevel))
    }

    suspend fun unshareColumnTemplate(instanceId: String?, id: Long, userId: Long) = call(instanceId) { api, auth ->
        api.unshareColumnTemplate(auth, id, UnshareColumnTemplateRequest(userId))
    }
}
