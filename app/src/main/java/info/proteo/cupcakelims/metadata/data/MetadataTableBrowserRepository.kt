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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class MetadataTableSearchFilters(
    val search: String = "",
    val labGroupId: Long? = null,
    val showShared: Boolean = false,
    val adminView: Boolean = false,
    val columnName: String = "",
    val columnValue: String = "",
    val columnType: String = "",
    val exactColumnMatch: Boolean = false
) {
    fun query(limit: Int, offset: Int): Map<String, String> = buildMap {
        put("limit", limit.toString())
        put("offset", offset.toString())
        search.trim().takeIf { it.isNotEmpty() }?.let { put("search", it) }
        labGroupId?.let { put("lab_group_id", it.toString()) }
        if (showShared) put("show_shared", "true")
        if (adminView) put("admin_view", "true")
        columnName.trim().takeIf { it.isNotEmpty() }?.let { put("column_name", it) }
        columnValue.trim().takeIf { it.isNotEmpty() }?.let { put("column_value", it) }
        columnType.trim().takeIf { it.isNotEmpty() }?.let { put("column_type", it) }
        if (listOf(columnName, columnValue, columnType).any { it.isNotBlank() }) {
            put("column_match", if (exactColumnMatch) "exact" else "contains")
        }
    }
}

data class MetadataTablePage(val count: Int, val results: List<MetadataTableListItemDto>)

sealed interface MetadataTableUpdateOutcome {
    data object Saved : MetadataTableUpdateOutcome
    data class NeedsSampleCountConfirmation(val message: String) : MetadataTableUpdateOutcome
}

class MetadataTableBrowserRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun api(instanceId: String?): Pair<MetadataApi, String>? {
        val baseUrl = instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl } ?: return null
        val auth = secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) } ?: return null
        return apiClientProvider.metadataApi(baseUrl) to auth
    }

    private fun notSignedIn(): ApiError = ApiError.Transport(IOException("Not signed in"))

    suspend fun search(instanceId: String?, filters: MetadataTableSearchFilters, limit: Int, offset: Int): Result<MetadataTablePage> {
        val (api, auth) = api(instanceId) ?: return Result.failure(notSignedIn())
        return safeApiCall {
            val page = api.listMetadataTables(auth, filters.query(limit, offset))
            MetadataTablePage(page.count, page.results)
        }
    }

    suspend fun visibleTableTemplates(instanceId: String?): Result<List<MetadataTableTemplateDto>> {
        val (api, auth) = api(instanceId) ?: return Result.failure(notSignedIn())
        return safeApiCall {
            val all = mutableListOf<MetadataTableTemplateDto>()
            var page = api.listMetadataTableTemplates(auth, null, 100)
            all += page.results
            while (page.next != null) {
                page = api.listMetadataTableTemplatesPage(page.next!!, auth)
                all += page.results
            }
            all.sortedBy { it.name.lowercase() }
        }
    }

    suspend fun createTableFromTemplate(instanceId: String?, request: CreateTableFromTemplateRequest): Result<MetadataTableDto> {
        val (api, auth) = api(instanceId) ?: return Result.failure(notSignedIn())
        return safeApiCall { api.createTableFromTemplate(auth, request) }
    }

    suspend fun update(instanceId: String?, tableId: Long, request: UpdateMetadataTableRequest): Result<MetadataTableUpdateOutcome> {
        val (api, auth) = api(instanceId) ?: return Result.failure(notSignedIn())
        val result = safeApiCall { api.updateMetadataTable(auth, tableId, request) }
        val error = result.exceptionOrNull()
        if (error is ApiError.Http && error.status == 400 && request.sampleCountConfirmed != true) {
            confirmationMessage(error.body)?.let { return Result.success(MetadataTableUpdateOutcome.NeedsSampleCountConfirmation(it)) }
        }
        return result.map { MetadataTableUpdateOutcome.Saved }
    }

    suspend fun delete(instanceId: String?, tableId: Long): Result<Unit> {
        val (api, auth) = api(instanceId) ?: return Result.failure(notSignedIn())
        return safeApiCall { api.deleteMetadataTable(auth, tableId) }
    }

    private fun confirmationMessage(body: String): String? {
        val details = runCatching {
            (Json.parseToJsonElement(body) as? JsonObject)?.get("sample_count_confirmation_details") as? JsonObject
        }.getOrNull() ?: return null
        val current = details["current_sample_count"]?.jsonPrimitive?.intOrNull
        val new = details["new_sample_count"]?.jsonPrimitive?.intOrNull
        return if (current != null && new != null) {
            "Reducing the sample count from $current to $new removes the values in samples ${new + 1} to $current."
        } else {
            "Reducing the sample count removes the values in the samples past the new count."
        }
    }
}
