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
import info.proteo.cupcakelims.metadata.data.AddMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.QueuedAddMetadataColumnPayload
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import info.proteo.cupcakelims.metadata.data.UpdateMetadataValueRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReagentRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val storageLocationRepository: StorageLocationRepository,
    private val metadataTableCacheStore: MetadataTableCacheStore
) {
    private val outboxJson = Json { ignoreUnknownKeys = true }
    private fun storedReagentDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).storedReagentDao()
    private fun reagentActionDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).reagentActionDao()

    fun observeStoredReagents(instanceId: String?, locationServerId: Long): Flow<List<StoredReagentEntity>> =
        storedReagentDao(instanceId).observeForLocation(locationServerId)

    fun observeReagentActions(instanceId: String?, storedReagentClientId: String): Flow<List<ReagentActionEntity>> =
        reagentActionDao(instanceId).observeForReagent(storedReagentClientId)

    fun observeStoredReagent(instanceId: String?, clientId: String): Flow<StoredReagentEntity?> =
        storedReagentDao(instanceId).observeByClientId(clientId)

    suspend fun getStoredReagent(instanceId: String?, clientId: String): StoredReagentEntity? =
        storedReagentDao(instanceId).getByClientId(clientId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun cachedReagentNames(instanceId: String?): List<String> =
        storedReagentDao(instanceId).allReagentNames()

    suspend fun searchReagentsWithMolecularWeight(instanceId: String?, search: String): List<ReagentSuggestion> {
        if (search.trim().length < 2) return emptyList()
        val baseUrl = resolveBaseUrl(instanceId) ?: return emptyList()
        val auth = authHeader(instanceId) ?: return emptyList()
        val results = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).searchStoredReagentsWithMolecularWeight(auth, search.trim())
        }.fold(onSuccess = { it.results }, onFailure = { return emptyList() })
        return results.map { dto ->
            ReagentSuggestion(
                dto,
                storageLocationRepository.breadcrumb(instanceId, dto.storageObject) ?: dto.storageObjectName
            )
        }
    }

    private suspend fun resolveReagent(baseUrl: String, auth: String, name: String, unit: String): Result<Long> {
        val api = apiClientProvider.reagentApi(baseUrl)
        val findResult = safeApiCall { api.findReagent(auth, name, unit) }
        return findResult.fold(
            onSuccess = { page ->
                val exact = page.results.firstOrNull { it.name.equals(name, ignoreCase = true) && it.unit.equals(unit, ignoreCase = true) }
                if (exact != null) {
                    Result.success(exact.id)
                } else {
                    safeApiCall { api.createReagent(auth, CreateReagentRequest(name, unit)) }.fold(
                        onSuccess = { dto -> Result.success(dto.id) },
                        onFailure = { Result.failure(it) }
                    )
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun createStoredReagent(
        instanceId: String?,
        locationServerId: Long,
        name: String,
        unit: String,
        quantity: Double,
        molecularWeight: Double?,
        notes: String?,
        barcode: String?,
        shareable: Boolean,
        expirationDate: String?,
        lowStockThreshold: Double?,
        notifyOnLowStock: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val reagentId = resolveReagent(baseUrl, auth, name, unit).getOrElse { return Result.failure(it) }

        val entity = StoredReagentEntity(
            clientId = UUID.randomUUID().toString(),
            storageLocationServerId = locationServerId,
            reagentServerId = reagentId,
            reagentName = name,
            reagentUnit = unit,
            quantity = quantity,
            currentQuantity = quantity,
            molecularWeight = molecularWeight,
            notes = notes,
            barcode = barcode,
            shareable = shareable,
            expirationDate = expirationDate,
            lowStockThreshold = lowStockThreshold,
            notifyOnLowStock = notifyOnLowStock,
            createdAt = System.currentTimeMillis()
        )
        storedReagentDao(instanceId).upsert(entity)

        val result = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).createStoredReagent(
                auth,
                CreateStoredReagentRequest(
                    reagentId, locationServerId, quantity, molecularWeight, notes, barcode, shareable, expirationDate, lowStockThreshold, notifyOnLowStock
                )
            )
        }
        return result.fold(
            onSuccess = { dto ->
                storedReagentDao(instanceId).upsert(
                    entity.copy(
                        serverId = dto.id,
                        currentQuantity = dto.currentQuantity ?: entity.currentQuantity,
                        metadataTableId = dto.metadataTableId
                    )
                )
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_STORED_REAGENT, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedStoredReagent(instanceId: String?, clientId: String) {
        val entity = storedReagentDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val reagentId = entity.reagentServerId ?: throw SyncDependencyException("Reagent not resolved")

        val dto = apiClientProvider.reagentApi(baseUrl).createStoredReagent(
            auth,
            CreateStoredReagentRequest(
                reagentId, entity.storageLocationServerId, entity.quantity, entity.molecularWeight, entity.notes,
                entity.barcode, entity.shareable, entity.expirationDate, entity.lowStockThreshold, entity.notifyOnLowStock
            )
        )
        storedReagentDao(instanceId).upsert(
            entity.copy(serverId = dto.id, currentQuantity = dto.currentQuantity ?: entity.currentQuantity, metadataTableId = dto.metadataTableId)
        )
    }

    suspend fun refetchStoredReagents(instanceId: String?, locationServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.reagentApi(baseUrl)

        val allReagents = mutableListOf<StoredReagentDto>()
        var page = api.listStoredReagents(auth, locationServerId)
        allReagents += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listStoredReagentsPage(nextUrl, auth)
            allReagents += page.results
        }

        val dao = storedReagentDao(instanceId)
        val seenServerIds = mutableSetOf<Long>()
        for (dto in allReagents) {
            seenServerIds += dto.id
            val existing = dao.getByServerId(dto.id)
            dao.upsert(
                StoredReagentEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    storageLocationServerId = locationServerId,
                    reagentServerId = dto.reagent,
                    reagentName = dto.reagentName.orEmpty(),
                    reagentUnit = dto.reagentUnit.orEmpty(),
                    quantity = dto.quantity,
                    currentQuantity = dto.currentQuantity,
                    molecularWeight = dto.molecularWeight,
                    notes = dto.notes,
                    barcode = dto.barcode,
                    shareable = dto.shareable,
                    expirationDate = dto.expirationDate,
                    lowStockThreshold = dto.lowStockThreshold,
                    notifyOnLowStock = dto.notifyOnLowStock,
                    metadataTableId = dto.metadataTableId,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }
        val stale = dao.allSyncedForLocation(locationServerId).filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    suspend fun recordAction(
        instanceId: String?,
        storedReagentClientId: String,
        actionType: String,
        quantity: Double,
        notes: String?
    ): Result<Unit> {
        val reagent = storedReagentDao(instanceId).getByClientId(storedReagentClientId)
            ?: return Result.failure(IllegalStateException("Reagent not found"))

        val delta = if (actionType == "add") quantity else -quantity
        val updatedCurrentQuantity = (reagent.currentQuantity ?: reagent.quantity) + delta
        storedReagentDao(instanceId).upsert(reagent.copy(currentQuantity = updatedCurrentQuantity))

        val entity = ReagentActionEntity(
            clientId = UUID.randomUUID().toString(),
            storedReagentClientId = storedReagentClientId,
            actionType = actionType,
            quantity = quantity,
            notes = notes,
            createdAt = System.currentTimeMillis()
        )
        reagentActionDao(instanceId).upsert(entity)

        val reagentServerId = reagent.serverId
        if (reagentServerId == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_REAGENT_ACTION, entity.clientId)
            return Result.success(Unit)
        }

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).createReagentAction(
                auth, CreateReagentActionRequest(reagentServerId, actionType, quantity, notes)
            )
        }
        return result.fold(
            onSuccess = { dto -> reagentActionDao(instanceId).upsert(entity.copy(serverId = dto.id)); Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_REAGENT_ACTION, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedReagentAction(instanceId: String?, clientId: String) {
        val entity = reagentActionDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val reagent = storedReagentDao(instanceId).getByClientId(entity.storedReagentClientId) ?: throw SyncDependencyException()
        val reagentServerId = reagent.serverId ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")

        val dto = apiClientProvider.reagentApi(baseUrl).createReagentAction(
            auth, CreateReagentActionRequest(reagentServerId, entity.actionType, entity.quantity, entity.notes)
        )
        reagentActionDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun fetchMetadataTable(instanceId: String?, serverId: Long): Result<MetadataTableDto> {
        val cacheKey = MetadataTableCacheStore.storedReagentKey(serverId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return metadataTableCacheStore.loadTable(instanceId, cacheKey)?.let { Result.success(it) }
                ?: Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        return safeApiCall { apiClientProvider.reagentApi(baseUrl).getStoredReagentMetadata(auth, serverId) }.fold(
            onSuccess = { dto ->
                metadataTableCacheStore.saveTable(instanceId, cacheKey, dto)
                Result.success(metadataTableCacheStore.loadTable(instanceId, cacheKey) ?: dto)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    metadataTableCacheStore.loadTable(instanceId, cacheKey)?.let { Result.success(it) }
                        ?: Result.failure(error)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun addMetadataColumn(
        instanceId: String?,
        serverId: Long,
        name: String,
        type: String,
        value: String?,
        ontologyType: String? = null
    ): Result<MetadataColumnDto> {
        val cacheKey = MetadataTableCacheStore.storedReagentKey(serverId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return queueLocalAddColumn(instanceId, cacheKey, serverId, name, type, value, ontologyType)
        }

        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl)
                .addStoredReagentMetadataColumn(auth, serverId, AddMetadataColumnRequest(name, type, value, ontologyType))
        }.map { it.column }.fold(
            onSuccess = { dto ->
                metadataTableCacheStore.appendServerColumn(instanceId, cacheKey, dto)
                Result.success(dto)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    queueLocalAddColumn(instanceId, cacheKey, serverId, name, type, value, ontologyType)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    private suspend fun queueLocalAddColumn(
        instanceId: String?,
        cacheKey: String,
        serverId: Long,
        name: String,
        type: String,
        value: String?,
        ontologyType: String?
    ): Result<MetadataColumnDto> {
        val cachedTableId = metadataTableCacheStore.loadTable(instanceId, cacheKey)?.id ?: 0L
        val localColumn = metadataTableCacheStore.applyLocalAddColumn(
            instanceId = instanceId,
            cacheKey = cacheKey,
            tableId = cachedTableId,
            name = name,
            type = type,
            value = value,
            ontologyType = ontologyType
        )
        val payload = QueuedAddMetadataColumnPayload(
            scope = MetadataTableCacheStore.SCOPE_STORED_REAGENT,
            ownerServerId = serverId,
            tableId = cachedTableId,
            name = name,
            type = type,
            value = value,
            ontologyType = ontologyType,
            localColumnId = localColumn.id
        )
        outboxRepository.enqueue(
            instanceId = instanceId,
            operationType = OutboxOperationType.ADD_METADATA_COLUMN,
            relatedClientId = UUID.randomUUID().toString(),
            payloadJson = outboxJson.encodeToString(payload)
        )
        return Result.success(localColumn)
    }

    suspend fun removeMetadataColumn(instanceId: String?, serverId: Long, columnId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.reagentApi(baseUrl).removeStoredReagentMetadataColumn(auth, serverId, columnId) }
    }

    suspend fun updateMetadataValue(instanceId: String?, serverId: Long, columnId: Long, value: String): Result<Unit> {
        val cacheKey = MetadataTableCacheStore.storedReagentKey(serverId)
        metadataTableCacheStore.applyLocalColumnValueUpdate(instanceId, cacheKey, columnId, value)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (columnId < 0 || baseUrl == null || auth == null) {
            enqueueValueUpdate(instanceId, serverId, columnId, value)
            return Result.success(Unit)
        }

        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl).updateStoredReagentMetadataValue(auth, serverId, UpdateMetadataValueRequest(columnId, value))
        }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    enqueueValueUpdate(instanceId, serverId, columnId, value)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    private suspend fun enqueueValueUpdate(instanceId: String?, serverId: Long, columnId: Long, value: String) {
        val payload = QueuedMetadataValueUpdatePayload(
            scope = MetadataTableCacheStore.SCOPE_STORED_REAGENT,
            ownerServerId = serverId,
            columnId = columnId,
            value = value
        )
        outboxRepository.enqueue(
            instanceId = instanceId,
            operationType = OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE,
            relatedClientId = UUID.randomUUID().toString(),
            payloadJson = outboxJson.encodeToString(payload)
        )
    }

    suspend fun syncQueuedAddMetadataColumn(instanceId: String?, payload: QueuedAddMetadataColumnPayload): Long {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val cacheKey = MetadataTableCacheStore.storedReagentKey(payload.ownerServerId)
        val latestValue = metadataTableCacheStore.currentLocalColumnValue(instanceId, cacheKey, payload.localColumnId) ?: payload.value
        val dto = apiClientProvider.reagentApi(baseUrl)
            .addStoredReagentMetadataColumn(
                auth,
                payload.ownerServerId,
                AddMetadataColumnRequest(payload.name, payload.type, latestValue, payload.ontologyType)
            )
            .column
        metadataTableCacheStore.replaceLocalColumn(instanceId, cacheKey, payload.localColumnId, dto)
        return dto.id
    }

    suspend fun syncQueuedUpdateMetadataValue(instanceId: String?, payload: QueuedMetadataValueUpdatePayload) {
        if (payload.columnId < 0) {
            throw SyncDependencyException("Waiting for metadata column to sync first")
        }
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        apiClientProvider.reagentApi(baseUrl).updateStoredReagentMetadataValue(
            auth,
            payload.ownerServerId,
            UpdateMetadataValueRequest(payload.columnId, payload.value)
        )
        metadataTableCacheStore.applyLocalColumnValueUpdate(
            instanceId,
            MetadataTableCacheStore.storedReagentKey(payload.ownerServerId),
            payload.columnId,
            payload.value
        )
    }
}
