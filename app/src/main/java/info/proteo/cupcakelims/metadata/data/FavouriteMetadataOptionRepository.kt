package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue
import kotlinx.coroutines.flow.first

@Singleton
class FavouriteMetadataOptionRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val outboxRepository: OutboxRepository
) {
    private fun dao(instanceId: String?) = databaseProvider.databaseFor(instanceId).favouriteMetadataOptionDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun currentUserId(instanceId: String?): Long? =
        instanceId?.let { databaseProvider.databaseFor(it).instanceMetadataDao().get()?.currentUserId }

    suspend fun fetchPersonalFavourites(instanceId: String?, columnName: String, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> {
        val userId = currentUserId(instanceId) ?: return Result.success(emptyList())
        return fetchScope(instanceId, columnName = columnName, userId = userId, labGroupId = null, isGlobal = false, limit = limit)
    }

    suspend fun fetchLabGroupFavourites(instanceId: String?, columnName: String, labGroupId: Long, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> =
        fetchScope(instanceId, columnName = columnName, userId = null, labGroupId = labGroupId, isGlobal = false, limit = limit)

    suspend fun fetchGlobalFavourites(instanceId: String?, columnName: String, limit: Int = 50): Result<List<FavouriteMetadataOptionDto>> =
        fetchScope(instanceId, columnName = columnName, userId = null, labGroupId = null, isGlobal = true, limit = limit)

    suspend fun fetchAllPersonalFavourites(instanceId: String?, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> {
        val userId = currentUserId(instanceId) ?: return Result.success(emptyList())
        return fetchScope(instanceId, columnName = null, userId = userId, labGroupId = null, isGlobal = false, limit = limit)
    }

    suspend fun fetchAllLabGroupFavourites(instanceId: String?, labGroupId: Long, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> =
        fetchScope(instanceId, columnName = null, userId = null, labGroupId = labGroupId, isGlobal = false, limit = limit)

    suspend fun fetchAllGlobalFavourites(instanceId: String?, limit: Int = 100): Result<List<FavouriteMetadataOptionDto>> =
        fetchScope(instanceId, columnName = null, userId = null, labGroupId = null, isGlobal = true, limit = limit)

    private suspend fun fetchScope(
        instanceId: String?,
        columnName: String?,
        userId: Long?,
        labGroupId: Long?,
        isGlobal: Boolean,
        limit: Int
    ): Result<List<FavouriteMetadataOptionDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return Result.success(readCached(instanceId, columnName, userId, labGroupId, isGlobal))
        }
        val result = safeApiCall {
            val api = apiClientProvider.metadataApi(baseUrl)
            readAllFavouritePages(
                first = {
                    api.listFavouriteMetadataOptions(
                        auth,
                        name = columnName,
                        userId = userId,
                        labGroupId = labGroupId,
                        isGlobal = if (isGlobal) true else null,
                        limit = limit
                    )
                },
                next = { url -> api.listFavouriteMetadataOptionsPage(url, auth) }
            )
        }
        return result.fold(
            onSuccess = { dtos ->
                reconcileScope(instanceId, dtos, columnName, userId, labGroupId, isGlobal)
                Result.success(readCached(instanceId, columnName, userId, labGroupId, isGlobal))
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    Result.success(readCached(instanceId, columnName, userId, labGroupId, isGlobal))
                } else {
                    Result.failure(error)
                }
            }
        )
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
        val userId = if (!isGlobal && labGroupId == null) currentUserId(instanceId) else null
        val entity = FavouriteMetadataOptionEntity(
            clientId = UUID.randomUUID().toString(),
            serverId = null,
            name = name,
            type = type,
            value = value,
            displayValue = displayValue,
            userId = userId,
            labGroupId = labGroupId,
            isGlobal = isGlobal
        )
        dao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION, entity.clientId)
            return Result.success(entity.toDto())
        }

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).createFavouriteMetadataOption(
                auth,
                CreateFavouriteMetadataOptionRequest(name, type, value, displayValue, labGroupId, isGlobal)
            )
        }.fold(
            onSuccess = { dto ->
                dao(instanceId).upsert(
                    entity.copy(
                        serverId = dto.id,
                        name = dto.name,
                        type = dto.type,
                        value = dto.value,
                        displayValue = dto.displayValue,
                        userUsername = dto.userUsername,
                        labGroupName = dto.labGroupName,
                        isGlobal = dto.isGlobal
                    )
                )
                Result.success(dto)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION, entity.clientId)
                    Result.success(entity.toDto())
                } else {
                    dao(instanceId).deleteByClientId(entity.clientId)
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedFavourite(instanceId: String?, clientId: String) {
        val local = dao(instanceId).getByClientId(clientId) ?: return
        if (local.serverId != null || local.pendingDeletion) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val dto = apiClientProvider.metadataApi(baseUrl).createFavouriteMetadataOption(
            auth,
            CreateFavouriteMetadataOptionRequest(
                name = local.name,
                type = local.type,
                value = local.value ?: "",
                displayValue = local.displayValue,
                labGroup = local.labGroupId,
                isGlobal = local.isGlobal
            )
        )
        dao(instanceId).upsert(
            local.copy(
                serverId = dto.id,
                name = dto.name,
                type = dto.type,
                value = dto.value,
                displayValue = dto.displayValue,
                userUsername = dto.userUsername,
                labGroupName = dto.labGroupName,
                isGlobal = dto.isGlobal
            )
        )
    }

    suspend fun deleteFavourite(instanceId: String?, id: Long): Result<Unit> {
        val tableDao = dao(instanceId)
        val matched = if (id > 0) {
            tableDao.getByServerId(id)
        } else {
            tableDao.getAll().firstOrNull { it.serverId == null && syntheticIdFor(it.clientId) == id }
        }
        if (matched != null && matched.serverId == null) {
            tableDao.deleteByClientId(matched.clientId)
            outboxRepository.cancelPendingFor(instanceId, matched.clientId)
            return Result.success(Unit)
        }
        val targetClientId = matched?.clientId ?: UUID.randomUUID().toString()
        if (matched != null) {
            tableDao.upsert(matched.copy(pendingDeletion = true))
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION, targetClientId, id.toString())
            return Result.success(Unit)
        }
        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).deleteFavouriteMetadataOption(auth, id)
        }.fold(
            onSuccess = {
                tableDao.deleteByServerId(id)
                Result.success(Unit)
            },
            onFailure = { error ->
                when {
                    error is ApiError.Http && error.status == 404 -> {
                        tableDao.deleteByServerId(id)
                        Result.success(Unit)
                    }
                    error is ApiError.Transport -> {
                        outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION, targetClientId, id.toString())
                        Result.success(Unit)
                    }
                    else -> {
                        if (matched != null) tableDao.upsert(matched.copy(pendingDeletion = false))
                        Result.failure(error)
                    }
                }
            }
        )
    }

    suspend fun syncDeletedFavourite(instanceId: String?, serverId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val result = safeApiCall {
            apiClientProvider.metadataApi(baseUrl).deleteFavouriteMetadataOption(auth, serverId)
        }
        result.fold(
            onSuccess = { dao(instanceId).deleteByServerId(serverId) },
            onFailure = { error ->
                when {
                    error is ApiError.Http && error.status == 404 -> dao(instanceId).deleteByServerId(serverId)
                    error is ApiError.Transport -> throw IOException(error.message, error)
                    else -> throw error
                }
            }
        )
    }

    private suspend fun reconcileScope(
        instanceId: String?,
        dtos: List<FavouriteMetadataOptionDto>,
        columnName: String?,
        userId: Long?,
        labGroupId: Long?,
        isGlobal: Boolean
    ) {
        val tableDao = dao(instanceId)
        val existing = tableDao.getAll()
        val incomingIds = dtos.map { it.id }.toSet()
        for (item in existing) {
            val sid = item.serverId ?: continue
            if (!item.pendingDeletion && matchesScope(item, columnName, userId, labGroupId, isGlobal) && sid !in incomingIds) {
                tableDao.deleteByClientId(item.clientId)
            }
        }
        for (dto in dtos) {
            val current = existing.firstOrNull { it.serverId == dto.id }
            if (current != null) {
                if (!current.pendingDeletion) {
                    tableDao.upsert(
                        current.copy(
                            name = dto.name,
                            type = dto.type,
                            value = dto.value,
                            displayValue = dto.displayValue,
                            userId = userId ?: current.userId,
                            userUsername = dto.userUsername,
                            labGroupId = labGroupId ?: current.labGroupId,
                            labGroupName = dto.labGroupName,
                            isGlobal = dto.isGlobal
                        )
                    )
                }
            } else {
                tableDao.upsert(
                    FavouriteMetadataOptionEntity(
                        clientId = UUID.randomUUID().toString(),
                        serverId = dto.id,
                        name = dto.name,
                        type = dto.type,
                        value = dto.value,
                        displayValue = dto.displayValue,
                        userId = userId,
                        userUsername = dto.userUsername,
                        labGroupId = labGroupId,
                        labGroupName = dto.labGroupName,
                        isGlobal = dto.isGlobal
                    )
                )
            }
        }
    }

    private suspend fun readCached(
        instanceId: String?,
        columnName: String?,
        userId: Long?,
        labGroupId: Long?,
        isGlobal: Boolean
    ): List<FavouriteMetadataOptionDto> =
        dao(instanceId).getAll()
            .filter { !it.pendingDeletion && matchesScope(it, columnName, userId, labGroupId, isGlobal) }
            .sortedBy { (it.displayValue ?: it.value ?: "").lowercase() }
            .map { it.toDto() }

    private fun matchesScope(
        item: FavouriteMetadataOptionEntity,
        columnName: String?,
        userId: Long?,
        labGroupId: Long?,
        isGlobal: Boolean
    ): Boolean {
        if (columnName != null && item.name != columnName) return false
        if (isGlobal) return item.isGlobal
        if (userId != null) return item.userId == userId && !item.isGlobal && item.labGroupId == null
        if (labGroupId != null) return item.labGroupId == labGroupId && !item.isGlobal
        return false
    }

    private fun FavouriteMetadataOptionEntity.toDto(): FavouriteMetadataOptionDto =
        FavouriteMetadataOptionDto(
            id = serverId ?: syntheticIdFor(clientId),
            name = name,
            type = type,
            value = value,
            displayValue = displayValue,
            userUsername = userUsername,
            labGroupName = labGroupName,
            isGlobal = isGlobal
        )

    companion object {
        internal fun syntheticIdFor(clientId: String): Long {
            val uuid = UUID.fromString(clientId)
            val folded = uuid.mostSignificantBits xor uuid.leastSignificantBits
            return -(folded.absoluteValue + 1L)
        }
    }
}

internal suspend fun readAllFavouritePages(
    first: suspend () -> PaginatedResponse<FavouriteMetadataOptionDto>,
    next: suspend (String) -> PaginatedResponse<FavouriteMetadataOptionDto>
): List<FavouriteMetadataOptionDto> {
    val results = mutableListOf<FavouriteMetadataOptionDto>()
    var page = first()
    val seenUrls = mutableSetOf<String>()
    while (true) {
        results += page.results
        val nextUrl = page.next ?: break
        if (page.results.isEmpty() || !seenUrls.add(nextUrl)) break
        page = next(nextUrl)
    }
    return results
}

fun FavouriteMetadataOptionDto.valueWrittenWhenPicked(): String = value ?: displayValue ?: ""
