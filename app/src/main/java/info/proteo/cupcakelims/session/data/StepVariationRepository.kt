package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StepVariationRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private fun dao(instanceId: String?) = databaseProvider.databaseFor(instanceId).stepVariationDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    fun observeForSession(instanceId: String?, sessionServerId: Long): Flow<List<StepVariationEntity>> =
        dao(instanceId).observeForSession(sessionServerId)

    suspend fun refetch(instanceId: String?, sessionServerId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.success(Unit)
        val auth = authHeader(instanceId) ?: return Result.success(Unit)
        return safeApiCall {
            val api = apiClientProvider.sessionApi(baseUrl)
            val fetched = mutableListOf<StepVariationDto>()
            var page = api.listStepVariations(auth, sessionServerId)
            fetched += page.results
            while (true) {
                val nextUrl = page.next ?: break
                page = api.listStepVariationsPage(nextUrl, auth)
                fetched += page.results
            }
            val dao = dao(instanceId)
            dao.upsertAll(fetched.map { it.toEntity() })
            if (fetched.isEmpty()) {
                dao.deleteAllForSession(sessionServerId)
            } else {
                dao.deleteMissingForSession(sessionServerId, fetched.map { it.id })
            }
        }
    }

    suspend fun create(
        instanceId: String?,
        stepServerId: Long,
        sessionServerId: Long,
        description: String,
        durationSeconds: Int
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
            ?: return Result.failure(IllegalStateException("Variations need a connection to your Cupcake server."))
        val auth = authHeader(instanceId)
            ?: return Result.failure(IllegalStateException("Sign in again to add variations."))
        return safeApiCall {
            apiClientProvider.sessionApi(baseUrl).createStepVariation(
                auth,
                CreateStepVariationRequest(stepServerId, sessionServerId, description, durationSeconds)
            )
        }.mapCatching { dto -> dao(instanceId).upsert(dto.toEntity()) }
    }

    private fun StepVariationDto.toEntity() = StepVariationEntity(
        serverId = id,
        stepServerId = step,
        sessionServerId = session,
        variationDescription = variationDescription,
        variationDuration = variationDuration
    )
}
