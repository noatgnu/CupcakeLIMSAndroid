package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.ontology.data.ColumnTemplateStore
import info.proteo.cupcakelims.ontology.data.OfflineOntologyQuery
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.SdrfOntologyMapping
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologySuggestionDto
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataOntologySuggester @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val offlineOntologySearch: OfflineOntologySearch,
    private val columnTemplateStore: ColumnTemplateStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun resolveOntologyConfig(
        columnName: String,
        explicitOntologyType: String?
    ): SdrfColumnOntologyConfig? {
        val defaultConfig = SdrfColumnOntologyMapping.defaultConfig(columnName)
        if (!explicitOntologyType.isNullOrBlank()) {
            val customFilters = if (defaultConfig?.ontologyType == explicitOntologyType) {
                defaultConfig.customFiltersJson
            } else {
                null
            }
            return SdrfColumnOntologyConfig(explicitOntologyType, customFilters)
        }
        val trimmedName = columnName.trim()
        if (trimmedName.length >= 3) {
            val offlineTemplate = columnTemplateStore.search(trimmedName, limit = 10)
                .firstOrNull { it.columnName.equals(trimmedName, ignoreCase = true) }
            val templateType = offlineTemplate?.ontologyType?.takeIf { it.isNotBlank() }
            if (templateType != null) return SdrfColumnOntologyConfig(templateType)
        }
        return defaultConfig
    }

    suspend fun suggest(
        instanceId: String?,
        columnId: Long?,
        columnName: String,
        explicitOntologyType: String?,
        query: String,
        matchType: OntologyMatchType = OntologyMatchType.CONTAINS,
        limit: Int = 10
    ): List<MetadataValueSuggestion> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val config = resolveOntologyConfig(columnName, explicitOntologyType) ?: return emptyList()

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl != null && auth != null) {
            val online = runCatching {
                var dtos: List<OntologySuggestionDto> = emptyList()
                if (columnId != null && columnId > 0 && !explicitOntologyType.isNullOrBlank()) {
                    val searchType = if (matchType == OntologyMatchType.STARTS_WITH) "istartswith" else "icontains"
                    dtos = apiClientProvider.metadataApi(baseUrl)
                        .columnOntologySuggestions(auth, columnId, trimmed, limit, searchType)
                        .suggestions
                }
                if (dtos.isEmpty()) {
                    dtos = apiClientProvider.ontologyApi(baseUrl)
                        .suggest(auth, trimmed, config.ontologyType, limit, matchType.wireValue, config.customFiltersJson)
                        .suggestions
                }
                dtos.map { it.toSuggestion() }
            }
            if (online.isSuccess) {
                return online.getOrDefault(emptyList())
            }
        }

        val query = OfflineOntologyQuery(config.ontologyType, SdrfOntologyMapping.termType(config.customFiltersJson, config.ontologyType))
        return offlineOntologySearch.search(trimmed, listOf(query), matchType, limit)[query].orEmpty()
            .map { it.toSuggestion() }
    }

    private fun OntologySuggestionDto.toSuggestion(): MetadataValueSuggestion {
        val display = displayName?.takeIf { it.isNotBlank() } ?: value?.takeIf { it.isNotBlank() } ?: id
        val dataName = (fullData?.get("name") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val dataAccession = (fullData?.get("accession") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val formatted = SdrfColumnOntologyMapping.formatSuggestionValue(display, dataName, dataAccession)
        return MetadataValueSuggestion(
            id = id,
            displayName = display,
            accession = dataAccession,
            description = description?.takeIf { it.isNotBlank() && it != display },
            formattedValue = formatted
        )
    }

    private fun OntologyTerm.toSuggestion(): MetadataValueSuggestion {
        val isSpecies = typeKey == "species"
        val resolvedAccession = if (isSpecies) null else accession?.takeIf { it.isNotBlank() }
        val resolvedName = if (isSpecies) null else title
        val formatted = SdrfColumnOntologyMapping.formatSuggestionValue(title, resolvedName, resolvedAccession)
        return MetadataValueSuggestion(
            id = id,
            displayName = title,
            accession = resolvedAccession,
            description = definition?.takeIf { it.isNotBlank() && it != title },
            formattedValue = formatted
        )
    }
}
