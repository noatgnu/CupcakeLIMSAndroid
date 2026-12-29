package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

data class OverrideFile(val name: String, val bytes: ByteArray)

@Singleton
class MetadataToolsRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private val textPlain = "text/plain".toMediaType()

    private suspend fun <T> call(instanceId: String?, block: suspend (MetadataApi, String) -> T): Result<T> {
        val baseUrl = instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }
        val auth = secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { block(apiClientProvider.metadataApi(baseUrl), auth) }
    }

    private fun filePart(file: OverrideFile): MultipartBody.Part {
        val type = when {
            file.name.endsWith(".xlsx", true) -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            file.name.endsWith(".xls", true) -> "application/vnd.ms-excel"
            file.name.endsWith(".csv", true) -> "text/csv"
            else -> "text/tab-separated-values"
        }
        return MultipartBody.Part.createFormData("file", file.name, file.bytes.toRequestBody(type.toMediaType()))
    }

    suspend fun serverSchemas(instanceId: String?): Result<List<ServerSchemaDto>> = call(instanceId) { api, auth ->
        api.listServerSchemas(auth, 200, true).results
    }

    suspend fun reorderTableBySchema(instanceId: String?, tableId: Long, schemaIds: List<Long>): Result<ReorderBySchemaResponse> =
        call(instanceId) { api, auth -> api.reorderTableColumnsBySchema(auth, tableId, ReorderBySchemaRequest(schemaIds)) }

    suspend fun reorderTemplateBySchema(instanceId: String?, templateId: Long, schemaIds: List<Long>): Result<ReorderBySchemaResponse> =
        call(instanceId) { api, auth -> api.reorderTemplateColumnsBySchema(auth, templateId, ReorderBySchemaRequest(schemaIds)) }

    suspend fun suggestColumnMapping(
        instanceId: String?,
        tableId: Long,
        file: OverrideFile,
        algorithm: ColumnOverrideAlgorithm
    ): Result<ColumnOverrideSuggestion> = call(instanceId) { api, auth ->
        val body = api.suggestColumnMapping(auth, tableId, filePart(file), algorithm.wireValue.toRequestBody(textPlain))
        columnOverrideJson.decodeFromString(ColumnOverrideSuggestion.serializer(), body.string())
    }

    suspend fun previewColumnOverride(
        instanceId: String?,
        tableId: Long,
        file: OverrideFile,
        mapping: ColumnOverrideMapping,
        options: ColumnOverrideOptions
    ): Result<ColumnOverridePreview> = call(instanceId) { api, auth ->
        val body = api.previewColumnOverride(
            auth, tableId, filePart(file),
            mapping.toWire().toRequestBody(textPlain),
            options.updateValue.toString().toRequestBody(textPlain),
            options.updateModifiers.toString().toRequestBody(textPlain),
            "false".toRequestBody(textPlain)
        )
        columnOverrideJson.decodeFromString(ColumnOverridePreview.serializer(), body.string())
    }

    suspend fun commitColumnOverride(
        instanceId: String?,
        tableId: Long,
        file: OverrideFile,
        mapping: ColumnOverrideMapping,
        options: ColumnOverrideOptions
    ): Result<ColumnOverrideCommitResult> = call(instanceId) { api, auth ->
        val body = api.commitColumnOverride(
            auth, tableId, filePart(file),
            mapping.toWire().toRequestBody(textPlain),
            options.updateValue.toString().toRequestBody(textPlain),
            options.updateModifiers.toString().toRequestBody(textPlain),
            options.normalizeOntology.toString().toRequestBody(textPlain)
        )
        columnOverrideJson.decodeFromString(ColumnOverrideCommitResult.serializer(), body.string())
    }
}
