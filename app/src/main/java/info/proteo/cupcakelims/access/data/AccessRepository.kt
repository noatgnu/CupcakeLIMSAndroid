package info.proteo.cupcakelims.access.data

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
class AccessRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private suspend fun <T> withApi(
        instanceId: String?,
        block: suspend (AccessApi, String) -> T
    ): Result<T> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { block(apiClientProvider.accessApi(baseUrl), auth) }
    }

    suspend fun loadAccess(instanceId: String?, target: AccessTarget): Result<AccessState> =
        withApi(instanceId) { api, auth ->
            val dto = when (target) {
                is AccessTarget.Protocol -> api.getProtocolAccess(auth, target.serverId)
                is AccessTarget.Session -> api.getSessionAccess(auth, target.serverId)
            }
            dto.toAccessState()
        }

    suspend fun updateAccess(
        instanceId: String?,
        target: AccessTarget,
        request: UpdateAccessRequest
    ): Result<AccessState> =
        withApi(instanceId) { api, auth ->
            val dto = when (target) {
                is AccessTarget.Protocol -> api.updateProtocolAccess(auth, target.serverId, request)
                is AccessTarget.Session -> api.updateSessionAccess(auth, target.serverId, request)
            }
            dto.toAccessState()
        }

    suspend fun searchUsers(instanceId: String?, query: String): List<UserDto> {
        if (query.isBlank()) return emptyList()
        return withApi(instanceId) { api, auth -> api.searchUsers(auth, query).results }
            .getOrDefault(emptyList())
    }
}

fun AccessResponseDto.toAccessState(): AccessState = AccessState(
    ownerUsername = ownerUsername,
    editors = buildGrantees(editors, editorsUsernames),
    viewers = buildGrantees(viewers, viewersUsernames)
)
