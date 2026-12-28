package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.MissingRecordCheck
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
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class InstrumentRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val metadataTableCacheStore: MetadataTableCacheStore
) {
    private val outboxJson = Json { ignoreUnknownKeys = true }
    private fun instrumentDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).instrumentDao()
    private fun bookingDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).bookingDao()

    fun observeInstruments(instanceId: String?): Flow<List<InstrumentEntity>> = instrumentDao(instanceId).observeAll()

    fun observeInstrument(instanceId: String?, serverId: Long): Flow<InstrumentEntity?> =
        instrumentDao(instanceId).observeByServerId(serverId)

    suspend fun getInstrument(instanceId: String?, serverId: Long): InstrumentEntity? =
        instrumentDao(instanceId).getByServerId(serverId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private fun dtoToEntity(dto: InstrumentDto) = InstrumentEntity(
        serverId = dto.id,
        name = dto.instrumentName,
        description = dto.instrumentDescription,
        enabled = dto.enabled,
        acceptsBookings = dto.acceptsBookings,
        allowOverlappingBookings = dto.allowOverlappingBookings,
        maintenanceOverdue = dto.maintenanceOverdue,
        ownerUsername = dto.ownerUsername,
        metadataTableId = dto.metadataTableId
    )

    suspend fun createInstrument(
        instanceId: String?,
        name: String,
        description: String?,
        enabled: Boolean,
        acceptsBookings: Boolean,
        allowOverlappingBookings: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).createInstrument(
                auth, CreateInstrumentRequest(name, description, enabled, acceptsBookings, allowOverlappingBookings)
            )
        }
        return result.fold(
            onSuccess = { dto -> instrumentDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateInstrument(
        instanceId: String?,
        serverId: Long,
        name: String,
        description: String?,
        enabled: Boolean,
        acceptsBookings: Boolean,
        allowOverlappingBookings: Boolean
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).updateInstrument(
                auth, serverId, CreateInstrumentRequest(name, description, enabled, acceptsBookings, allowOverlappingBookings)
            )
        }
        return result.fold(
            onSuccess = { dto -> instrumentDao(instanceId).upsert(dtoToEntity(dto)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.instrumentApi(baseUrl)

        val allInstruments = mutableListOf<InstrumentDto>()
        var page = api.listInstruments(auth)
        allInstruments += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listInstrumentsPage(nextUrl, auth)
            allInstruments += page.results
        }

        val dao = instrumentDao(instanceId)
        val seenServerIds = allInstruments.map { it.id }.toSet()
        for (dto in allInstruments) {
            dao.upsert(dtoToEntity(dto))
        }
        val candidates = dao.allServerIds().filter { it !in seenServerIds }
        val missing = MissingRecordCheck.confirmMissing(
            candidates = candidates,
            fetch = { id -> api.getInstrument(auth, id) },
            refresh = { dto -> dao.upsert(dtoToEntity(dto)) }
        )
        if (missing.isNotEmpty()) dao.markMissing(missing.toList(), System.currentTimeMillis())
    }

    fun observeAvailableInstruments(instanceId: String?): Flow<List<InstrumentEntity>> =
        instrumentDao(instanceId).observeAvailable()

    fun observeBookings(instanceId: String?, instrumentServerId: Long): Flow<List<BookingEntity>> =
        bookingDao(instanceId).observeForInstrument(instrumentServerId)

    private fun formatIso8601(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    private fun parseIso8601(value: String): Long {
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                return sdf.parse(value)?.time ?: continue
            } catch (e: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    private fun bookingDtoToEntity(dto: BookingDto, existingClientId: String?) = BookingEntity(
        clientId = existingClientId ?: UUID.randomUUID().toString(),
        serverId = dto.id,
        instrumentServerId = dto.instrument,
        timeStarted = dto.timeStarted?.let { parseIso8601(it) } ?: System.currentTimeMillis(),
        timeEnded = dto.timeEnded?.let { parseIso8601(it) },
        description = dto.description.orEmpty(),
        maintenance = dto.maintenance,
        approved = dto.approved,
        createdAt = System.currentTimeMillis()
    )

    suspend fun createBooking(
        instanceId: String?,
        instrumentServerId: Long,
        timeStarted: Long,
        timeEnded: Long?,
        description: String,
        maintenance: Boolean
    ): Result<Unit> {
        val entity = BookingEntity(
            clientId = UUID.randomUUID().toString(),
            instrumentServerId = instrumentServerId,
            timeStarted = timeStarted,
            timeEnded = timeEnded,
            description = description,
            maintenance = maintenance,
            createdAt = System.currentTimeMillis()
        )
        bookingDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        val result = safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).createBooking(
                auth,
                CreateBookingRequest(instrumentServerId, formatIso8601(timeStarted), timeEnded?.let { formatIso8601(it) }, description, maintenance)
            )
        }
        return result.fold(
            onSuccess = { dto ->
                bookingDao(instanceId).upsert(bookingDtoToEntity(dto, entity.clientId))
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_BOOKING, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedBooking(instanceId: String?, clientId: String) {
        val entity = bookingDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.instrumentApi(baseUrl).createBooking(
            auth,
            CreateBookingRequest(
                entity.instrumentServerId,
                formatIso8601(entity.timeStarted),
                entity.timeEnded?.let { formatIso8601(it) },
                entity.description,
                entity.maintenance
            )
        )
        bookingDao(instanceId).upsert(bookingDtoToEntity(dto, entity.clientId))
    }

    suspend fun refetchBookings(instanceId: String?, instrumentServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.instrumentApi(baseUrl)

        val page = api.listBookings(auth, instrumentServerId)
        val dao = bookingDao(instanceId)
        val seenServerIds = page.results.map { it.id }.toSet()
        for (dto in page.results) {
            val existing = dao.getByServerId(dto.id)
            dao.upsert(bookingDtoToEntity(dto, existing?.clientId))
        }
        val stale = dao.allSyncedForInstrument(instrumentServerId).filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    suspend fun fetchMaintenanceLogs(instanceId: String?, instrumentServerId: Long): Result<List<MaintenanceLogDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).listMaintenanceLogs(auth, instrumentServerId).results
        }
    }

    suspend fun createMaintenanceLog(
        instanceId: String?,
        instrumentServerId: Long,
        date: Long?,
        type: String,
        status: String,
        description: String?,
        notes: String?
    ): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).createMaintenanceLog(
                auth,
                CreateMaintenanceLogRequest(instrumentServerId, date?.let { formatIso8601(it) }, type, status, description, notes)
            )
        }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun completeMaintenanceLog(instanceId: String?, logServerId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).updateMaintenanceLogStatus(auth, logServerId, UpdateMaintenanceLogStatusRequest("completed"))
        }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun fetchMetadataTable(instanceId: String?, serverId: Long): Result<MetadataTableDto> {
        val cacheKey = MetadataTableCacheStore.instrumentKey(serverId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return metadataTableCacheStore.loadTable(instanceId, cacheKey)?.let { Result.success(it) }
                ?: Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        return safeApiCall { apiClientProvider.instrumentApi(baseUrl).getInstrumentMetadata(auth, serverId) }.fold(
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
        val cacheKey = MetadataTableCacheStore.instrumentKey(serverId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return queueLocalAddColumn(instanceId, cacheKey, serverId, name, type, value, ontologyType)
        }

        return safeApiCall {
            apiClientProvider.instrumentApi(baseUrl)
                .addInstrumentMetadataColumn(auth, serverId, AddMetadataColumnRequest(name, type, value, ontologyType))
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
            scope = MetadataTableCacheStore.SCOPE_INSTRUMENT,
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

        return safeApiCall { apiClientProvider.instrumentApi(baseUrl).removeInstrumentMetadataColumn(auth, serverId, columnId) }
    }

    suspend fun updateMetadataValue(instanceId: String?, serverId: Long, columnId: Long, value: String): Result<Unit> {
        val cacheKey = MetadataTableCacheStore.instrumentKey(serverId)
        metadataTableCacheStore.applyLocalColumnValueUpdate(instanceId, cacheKey, columnId, value)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (columnId < 0 || baseUrl == null || auth == null) {
            enqueueValueUpdate(instanceId, serverId, columnId, value)
            return Result.success(Unit)
        }

        return safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).updateInstrumentMetadataValue(auth, serverId, UpdateMetadataValueRequest(columnId, value))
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
            scope = MetadataTableCacheStore.SCOPE_INSTRUMENT,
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
        val cacheKey = MetadataTableCacheStore.instrumentKey(payload.ownerServerId)
        val latestValue = metadataTableCacheStore.currentLocalColumnValue(instanceId, cacheKey, payload.localColumnId) ?: payload.value
        val dto = apiClientProvider.instrumentApi(baseUrl)
            .addInstrumentMetadataColumn(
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
        apiClientProvider.instrumentApi(baseUrl).updateInstrumentMetadataValue(
            auth,
            payload.ownerServerId,
            UpdateMetadataValueRequest(payload.columnId, payload.value)
        )
        metadataTableCacheStore.applyLocalColumnValueUpdate(
            instanceId,
            MetadataTableCacheStore.instrumentKey(payload.ownerServerId),
            payload.columnId,
            payload.value
        )
    }
}
