package info.proteo.cupcakelims.instrument.data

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
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.UpdateMetadataValueRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstrumentRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository
) {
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
        val stale = dao.allServerIds().filter { it !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByServerIds(stale)
    }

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
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.instrumentApi(baseUrl).getInstrumentMetadata(auth, serverId) }
    }

    suspend fun addMetadataColumn(
        instanceId: String?,
        serverId: Long,
        name: String,
        type: String,
        value: String?,
        ontologyType: String? = null
    ): Result<MetadataColumnDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.instrumentApi(baseUrl)
                .addInstrumentMetadataColumn(auth, serverId, AddMetadataColumnRequest(name, type, value, ontologyType))
        }.map { it.column }
    }

    suspend fun removeMetadataColumn(instanceId: String?, serverId: Long, columnId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.instrumentApi(baseUrl).removeInstrumentMetadataColumn(auth, serverId, columnId) }
    }

    suspend fun updateMetadataValue(instanceId: String?, serverId: Long, columnId: Long, value: String): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.instrumentApi(baseUrl).updateInstrumentMetadataValue(auth, serverId, UpdateMetadataValueRequest(columnId, value))
        }
    }
}
