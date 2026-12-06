package info.proteo.cupcakelims.ontology.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class OntologyBucket(val typeKey: String, val terms: List<OntologyTerm>)

@Singleton
class OntologyRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun search(
        instanceId: String?,
        text: String,
        enabledTypeKeys: Set<String>,
        matchType: OntologyMatchType,
        limitPerType: Int = 25
    ): List<OntologyBucket> {
        if (text.length < OntologyRegistry.MIN_QUERY_LENGTH) return emptyList()
        val baseUrl = resolveBaseUrl(instanceId) ?: return emptyList()
        val auth = authHeader(instanceId) ?: return emptyList()
        val api = apiClientProvider.ontologyApi(baseUrl)

        val ordered = OntologyRegistry.termTypeKeys.filter { it in enabledTypeKeys }
        return coroutineScope {
            ordered.map { typeKey ->
                async {
                    val terms = runCatching {
                        api.suggest(auth, text, typeKey, limitPerType, matchType.wireValue)
                            .suggestions
                            .map { it.toTerm(typeKey) }
                    }.getOrDefault(emptyList())
                    OntologyBucket(typeKey, terms)
                }
            }.map { it.await() }
                .filter { it.terms.isNotEmpty() }
                .sortedBy { OntologyRegistry.displayName(it.typeKey) }
        }
    }
}
