package info.proteo.cupcakelims.auth.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.accountFor
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val instanceRepository: InstanceRepository
) {
    suspend fun signIn(
        instanceId: String?,
        baseUrl: String,
        username: String,
        password: String,
        deviceLabel: String
    ): Result<Unit> = safeApiCall {
        val api = apiClientProvider.authApi(baseUrl)
        val login = api.login(LoginRequest(username = username, password = password))
        completeSignIn(instanceId, baseUrl, api, login, deviceLabel, typedUsername = username)
    }

    suspend fun completeOrcidSignIn(
        instanceId: String?,
        baseUrl: String,
        authCode: String,
        deviceLabel: String
    ): Result<Unit> = safeApiCall {
        val api = apiClientProvider.authApi(baseUrl)
        val login = api.exchangeAuthCode(ExchangeAuthCodeRequest(authCode = authCode))
        completeSignIn(instanceId, baseUrl, api, login, deviceLabel, typedUsername = null)
    }

    fun orcidLoginUrl(baseUrl: String): String {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return "${normalized}auth/orcid/login/?client_type=mobile"
    }

    suspend fun signOut(instanceId: String?) {
        revokeDeviceToken(instanceId)
        secureTokenStore.clear(instanceId)
        databaseProvider.databaseFor(instanceId).instanceMetadataDao().clear()
    }

    suspend fun revokeDeviceToken(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val token = secureTokenStore.deviceToken(instanceId) ?: return
        runCatching { apiClientProvider.authApi(baseUrl).revokeDeviceToken(token) }
    }

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun updateProfile(
        instanceId: String?,
        firstName: String?,
        lastName: String?,
        email: String?,
        currentPassword: String?
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.authApi(baseUrl).updateProfile(
                auth, UpdateProfileRequest(firstName, lastName, email, currentPassword)
            )
        }
        return result.fold(
            onSuccess = { response ->
                val dao = databaseProvider.databaseFor(instanceId).instanceMetadataDao()
                dao.get()?.let { current ->
                    dao.upsert(
                        current.copy(
                            username = response.user.username,
                            email = response.user.email,
                            firstName = response.user.firstName,
                            lastName = response.user.lastName
                        )
                    )
                }
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun changePassword(
        instanceId: String?,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.authApi(baseUrl).changePassword(
                auth, ChangePasswordRequest(currentPassword, newPassword, confirmPassword)
            )
        }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun fetchDeviceTokens(instanceId: String?, offset: Int, limit: Int): Result<PaginatedResponse<DeviceTokenDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.authApi(baseUrl).listDeviceTokens(auth, limit, offset) }
    }

    suspend fun createDeviceTokenForAccount(
        instanceId: String?,
        label: String,
        description: String?,
        permission: String
    ): Result<DeviceTokenDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.authApi(baseUrl).createDeviceToken(auth, DeviceTokenCreateRequest(label, description, permission))
        }
    }

    suspend fun rotateDeviceToken(instanceId: String?, tokenId: Long): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.authApi(baseUrl).rotateDeviceToken(auth, tokenId).token }
    }

    suspend fun toggleDeviceToken(instanceId: String?, tokenId: Long): Result<Boolean> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.authApi(baseUrl).toggleDeviceToken(auth, tokenId).enabled }
    }

    suspend fun deleteDeviceToken(instanceId: String?, tokenId: Long, tokenValue: String): Result<Boolean> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.authApi(baseUrl).deleteDeviceToken(auth, tokenId) }
        return result.fold(
            onSuccess = {
                val isCurrentDevice = tokenValue == secureTokenStore.deviceToken(instanceId)
                if (isCurrentDevice) {
                    secureTokenStore.clear(instanceId)
                    databaseProvider.databaseFor(instanceId).instanceMetadataDao().clear()
                }
                Result.success(isCurrentDevice)
            },
            onFailure = { Result.failure(it) }
        )
    }

    private suspend fun completeSignIn(
        instanceId: String?,
        baseUrl: String,
        api: AuthApi,
        login: LoginResponse,
        deviceLabel: String,
        typedUsername: String?
    ) {
        val deviceToken = api.createDeviceToken(
            authorization = AuthHeaders.bearer(login.accessToken),
            body = DeviceTokenCreateRequest(label = deviceLabel)
        )
        val targetId = instanceId?.let { selectedId ->
            resolveAccountInstance(selectedId, baseUrl, login.user, typedUsername).id
        }
        val replacedToken = secureTokenStore.deviceToken(targetId)
        secureTokenStore.save(targetId, deviceToken.token)
        if (replacedToken != null && replacedToken != deviceToken.token) {
            runCatching { api.revokeDeviceToken(replacedToken) }
        }

        databaseProvider.databaseFor(targetId).instanceMetadataDao().upsert(
            InstanceMetadataEntity(
                currentUserId = login.user.id,
                isStaff = login.user.isStaff,
                baseUrlString = baseUrl,
                username = login.user.username,
                email = login.user.email,
                firstName = login.user.firstName,
                lastName = login.user.lastName
            )
        )

        if (targetId != null) {
            knownInstanceStore.instances.first().firstOrNull { it.id == targetId }?.let { current ->
                knownInstanceStore.addOrUpdate(
                    current.copy(
                        lastUsername = login.user.username,
                        lastSignedInAtEpochMillis = System.currentTimeMillis(),
                        userId = login.user.id
                    )
                )
                if (targetId != instanceId) {
                    instanceRepository.switchToInstance(current)
                }
            }
        }
    }

    private suspend fun resolveAccountInstance(
        selectedId: String,
        baseUrl: String,
        user: AuthUserDto,
        typedUsername: String?
    ): KnownInstance {
        val known = knownInstanceStore.instances.first()
        val usernames = listOfNotNull(typedUsername, user.username)
        known.accountFor(baseUrl, user.id, usernames, preferredId = selectedId)?.let { return it }
        val selected = known.firstOrNull { it.id == selectedId }
        val created = KnownInstance(
            id = UUID.randomUUID().toString(),
            label = selected?.label ?: baseUrl,
            baseUrl = baseUrl
        )
        knownInstanceStore.addOrUpdate(created)
        return created
    }
}

internal suspend fun AuthApi.revokeDeviceToken(token: String) {
    val auth = AuthHeaders.deviceToken(token)
    var offset = 0
    while (true) {
        val page = listDeviceTokens(auth, limit = 100, offset = offset)
        val match = page.results.firstOrNull { it.token == token }
        if (match != null) {
            deleteDeviceToken(auth, match.id)
            return
        }
        offset += page.results.size
        if (page.next == null || page.results.isEmpty()) return
    }
}
