package info.proteo.cupcakelims.storage.data

import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.MissingRecordCheck
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.metadata.data.AddMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.ColumnTemplateLookup
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.QueuedAddMetadataColumnPayload
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import info.proteo.cupcakelims.metadata.data.UpdateMetadataValueRequest
import info.proteo.cupcakelims.metadata.data.templateIdToSend
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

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

    fun observeAllStoredReagents(instanceId: String?): Flow<List<StoredReagentEntity>> =
        storedReagentDao(instanceId).observeAll()

    fun observeReagentActions(instanceId: String?, storedReagentClientId: String): Flow<List<ReagentActionEntity>> =
        reagentActionDao(instanceId).observeForReagent(storedReagentClientId)

    fun observeStoredReagent(instanceId: String?, clientId: String): Flow<StoredReagentEntity?> =
        storedReagentDao(instanceId).observeByClientId(clientId)

    suspend fun getStoredReagent(instanceId: String?, clientId: String): StoredReagentEntity? =
        storedReagentDao(instanceId).getByClientId(clientId)

    suspend fun getStoredReagentByServerId(instanceId: String?, serverId: Long): StoredReagentEntity? =
        storedReagentDao(instanceId).getByServerId(serverId)

    suspend fun findByBarcode(instanceId: String?, barcode: String): List<StoredReagentEntity> =
        storedReagentDao(instanceId).findByBarcode(barcode.trim())

    suspend fun baseUrl(instanceId: String?): String? = resolveBaseUrl(instanceId)

    suspend fun searchCatalogReagents(instanceId: String?, query: String): List<ReagentDto> {
        if (query.trim().isEmpty()) return emptyList()
        val baseUrl = resolveBaseUrl(instanceId) ?: return emptyList()
        val auth = authHeader(instanceId) ?: return emptyList()
        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl).searchReagents(auth, query.trim())
        }.fold(onSuccess = { it.results }, onFailure = { emptyList() })
    }

    suspend fun searchUsers(instanceId: String?, query: String): List<UserDto> {
        if (query.trim().isEmpty()) return emptyList()
        val baseUrl = resolveBaseUrl(instanceId) ?: return emptyList()
        val auth = authHeader(instanceId) ?: return emptyList()
        return safeApiCall {
            apiClientProvider.accessApi(baseUrl).searchUsers(auth, query.trim())
        }.fold(onSuccess = { it.results }, onFailure = { emptyList() })
    }

    suspend fun fetchStoredReagentByServerId(instanceId: String?, serverId: Long): StoredReagentEntity? {
        storedReagentDao(instanceId).getByServerId(serverId)?.let { return it }
        val baseUrl = resolveBaseUrl(instanceId) ?: return null
        val auth = authHeader(instanceId) ?: return null
        val dto = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).getStoredReagent(auth, serverId)
        }.getOrNull() ?: return null
        val locationId = dto.storageObject ?: return null
        storageLocationRepository.breadcrumb(instanceId, locationId)
        val dao = storedReagentDao(instanceId)
        val existing = dao.getByServerId(dto.id)
        val entity = dtoToEntity(dto, locationId, existing)
        dao.upsert(entity)
        return entity
    }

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
        accessAll: Boolean = false,
        pngBase64: String? = null,
        expirationDate: String?,
        lowStockThreshold: Double?,
        notifyOnLowStock: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (TutorialNotebook.isTutorialKey(instanceId)) {
            val localEntity = StoredReagentEntity(
                clientId = UUID.randomUUID().toString(),
                storageLocationServerId = locationServerId,
                reagentServerId = null,
                reagentName = name,
                reagentUnit = unit,
                quantity = quantity,
                currentQuantity = quantity,
                molecularWeight = molecularWeight,
                notes = notes,
                barcode = barcode,
                shareable = shareable,
                accessAll = if (shareable) accessAll else false,
                pngBase64 = pngBase64,
                expirationDate = expirationDate,
                lowStockThreshold = lowStockThreshold,
                notifyOnLowStock = notifyOnLowStock,
                createdAt = System.currentTimeMillis()
            )
            storedReagentDao(instanceId).upsert(localEntity)
            return Result.success(Unit)
        }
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
            accessAll = if (shareable) accessAll else false,
            pngBase64 = pngBase64,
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
                    reagent = reagentId,
                    storageObject = locationServerId,
                    quantity = quantity,
                    molecularWeight = molecularWeight,
                    notes = notes,
                    barcode = barcode,
                    shareable = shareable,
                    accessAll = entity.accessAll,
                    pngBase64 = pngBase64,
                    expirationDate = expirationDate,
                    lowStockThreshold = lowStockThreshold,
                    notifyOnLowStock = notifyOnLowStock
                )
            )
        }
        return result.fold(
            onSuccess = { dto ->
                storedReagentDao(instanceId).upsert(dtoToEntity(dto, locationServerId, entity))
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

    suspend fun updateStoredReagent(
        instanceId: String?,
        clientId: String,
        storageLocationServerId: Long,
        molecularWeight: Double?,
        notes: String?,
        barcode: String?,
        shareable: Boolean,
        accessAll: Boolean,
        accessUsers: List<Long>,
        accessLabGroups: List<Long>,
        pngBase64: String?,
        expirationDate: String?,
        lowStockThreshold: Double?,
        notifyOnLowStock: Boolean
    ): Result<Unit> {
        val dao = storedReagentDao(instanceId)
        val existing = dao.getByClientId(clientId) ?: return Result.failure(IllegalStateException("Reagent not found"))
        if (existing.serverId != null && RestoredNotebookSummary.isRestoredKey(instanceId)) {
            return Result.failure(IllegalStateException("This reagent came from the server, so it is read-only in this restored copy."))
        }
        val effectiveAccessAll = if (shareable) accessAll else false
        val effectiveUsers = if (shareable && !effectiveAccessAll) accessUsers else emptyList()
        val effectiveGroups = if (shareable && !effectiveAccessAll) accessLabGroups else emptyList()
        val updated = existing.copy(
            storageLocationServerId = storageLocationServerId,
            molecularWeight = molecularWeight,
            notes = notes,
            barcode = barcode,
            shareable = shareable,
            accessAll = effectiveAccessAll,
            accessUsersCsv = CupcakeScanPayloadParser.formatIdCsv(effectiveUsers),
            accessLabGroupsCsv = CupcakeScanPayloadParser.formatIdCsv(effectiveGroups),
            pngBase64 = pngBase64,
            expirationDate = expirationDate,
            lowStockThreshold = lowStockThreshold,
            notifyOnLowStock = notifyOnLowStock
        )
        dao.upsert(updated)

        val serverId = updated.serverId
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (serverId == null || baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_STORED_REAGENT, clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).patchStoredReagent(auth, serverId, buildPatchJson(updated))
        }
        return result.fold(
            onSuccess = { dto ->
                dao.upsert(dtoToEntity(dto, dto.storageObject ?: updated.storageLocationServerId, updated))
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_STORED_REAGENT, clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun deleteStoredReagent(instanceId: String?, clientId: String): Result<Unit> {
        val dao = storedReagentDao(instanceId)
        val existing = dao.getByClientId(clientId) ?: return Result.success(Unit)
        dao.deleteByClientId(clientId)

        val serverId = existing.serverId ?: return Result.success(Unit)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_STORED_REAGENT, clientId, serverId.toString())
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).deleteStoredReagent(auth, serverId)
        }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_STORED_REAGENT, clientId, serverId.toString())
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
                reagent = reagentId,
                storageObject = entity.storageLocationServerId,
                quantity = entity.quantity,
                molecularWeight = entity.molecularWeight,
                notes = entity.notes,
                barcode = entity.barcode,
                shareable = entity.shareable,
                accessAll = entity.accessAll,
                pngBase64 = entity.pngBase64,
                expirationDate = entity.expirationDate,
                lowStockThreshold = entity.lowStockThreshold,
                notifyOnLowStock = entity.notifyOnLowStock
            )
        )
        storedReagentDao(instanceId).upsert(dtoToEntity(dto, entity.storageLocationServerId, entity))
    }

    suspend fun syncLocallyUpdatedStoredReagent(instanceId: String?, clientId: String) {
        val entity = storedReagentDao(instanceId).getByClientId(clientId) ?: return
        val serverId = entity.serverId ?: throw SyncDependencyException("Stored reagent not synced yet")
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.reagentApi(baseUrl).patchStoredReagent(auth, serverId, buildPatchJson(entity))
        storedReagentDao(instanceId).upsert(dtoToEntity(dto, dto.storageObject ?: entity.storageLocationServerId, entity))
    }

    suspend fun syncDeletedStoredReagent(instanceId: String?, serverId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        apiClientProvider.reagentApi(baseUrl).deleteStoredReagent(auth, serverId)
    }

    private fun buildPatchJson(entity: StoredReagentEntity): JsonObject = buildJsonObject {
        put("storage_object", JsonPrimitive(entity.storageLocationServerId))
        put("molecular_weight", entity.molecularWeight?.let { JsonPrimitive(it) } ?: JsonNull)
        put("notes", entity.notes?.let { JsonPrimitive(it) } ?: JsonNull)
        put("barcode", entity.barcode?.let { JsonPrimitive(it) } ?: JsonNull)
        put("expiration_date", entity.expirationDate?.let { JsonPrimitive(it) } ?: JsonNull)
        put("low_stock_threshold", entity.lowStockThreshold?.let { JsonPrimitive(it) } ?: JsonNull)
        put("notify_on_low_stock", JsonPrimitive(entity.notifyOnLowStock))
        put("shareable", JsonPrimitive(entity.shareable))
        put("access_all", JsonPrimitive(entity.accessAll))
        put("access_users", JsonArray(CupcakeScanPayloadParser.parseIdCsv(entity.accessUsersCsv).map { JsonPrimitive(it) }))
        put("access_lab_groups", JsonArray(CupcakeScanPayloadParser.parseIdCsv(entity.accessLabGroupsCsv).map { JsonPrimitive(it) }))
        put("png_base64", entity.pngBase64?.let { JsonPrimitive(it) } ?: JsonNull)
    }

    private fun dtoToEntity(
        dto: StoredReagentDto,
        locationServerId: Long,
        existing: StoredReagentEntity?
    ): StoredReagentEntity = StoredReagentEntity(
        clientId = existing?.clientId ?: UUID.randomUUID().toString(),
        serverId = dto.id,
        storageLocationServerId = dto.storageObject ?: locationServerId,
        reagentServerId = dto.reagent,
        reagentName = dto.reagentName.orEmpty(),
        reagentUnit = dto.reagentUnit.orEmpty(),
        quantity = dto.quantity,
        currentQuantity = dto.currentQuantity,
        molecularWeight = dto.molecularWeight,
        notes = dto.notes,
        barcode = dto.barcode,
        shareable = dto.shareable,
        accessAll = dto.accessAll,
        accessUsersCsv = CupcakeScanPayloadParser.formatIdCsv(dto.accessUsers),
        accessLabGroupsCsv = CupcakeScanPayloadParser.formatIdCsv(dto.accessLabGroups),
        pngBase64 = dto.pngBase64,
        expirationDate = dto.expirationDate,
        lowStockThreshold = dto.lowStockThreshold,
        notifyOnLowStock = dto.notifyOnLowStock,
        metadataTableId = dto.metadataTableId,
        createdAt = existing?.createdAt ?: System.currentTimeMillis()
    )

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
            dao.upsert(dtoToEntity(dto, locationServerId, existing))
        }
        val locations = databaseProvider.databaseFor(instanceId).storageLocationDao()
        val missing = MissingRecordCheck.confirmMissing(
            candidates = dao.allSyncedForLocation(locationServerId).mapNotNull { it.serverId }.filter { it !in seenServerIds },
            fetch = { id -> api.getStoredReagent(auth, id) },
            refresh = { dto ->
                val existing = dao.getByServerId(dto.id)
                val currentLocation = dto.storageObject
                if (currentLocation != null && locations.getByServerId(currentLocation) != null) {
                    dao.upsert(dtoToEntity(dto, currentLocation, existing))
                } else if (existing != null) {
                    dao.deleteByClientId(existing.clientId)
                }
            }
        )
        if (missing.isNotEmpty()) dao.markMissing(missing.toList(), System.currentTimeMillis())
    }

    fun observeAvailableStoredReagents(instanceId: String?, locationServerId: Long): Flow<List<StoredReagentEntity>> =
        storedReagentDao(instanceId).observeAvailableForLocation(locationServerId)

    fun observeAllAvailableStoredReagents(instanceId: String?): Flow<List<StoredReagentEntity>> =
        storedReagentDao(instanceId).observeAvailable()

    suspend fun recordAction(
        instanceId: String?,
        storedReagentClientId: String,
        actionType: String,
        quantity: Double,
        notes: String?,
        sessionServerId: Long? = null,
        stepServerId: Long? = null,
        stepReagentServerId: Long? = null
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
            sessionServerId = sessionServerId,
            stepServerId = stepServerId,
            stepReagentServerId = stepReagentServerId,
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
        if (baseUrl == null || auth == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_REAGENT_ACTION, entity.clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.reagentApi(baseUrl).createReagentAction(
                auth,
                CreateReagentActionRequest(
                    reagent = reagentServerId,
                    actionType = actionType,
                    quantity = quantity,
                    notes = notes,
                    session = sessionServerId,
                    step = stepServerId,
                    stepReagent = stepReagentServerId
                )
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
            auth,
            CreateReagentActionRequest(
                reagent = reagentServerId,
                actionType = entity.actionType,
                quantity = entity.quantity,
                notes = entity.notes,
                session = entity.sessionServerId,
                step = entity.stepServerId,
                stepReagent = entity.stepReagentServerId
            )
        )
        reagentActionDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun fetchDocuments(instanceId: String?, storedReagentServerId: Long): Result<List<StoredReagentAnnotationDto>> {
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val auth = authHeader(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl).listStoredReagentAnnotations(auth, storedReagentServerId).results
        }
    }

    suspend fun deleteDocument(instanceId: String?, junctionId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val auth = authHeader(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl).deleteStoredReagentAnnotation(auth, junctionId)
        }
    }

    suspend fun fetchMySubscription(instanceId: String?, storedReagentServerId: Long): ReagentSubscriptionDto? {
        val baseUrl = resolveBaseUrl(instanceId) ?: return null
        val auth = authHeader(instanceId) ?: return null
        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl).listReagentSubscriptions(auth, storedReagentServerId).results.firstOrNull()
        }.getOrNull()
    }

    suspend fun upsertSubscription(
        instanceId: String?,
        storedReagentServerId: Long,
        existingId: Long?,
        notifyOnLowStock: Boolean,
        notifyOnExpiry: Boolean
    ): Result<ReagentSubscriptionDto> {
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val auth = authHeader(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val api = apiClientProvider.reagentApi(baseUrl)
        return safeApiCall {
            if (existingId != null) {
                api.updateReagentSubscription(auth, existingId, UpdateReagentSubscriptionRequest(notifyOnLowStock, notifyOnExpiry))
            } else {
                api.createReagentSubscription(auth, CreateReagentSubscriptionRequest(storedReagentServerId, notifyOnLowStock, notifyOnExpiry))
            }
        }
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
        ontologyType: String? = null,
        templateId: Long? = null,
        linkTemplate: Boolean = false
    ): Result<MetadataColumnDto> {
        val cacheKey = MetadataTableCacheStore.storedReagentKey(serverId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return queueLocalAddColumn(instanceId, cacheKey, serverId, name, type, value, ontologyType, templateId, linkTemplate)
        }

        return safeApiCall {
            apiClientProvider.reagentApi(baseUrl)
                .addStoredReagentMetadataColumn(auth, serverId, AddMetadataColumnRequest(name, type, value, ontologyType, templateId))
        }.map { it.column }.fold(
            onSuccess = { dto ->
                metadataTableCacheStore.appendServerColumn(instanceId, cacheKey, dto)
                Result.success(dto)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    queueLocalAddColumn(instanceId, cacheKey, serverId, name, type, value, ontologyType, templateId, linkTemplate)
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
        ontologyType: String?,
        templateId: Long?,
        linkTemplate: Boolean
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
            localColumnId = localColumn.id,
            templateId = templateId,
            linkTemplate = linkTemplate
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
        val templateId = payload.templateIdToSend(
            ColumnTemplateLookup.from(apiClientProvider.metadataApi(baseUrl), auth),
            metadataTableCacheStore.loadTable(instanceId, cacheKey)?.columns.orEmpty()
        )
        val dto = apiClientProvider.reagentApi(baseUrl)
            .addStoredReagentMetadataColumn(
                auth,
                payload.ownerServerId,
                AddMetadataColumnRequest(payload.name, payload.type, latestValue, payload.ontologyType, templateId)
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
