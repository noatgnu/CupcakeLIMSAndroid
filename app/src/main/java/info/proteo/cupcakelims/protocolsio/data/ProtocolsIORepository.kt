package info.proteo.cupcakelims.protocolsio.data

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
class ProtocolsIORepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private fun notSignedIn(): Result<Nothing> = Result.failure(ApiError.Transport(IOException("Not signed in")))

    suspend fun accountStatus(instanceId: String?): Result<ProtocolsIOAccountStatusDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).accountStatus(auth) }
    }

    suspend fun connectAccount(instanceId: String?, accessToken: String): Result<ProtocolsIOAccountStatusDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall {
            apiClientProvider.protocolsIOApi(baseUrl).connectAccount(auth, ProtocolsIOConnectRequest(accessToken))
        }
    }

    suspend fun disconnectAccount(instanceId: String?): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).disconnectAccount(auth) }
    }

    suspend fun workspaces(instanceId: String?, page: Int = 1): Result<ProtocolsIOPage<ProtocolsIOWorkspaceDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).workspaces(auth, page) }
    }

    suspend fun workspaceItems(instanceId: String?, workspace: String, page: Int = 1): Result<ProtocolsIOPage<ProtocolsIOBrowseItemDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).workspaceItems(auth, workspace, page) }
    }

    suspend fun folderItems(instanceId: String?, folder: String, page: Int = 1): Result<ProtocolsIOPage<ProtocolsIOBrowseItemDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).folderItems(auth, folder, page) }
    }

    suspend fun search(instanceId: String?, text: String, page: Int = 1): Result<ProtocolsIOPage<ProtocolsIOBrowseItemDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).search(auth, text, page) }
    }

    suspend fun exportProtocol(instanceId: String?, protocolServerId: Long, target: String, scalingFactor: Double = 1.0): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall {
            apiClientProvider.protocolsIOApi(baseUrl)
                .exportProtocol(auth, protocolServerId, ProtocolsIOExportProtocolRequest(target, scalingFactor))
                .taskId
        }
    }

    suspend fun exports(instanceId: String?, protocolServerId: Long): Result<List<ProtocolsIOExportDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).exports(auth, protocolServerId) }
    }

    suspend fun exportSession(
        instanceId: String?,
        sessionServerId: Long,
        protocolIds: List<Long>? = null,
        newRuns: Boolean = false,
        folder: String? = null,
        sessionUrl: String? = null
    ): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall {
            apiClientProvider.protocolsIOApi(baseUrl)
                .exportSession(auth, sessionServerId, ProtocolsIOExportSessionRequest(protocolIds, newRuns, folder, sessionUrl))
                .taskId
        }
    }

    suspend fun sessionStatus(instanceId: String?, sessionServerId: Long): Result<List<ProtocolsIOSessionExportStatusEntryDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).sessionStatus(auth, sessionServerId) }
    }

    suspend fun sessionRuns(instanceId: String?, sessionServerId: Long): Result<List<ProtocolsIORunDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return notSignedIn()
        return safeApiCall { apiClientProvider.protocolsIOApi(baseUrl).sessionRuns(auth, sessionServerId) }
    }
}
