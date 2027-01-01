package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataColumnRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun replaceColumnValue(
        instanceId: String?,
        columnId: Long,
        oldValue: String,
        newValue: String,
        updatePools: Boolean
    ): Result<ReplaceColumnValueResponse> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).replaceColumnValue(
                auth,
                columnId,
                ReplaceColumnValueRequest(oldValue, newValue, updatePools)
            )
        }
    }

    suspend fun groupedColumnTemplates(instanceId: String?, search: String): Result<List<GroupedColumnTemplateDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).groupedColumnTemplates(auth, search).results
        }
    }

    suspend fun columnTemplateInSchema(
        instanceId: String?,
        columnName: String,
        columnType: String,
        sourceSchema: String
    ): Result<MetadataColumnTemplateDto?> {
        val lookup = lookup(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { lookup.templateInSchema(columnName, columnType, sourceSchema) }
    }

    suspend fun tableSchemas(instanceId: String?, columns: List<MetadataColumnDto>): Set<String> {
        val lookup = lookup(instanceId) ?: return emptySet()
        return safeApiCall { lookup.tableSchemas(columns) }.getOrDefault(emptySet())
    }

    suspend fun queuedTemplateId(
        instanceId: String?,
        columnName: String,
        columnType: String,
        columns: List<MetadataColumnDto>
    ): Long? {
        val lookup = lookup(instanceId) ?: return null
        return safeApiCall { lookup.queuedTemplateId(columnName, columnType, columns) }.getOrNull()
    }

    private suspend fun lookup(instanceId: String?): ColumnTemplateLookup? {
        val baseUrl = resolveBaseUrl(instanceId) ?: return null
        val auth = authHeader(instanceId) ?: return null
        return ColumnTemplateLookup.from(apiClientProvider.metadataApi(baseUrl), auth)
    }
}

fun replaceValueSummary(response: ReplaceColumnValueResponse): String {
    val parts = buildList {
        if (response.defaultValueUpdated) add("default value updated")
        if (response.modifiersMerged > 0) add("${response.modifiersMerged} override(s) merged")
        if (response.modifiersDeleted > 0) add("${response.samplesRevertedToDefault} sample(s) reverted to default")
        if (response.poolColumnsUpdated > 0) add("${response.poolColumnsUpdated} pool column(s) updated")
    }
    return if (parts.isEmpty()) "No matching values were found." else parts.joinToString(", ") + "."
}

fun canApplyReplacement(oldValue: String, newValue: String): Boolean =
    oldValue.isNotEmpty() && newValue.isNotEmpty() && oldValue != newValue

enum class StaffOnlyFilter { ALL, USER, STAFF }

fun canEditMetadataColumn(
    canEditTable: Boolean,
    readonly: Boolean,
    staffOnly: Boolean,
    canEditStaffOnly: Boolean
): Boolean {
    if (!canEditTable || readonly) return false
    return !staffOnly || canEditStaffOnly
}

fun filterByStaffOnly(columns: List<MetadataColumnDto>, filter: StaffOnlyFilter): List<MetadataColumnDto> =
    when (filter) {
        StaffOnlyFilter.ALL -> columns
        StaffOnlyFilter.USER -> columns.filter { !it.staffOnly }
        StaffOnlyFilter.STAFF -> columns.filter { it.staffOnly }
    }
