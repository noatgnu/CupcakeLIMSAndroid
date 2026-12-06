package info.proteo.cupcakelims.vocabulary.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VocabularyRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun listVocabularies(
        instanceId: String?,
        provider: String? = null,
        search: String? = null,
        limit: Int = 50,
        offset: Int = 0
    ): Result<PaginatedResponse<VocabularyDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.vocabularyApi(baseUrl)
                .listVocabularies(auth, provider, null, null, search, limit, offset)
        }
    }

    suspend fun listVocabularyTerms(
        instanceId: String?,
        vocabularyKey: String,
        search: String? = null,
        limit: Int = 50,
        offset: Int = 0
    ): Result<PaginatedResponse<VocabularyTermDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.vocabularyApi(baseUrl)
                .listVocabularyTerms(auth, vocabularyKey, search, false, limit, offset)
        }
    }
}
