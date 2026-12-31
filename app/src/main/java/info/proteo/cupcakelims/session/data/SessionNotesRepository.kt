package info.proteo.cupcakelims.session.data

import android.content.Context
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.record
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionNotesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val outboxRepository: OutboxRepository,
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val metadataTableCacheStore: MetadataTableCacheStore
) {
    private fun noteDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).stepAnnotationDao()
    private fun sessionDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).sessionDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private val payloadJson = Json { encodeDefaults = true }

    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }

    private fun targetKey(instanceId: String?, sessionClientId: String) = "values_target:${instanceId.orEmpty()}:$sessionClientId"

    fun benchValuesTarget(instanceId: String?, sessionClientId: String): String? =
        preferences.getString(targetKey(instanceId, sessionClientId), null)

    fun setBenchValuesTarget(instanceId: String?, sessionClientId: String, noteClientId: String?) {
        preferences.edit().apply {
            if (noteClientId == null) remove(targetKey(instanceId, sessionClientId))
            else putString(targetKey(instanceId, sessionClientId), noteClientId)
        }.apply()
    }

    suspend fun recordBenchValue(
        instanceId: String?,
        sessionClientId: String,
        targetNoteClientId: String?,
        columnName: String,
        value: String
    ): String {
        val noteClientId = targetNoteClientId ?: run {
            val created = createLocalTextNote(instanceId, sessionClientId, BENCH_VALUES_TITLE)
            setBenchValuesTarget(instanceId, sessionClientId, created.clientId)
            val synced = attempt { syncLocallyCreatedTextNote(instanceId, created.clientId) }
            if (!synced) outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION, created.clientId)
            created.clientId
        }
        recordValueLocally(instanceId, noteClientId, columnName, value)
        val queued = outboxRepository.hasPending(instanceId, noteClientId)
        val pushed = !queued && attempt { pushValue(instanceId, noteClientId, columnName, value) }
        if (!pushed) {
            outboxRepository.enqueue(
                instanceId,
                OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE,
                noteClientId,
                payloadJson.encodeToString(SetSessionAnnotationMetadataValuePayload(columnName, value))
            )
        }
        return noteClientId
    }

    private suspend fun attempt(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    fun observeSessionNotes(instanceId: String?, sessionClientId: String): Flow<List<StepAnnotationEntity>> =
        noteDao(instanceId).observeSessionNotes(sessionClientId)

    suspend fun loadNoteTable(instanceId: String?, noteClientId: String): MetadataTableDto? =
        metadataTableCacheStore.loadTable(instanceId, MetadataTableCacheStore.sessionAnnotationKey(noteClientId))

    suspend fun createSessionNote(instanceId: String?, sessionClientId: String, text: String, annotationType: String = "text"): String {
        val created = createLocalTextNote(instanceId, sessionClientId, text, annotationType)
        val synced = attempt { syncLocallyCreatedTextNote(instanceId, created.clientId) }
        if (!synced) outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION, created.clientId)
        return created.clientId
    }

    suspend fun createLocalTextNote(
        instanceId: String?,
        sessionClientId: String,
        text: String,
        annotationType: String = "text"
    ): StepAnnotationEntity {
        val dao = noteDao(instanceId)
        val entity = StepAnnotationEntity(
            clientId = UUID.randomUUID().toString(),
            sessionClientId = sessionClientId,
            stepClientId = "",
            annotationText = text,
            annotationType = annotationType,
            order = (dao.sessionNotes(sessionClientId).maxOfOrNull { it.order } ?: -1) + 1,
            createdAt = System.currentTimeMillis()
        )
        dao.upsert(entity)
        return entity
    }

    suspend fun syncLocallyCreatedTextNote(instanceId: String?, clientId: String): Long {
        val dao = noteDao(instanceId)
        val entity = dao.getByClientId(clientId) ?: throw IOException("Session note is no longer cached")
        entity.serverId?.let { return it }
        val sessionServerId = sessionDao(instanceId).getByClientId(entity.sessionClientId)?.serverId
            ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.sessionApi(baseUrl).createSessionAnnotation(
            auth,
            CreateSessionAnnotationRequest(
                session = sessionServerId,
                order = entity.order,
                annotationData = AnnotationDataPayload(annotationType = entity.annotationType, annotation = entity.annotationText, autoTranscribe = false)
            )
        )
        dao.upsert(entity.copy(serverId = dto.id, annotationServerId = dto.annotation))
        return dto.id
    }

    suspend fun recordValueLocally(instanceId: String?, noteClientId: String, columnName: String, value: String) {
        val name = columnName.trim()
        if (name.isEmpty()) return
        val key = MetadataTableCacheStore.sessionAnnotationKey(noteClientId)
        val allTables = metadataTableCacheStore.allTables(instanceId)
        val table = metadataTableCacheStore.loadTable(instanceId, key) ?: MetadataTableDto(
            id = minOf(allTables.minOfOrNull { it.id } ?: 0L, 0L) - 1L,
            name = noteDao(instanceId).getByClientId(noteClientId)?.annotationText ?: BENCH_VALUES_TITLE,
            canEdit = true
        )
        val normalized = normalizedName(name)
        val columns = if (table.columns.any { normalizedName(it.name) == normalized }) {
            table.columns.map { if (normalizedName(it.name) == normalized) it.copy(value = value) else it }
        } else {
            val localId = minOf(allTables.flatMap { it.columns }.minOfOrNull { it.id } ?: 0L, 0L) - 1L
            table.columns + MetadataColumnDto(
                id = localId,
                name = name,
                displayName = name,
                type = "characteristics",
                columnPosition = (table.columns.maxOfOrNull { it.columnPosition } ?: -1) + 1,
                value = value
            )
        }
        metadataTableCacheStore.replaceTable(instanceId, key, table.copy(columns = columns))
    }

    suspend fun pushValue(instanceId: String?, noteClientId: String, columnName: String, value: String) {
        val noteServerId = noteDao(instanceId).getByClientId(noteClientId)?.serverId ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val api = apiClientProvider.sessionApi(baseUrl)
        var columnId = serverColumnId(instanceId, noteClientId, columnName)
        if (columnId == null) {
            refreshNoteTable(instanceId, noteClientId, noteServerId)
            columnId = serverColumnId(instanceId, noteClientId, columnName)
        }
        if (columnId != null) {
            api.updateSessionAnnotationColumnValue(auth, noteServerId, columnId, SessionAnnotationColumnValueRequest(value))
            metadataTableCacheStore.applyLocalColumnValueUpdate(
                instanceId,
                MetadataTableCacheStore.sessionAnnotationKey(noteClientId),
                columnId,
                value
            )
        } else {
            api.addSessionAnnotationColumn(auth, noteServerId, AddSessionAnnotationColumnRequest(name = columnName, value = value))
            refreshNoteTable(instanceId, noteClientId, noteServerId)
        }
    }

    suspend fun syncQueuedValue(instanceId: String?, noteClientId: String, payload: SetSessionAnnotationMetadataValuePayload) {
        pushValue(instanceId, noteClientId, payload.columnName, payload.value)
    }

    suspend fun refreshSessionNotes(instanceId: String?, sessionClientId: String) {
        val sessionServerId = sessionDao(instanceId).getByClientId(sessionClientId)?.serverId ?: return
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.sessionApi(baseUrl)
        val all = mutableListOf<SessionAnnotationDto>()
        var page = api.listSessionAnnotations(auth, sessionServerId)
        all += page.results
        while (true) {
            val next = page.next ?: break
            page = api.listSessionAnnotationsPage(next, auth)
            all += page.results
        }
        val dao = noteDao(instanceId)
        val syncedBeforeFetch = dao.allSyncedSessionNotes(sessionClientId)
        val authors = databaseProvider.databaseFor(instanceId).recordAuthorDao()
        for (dto in all) {
            authors.record(RecordAuthorKind.SessionAnnotation, dto.id, dto.annotationOwner, dto.annotationOwnerUsername)
            val existing = dao.getSessionNoteByServerId(dto.id)
            val entity = StepAnnotationEntity(
                clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                serverId = dto.id,
                annotationServerId = dto.annotation ?: existing?.annotationServerId,
                sessionClientId = sessionClientId,
                stepClientId = "",
                annotationText = dto.annotationText.orEmpty(),
                annotationType = dto.annotationType,
                pendingFileName = existing?.pendingFileName,
                fileUrl = dto.fileUrl ?: existing?.fileUrl,
                transcription = dto.transcription ?: existing?.transcription,
                transcriptionLanguage = dto.language ?: existing?.transcriptionLanguage,
                translation = dto.translation ?: existing?.translation,
                scratched = dto.scratched,
                order = dto.order,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            dao.upsert(entity)
            if (dto.metadataTableId != null) {
                refreshNoteTable(instanceId, entity.clientId, dto.id)
            }
        }
        val seen = all.map { it.id }.toSet()
        val stale = syncedBeforeFetch.filter { it.serverId !in seen }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    suspend fun refreshNoteTable(instanceId: String?, noteClientId: String, noteServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val dto = try {
            apiClientProvider.sessionApi(baseUrl).sessionAnnotationMetadataTable(auth, noteServerId)
        } catch (e: HttpException) {
            if (e.code() == 404) return
            throw e
        } catch (e: ApiError.Http) {
            if (e.status == 404) return
            throw e
        }
        adoptServerTable(instanceId, noteClientId, dto)
    }

    suspend fun adoptServerTable(instanceId: String?, noteClientId: String, dto: MetadataTableDto) {
        val key = MetadataTableCacheStore.sessionAnnotationKey(noteClientId)
        val pendingLocal = metadataTableCacheStore.loadTable(instanceId, key)?.columns
            ?.filter { it.id < 0 }
            ?.associateBy { normalizedName(it.name) }
            ?.toMutableMap()
            ?: mutableMapOf()
        val merged = dto.columns.map { column ->
            pendingLocal.remove(normalizedName(column.name))?.let { column.copy(value = it.value) } ?: column
        }
        metadataTableCacheStore.replaceTable(instanceId, key, dto.copy(columns = merged + pendingLocal.values))
    }

    private suspend fun serverColumnId(instanceId: String?, noteClientId: String, columnName: String): Long? {
        val table = loadNoteTable(instanceId, noteClientId) ?: return null
        if (table.id <= 0) return null
        val normalized = normalizedName(columnName)
        return table.columns.filter { it.id > 0 && normalizedName(it.name) == normalized }.minOfOrNull { it.id }
    }

    companion object {
        const val BENCH_VALUES_TITLE = "Bench values"
        private const val PREFERENCES_NAME = "bench_values_targets"

        fun normalizedName(name: String): String = name.trim().lowercase()
    }
}
