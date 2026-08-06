package info.proteo.cupcakelims.session.data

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
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first CRUD + sync for Sessions (doc 03/04 Part 2, §11).
 * Same create/replay/pull shape as `ProtocolRepository`, except a session's
 * only "parent" dependency is the set of protocols it's attached to —
 * mirrors iOS's dual `protocolServerIDs`/`protocolClientIDs` arrays and its
 * `allProtocolsResolved` gate (doc 03 §4): sync is blocked, not silently
 * partial, until every attached protocol has a serverId.
 */
@Singleton
class SessionRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val protocolRepository: ProtocolRepository
) {
    private fun sessionDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).sessionDao()
    private fun protocolDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolDao()
    private fun stepAnnotationDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).stepAnnotationDao()

    fun observeSessions(instanceId: String?): Flow<List<SessionEntity>> = sessionDao(instanceId).observeAll()

    fun observeSession(instanceId: String?, clientId: String): Flow<SessionEntity?> =
        sessionDao(instanceId).observeByClientId(clientId)

    suspend fun getSession(instanceId: String?, clientId: String): SessionEntity? =
        sessionDao(instanceId).getByClientId(clientId)

    suspend fun protocolsFor(instanceId: String?, session: SessionEntity): List<ProtocolEntity> {
        if (session.protocolClientIds.isEmpty()) return emptyList()
        val dao = protocolDao(instanceId)
        return session.protocolClientIds.mapNotNull { dao.getByClientId(it) }
    }

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun createSession(
        instanceId: String?,
        name: String?,
        enabled: Boolean,
        protocolClientIds: List<String>
    ): Result<Unit> {
        val protocolDao = protocolDao(instanceId)
        val attachedProtocols = protocolClientIds.mapNotNull { protocolDao.getByClientId(it) }
        val entity = SessionEntity(
            clientId = UUID.randomUUID().toString(),
            name = name,
            enabled = enabled,
            protocolClientIds = protocolClientIds,
            protocolServerIds = attachedProtocols.mapNotNull { it.serverId },
            isLocallyAuthored = true,
            createdAt = System.currentTimeMillis()
        )
        sessionDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        val allProtocolsResolved = attachedProtocols.size == protocolClientIds.size &&
            attachedProtocols.all { it.serverId != null }
        if (!allProtocolsResolved) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION, entity.clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl)
                .createSession(auth, CreateSessionRequest(name, enabled, entity.protocolServerIds))
        }
        return result.fold(
            onSuccess = { dto ->
                sessionDao(instanceId).upsert(entity.copy(serverId = dto.id, status = dto.status))
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedSession(instanceId: String?, clientId: String) {
        val entity = sessionDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return

        val protocolDao = protocolDao(instanceId)
        val resolvedServerIds = entity.protocolClientIds.map { cid ->
            protocolDao.getByClientId(cid)?.serverId ?: throw SyncDependencyException()
        }
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.sessionApi(baseUrl)
            .createSession(auth, CreateSessionRequest(entity.name, entity.enabled, resolvedServerIds))
        sessionDao(instanceId).upsert(entity.copy(serverId = dto.id, status = dto.status, protocolServerIds = resolvedServerIds))
    }

    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.sessionApi(baseUrl)
        val protocolDao = protocolDao(instanceId)

        val allSessions = mutableListOf<SessionDto>()
        var page = api.listSessions(auth)
        allSessions += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listSessionsPage(nextUrl, auth)
            allSessions += page.results
        }

        val dao = sessionDao(instanceId)
        val seenServerIds = mutableSetOf<Long>()
        for (dto in allSessions) {
            seenServerIds += dto.id
            val existing = dao.getByServerId(dto.id)
            val resolvedClientIds = dto.protocols.mapNotNull { protocolDao.getByServerId(it)?.clientId }
            dao.upsert(
                SessionEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    name = dto.name,
                    enabled = dto.enabled,
                    status = dto.status,
                    protocolServerIds = dto.protocols,
                    protocolClientIds = resolvedClientIds,
                    isLocallyAuthored = existing?.isLocallyAuthored ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }
        val stale = dao.allSynced().filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    /** Doc 04 Part 3 point 2: direct call, no outbox queuing — same pattern as `ProtocolRepository`. */
    suspend fun deleteSession(instanceId: String?, clientId: String): Result<Unit> {
        val entity = sessionDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        if (entity.serverId == null) {
            sessionDao(instanceId).deleteByClientIds(listOf(clientId))
            outboxRepository.cancelPendingFor(instanceId, clientId)
            return Result.success(Unit)
        }

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        val result = safeApiCall { apiClientProvider.sessionApi(baseUrl).deleteSession(auth, entity.serverId) }
        return result.fold(
            onSuccess = {
                sessionDao(instanceId).deleteByClientIds(listOf(clientId))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    /** Doc 04 §12: name/public toggle only — doesn't touch protocol attachments. */
    suspend fun updateSession(instanceId: String?, clientId: String, name: String?, enabled: Boolean): Result<Unit> {
        val entity = sessionDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Session not found"))
        if (entity.serverId == null) {
            sessionDao(instanceId).upsert(entity.copy(name = name, enabled = enabled))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl).updateSession(auth, entity.serverId, UpdateSessionRequest(name, enabled))
        }
        return result.fold(
            onSuccess = { dto ->
                sessionDao(instanceId).upsert(entity.copy(name = dto.name, enabled = dto.enabled, status = dto.status))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    fun observeStepAnnotations(instanceId: String?, sessionClientId: String): Flow<List<StepAnnotationEntity>> =
        stepAnnotationDao(instanceId).observeForSession(sessionClientId)

    suspend fun createStepAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        text: String
    ): Result<Unit> {
        val entity = StepAnnotationEntity(
            clientId = UUID.randomUUID().toString(),
            sessionClientId = sessionClientId,
            stepClientId = stepClientId,
            annotationText = text,
            createdAt = System.currentTimeMillis()
        )
        stepAnnotationDao(instanceId).upsert(entity)

        val session = sessionDao(instanceId).getByClientId(sessionClientId)
        val step = protocolRepository.getStep(instanceId, stepClientId)
        val sessionServerId = session?.serverId
        val stepServerId = step?.serverId
        if (sessionServerId == null || stepServerId == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_TEXT_ANNOTATION, entity.clientId)
            return Result.success(Unit)
        }

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl).createStepAnnotation(
                auth,
                CreateStepAnnotationRequest(
                    sessionServerId, stepServerId, entity.order,
                    AnnotationDataPayload(annotationType = "text", annotation = text, autoTranscribe = false)
                )
            )
        }
        return result.fold(
            onSuccess = { dto -> stepAnnotationDao(instanceId).upsert(entity.copy(serverId = dto.id)); Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_TEXT_ANNOTATION, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedStepAnnotation(instanceId: String?, clientId: String) {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val sessionServerId = sessionDao(instanceId).getByClientId(entity.sessionClientId)?.serverId
            ?: throw SyncDependencyException()
        val stepServerId = protocolRepository.getStep(instanceId, entity.stepClientId)?.serverId
            ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")

        val dto = apiClientProvider.sessionApi(baseUrl).createStepAnnotation(
            auth,
            CreateStepAnnotationRequest(
                sessionServerId, stepServerId, entity.order,
                AnnotationDataPayload(annotationType = "text", annotation = entity.annotationText, autoTranscribe = false)
            )
        )
        stepAnnotationDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun refetchStepAnnotations(instanceId: String?, sessionClientId: String, sessionServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.sessionApi(baseUrl)

        val allAnnotations = mutableListOf<StepAnnotationDto>()
        var page = api.listStepAnnotationsForSession(auth, sessionServerId)
        allAnnotations += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listStepAnnotationsPage(nextUrl, auth)
            allAnnotations += page.results
        }

        val dao = stepAnnotationDao(instanceId)
        val seenServerIds = mutableSetOf<Long>()
        for (dto in allAnnotations) {
            val stepClientId = protocolRepository.getStepByServerId(instanceId, dto.step)?.clientId ?: continue
            seenServerIds += dto.id
            dao.upsert(
                StepAnnotationEntity(
                    clientId = UUID.randomUUID().toString(),
                    serverId = dto.id,
                    sessionClientId = sessionClientId,
                    stepClientId = stepClientId,
                    annotationText = dto.annotationText.orEmpty(),
                    scratched = dto.scratched,
                    order = dto.order,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        val stale = dao.allSyncedForSession(sessionClientId).filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    suspend fun setStepAnnotationScratched(instanceId: String?, clientId: String, scratched: Boolean): Result<Unit> {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Annotation not found"))
        val serverId = entity.serverId
        if (serverId == null) {
            stepAnnotationDao(instanceId).upsert(entity.copy(scratched = scratched))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl)
                .updateStepAnnotation(auth, serverId, UpdateStepAnnotationRequest(AnnotationDataPayload(scratched = scratched)))
        }
        return result.fold(
            onSuccess = { stepAnnotationDao(instanceId).upsert(entity.copy(scratched = scratched)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun deleteStepAnnotation(instanceId: String?, clientId: String): Result<Unit> {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Annotation not found"))
        val serverId = entity.serverId
        if (serverId == null) {
            stepAnnotationDao(instanceId).deleteByClientIds(listOf(clientId))
            outboxRepository.cancelPendingFor(instanceId, clientId)
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.sessionApi(baseUrl).deleteStepAnnotation(auth, serverId) }
        return result.fold(
            onSuccess = { stepAnnotationDao(instanceId).deleteByClientIds(listOf(clientId)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }
}
