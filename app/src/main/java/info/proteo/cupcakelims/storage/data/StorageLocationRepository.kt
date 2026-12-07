package info.proteo.cupcakelims.storage.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageLocationRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository
) {
    private fun locationDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).storageLocationDao()

    fun observeChildren(instanceId: String?, parentId: Long?): Flow<List<StorageLocationEntity>> =
        locationDao(instanceId).observeChildren(parentId)

    fun observeAll(instanceId: String?): Flow<List<StorageLocationEntity>> =
        locationDao(instanceId).observeAll()

    suspend fun getAll(instanceId: String?): List<StorageLocationEntity> =
        locationDao(instanceId).getAll()

    suspend fun getLocation(instanceId: String?, serverId: Long): StorageLocationEntity? =
        locationDao(instanceId).getByServerId(serverId)

    suspend fun baseUrl(instanceId: String?): String? = resolveBaseUrl(instanceId)

    suspend fun breadcrumb(instanceId: String?, serverId: Long?): String? {
        var current = resolveLocation(instanceId, serverId ?: return null) ?: return null
        val names = mutableListOf(current.name)
        val visited = mutableSetOf(current.serverId)
        while (true) {
            val parentId = current.parentId ?: break
            if (!visited.add(parentId)) break
            val parent = resolveLocation(instanceId, parentId) ?: break
            names.add(parent.name)
            current = parent
        }
        return names.asReversed().joinToString(" › ")
    }

    private suspend fun resolveLocation(instanceId: String?, serverId: Long): StorageLocationEntity? {
        val dao = locationDao(instanceId)
        dao.getByServerId(serverId)?.let { return it }
        val baseUrl = resolveBaseUrl(instanceId) ?: return null
        val auth = authHeader(instanceId) ?: return null
        return safeApiCall {
            apiClientProvider.storageLocationApi(baseUrl).getLocation(auth, serverId)
        }.fold(
            onSuccess = { dto -> dtoToEntity(dto).also { dao.upsert(it) } },
            onFailure = { null }
        )
    }

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private fun dtoToEntity(dto: StorageLocationDto) = StorageLocationEntity(
        serverId = dto.id,
        name = dto.objectName,
        objectType = dto.objectType,
        description = dto.objectDescription,
        parentId = dto.storedAt,
        parentName = dto.storedAtName,
        canDelete = dto.canDelete,
        userUsername = dto.userUsername,
        accessLabGroupsCsv = CupcakeScanPayloadParser.formatIdCsv(dto.accessLabGroups),
        pngBase64 = dto.pngBase64
    )

    suspend fun createLocation(
        instanceId: String?,
        name: String,
        objectType: String,
        description: String?,
        parentId: Long?
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.storageLocationApi(baseUrl)
                .createLocation(auth, CreateStorageLocationRequest(name, objectType, description, parentId))
        }
        return result.fold(
            onSuccess = { dto -> locationDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateLocation(
        instanceId: String?,
        serverId: Long,
        name: String,
        objectType: String,
        description: String?,
        parentId: Long?
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.storageLocationApi(baseUrl)
                .updateLocation(auth, serverId, CreateStorageLocationRequest(name, objectType, description, parentId))
        }
        return result.fold(
            onSuccess = { dto -> locationDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateLocationAccess(
        instanceId: String?,
        serverId: Long,
        accessLabGroups: List<Long>
    ): Result<Unit> {
        val existing = locationDao(instanceId).getByServerId(serverId)
        if (existing != null) {
            locationDao(instanceId).upsert(
                existing.copy(accessLabGroupsCsv = CupcakeScanPayloadParser.formatIdCsv(accessLabGroups))
            )
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS, serverId.toString())
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.storageLocationApi(baseUrl)
                .updateLocationAccess(auth, serverId, UpdateStorageLocationAccessRequest(accessLabGroups))
        }
        return result.fold(
            onSuccess = { dto -> locationDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS, serverId.toString())
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyUpdatedLocationAccess(instanceId: String?, serverId: Long) {
        val dao = locationDao(instanceId)
        val entity = dao.getByServerId(serverId) ?: return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val accessGroups = CupcakeScanPayloadParser.parseIdCsv(entity.accessLabGroupsCsv)
        val dto = apiClientProvider.storageLocationApi(baseUrl)
            .updateLocationAccess(auth, serverId, UpdateStorageLocationAccessRequest(accessGroups))
        dao.upsert(dtoToEntity(dto))
    }

    suspend fun refetchChildren(instanceId: String?, parentId: Long?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.storageLocationApi(baseUrl)

        val allLocations = mutableListOf<StorageLocationDto>()
        var page = if (parentId == null) api.listRootLocations(auth) else api.listChildLocations(auth, parentId)
        allLocations += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listLocationsPage(nextUrl, auth)
            allLocations += page.results
        }

        val dao = locationDao(instanceId)
        val seenServerIds = allLocations.map { it.id }.toSet()
        for (dto in allLocations) {
            dao.upsert(dtoToEntity(dto))
        }
        val stale = dao.childServerIds(parentId).filter { it !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByServerIds(stale)
    }
}
