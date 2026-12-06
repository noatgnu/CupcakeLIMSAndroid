package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FavouriteMetadataOptionRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun currentUserId(instanceId: String?): Long? =
        instanceId?.let { databaseProvider.databaseFor(it).instanceMetadataDao().get()?.currentUserId }

    suspend fun fetchPersonalFavourites(instanceId: String?, columnName: String, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val userId = currentUserId(instanceId) ?: return Result.success(emptyList())
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = columnName, userId = userId, labGroupId = null, isGlobal = null, limit = limit)
                .results
        }
    }

    suspend fun fetchLabGroupFavourites(instanceId: String?, columnName: String, labGroupId: Long, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = columnName, userId = null, labGroupId = labGroupId, isGlobal = null, limit = limit)
                .results
        }
    }

    suspend fun fetchGlobalFavourites(instanceId: String?, columnName: String, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = columnName, userId = null, labGroupId = null, isGlobal = true, limit = limit)
                .results
        }
    }

    suspend fun createFavourite(
        instanceId: String?,
        name: String,
        type: String,
        value: String,
        displayValue: String?,
        labGroupId: Long?,
        isGlobal: Boolean
    ): Result<FavouriteMetadataOptionDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).createFavouriteMetadataOption(
                auth,
                CreateFavouriteMetadataOptionRequest(name, type, value, displayValue, labGroupId, isGlobal)
            )
        }
    }

    suspend fun deleteFavourite(instanceId: String?, id: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.metadataApi(baseUrl).deleteFavouriteMetadataOption(auth, id) }
    }

    suspend fun fetchAllPersonalFavourites(instanceId: String?, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val userId = currentUserId(instanceId) ?: return Result.success(emptyList())
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = null, userId = userId, labGroupId = null, isGlobal = null, limit = limit)
                .results
        }
    }

    suspend fun fetchAllLabGroupFavourites(instanceId: String?, labGroupId: Long, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = null, userId = null, labGroupId = labGroupId, isGlobal = null, limit = limit)
                .results
        }
    }

    suspend fun fetchAllGlobalFavourites(instanceId: String?, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl)
                .listFavouriteMetadataOptions(auth, name = null, userId = null, labGroupId = null, isGlobal = true, limit = limit)
                .results
        }
    }
}
