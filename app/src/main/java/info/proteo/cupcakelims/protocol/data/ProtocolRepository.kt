package info.proteo.cupcakelims.protocol.data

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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first CRUD + sync for Protocols/Sections/Steps (doc 03/04 Part 1).
 * Create: write to Room immediately, then attempt a live call if signed in;
 * a transport failure enqueues an outbox entry silently, any other error is
 * surfaced while the local row stays intact (doc 04 Part 3 point 1).
 */
@Singleton
class ProtocolRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository
) {
    private fun protocolDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolDao()
    private fun sectionDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolSectionDao()
    private fun stepDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolStepDao()

    fun observeProtocols(instanceId: String?): Flow<List<ProtocolEntity>> = protocolDao(instanceId).observeAll()

    suspend fun getProtocol(instanceId: String?, clientId: String): ProtocolEntity? =
        protocolDao(instanceId).getByClientId(clientId)

    suspend fun getSection(instanceId: String?, clientId: String): ProtocolSectionEntity? =
        sectionDao(instanceId).getByClientId(clientId)

    suspend fun getStep(instanceId: String?, clientId: String): ProtocolStepEntity? =
        stepDao(instanceId).getByClientId(clientId)

    suspend fun getStepByServerId(instanceId: String?, serverId: Long): ProtocolStepEntity? =
        stepDao(instanceId).getByServerId(serverId)

    fun observeProtocolWithSections(instanceId: String?, clientId: String): Flow<ProtocolWithSections?> =
        protocolDao(instanceId).observeWithSections(clientId)

    fun observeProtocolWithSectionsAndSteps(instanceId: String?, clientId: String): Flow<ProtocolWithSectionsAndSteps?> =
        protocolDao(instanceId).observeWithSectionsAndSteps(clientId)

    fun observeSectionWithSteps(instanceId: String?, sectionClientId: String): Flow<SectionWithSteps?> =
        stepDao(instanceId).observeSectionWithSteps(sectionClientId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    // ---- Creates (UI-facing, return Result so the UI can show a message) ----

    suspend fun createProtocol(instanceId: String?, title: String, description: String?, enabled: Boolean): Result<Unit> {
        val now = System.currentTimeMillis()
        val entity = ProtocolEntity(
            clientId = UUID.randomUUID().toString(),
            protocolTitle = title,
            protocolDescription = description,
            enabled = enabled,
            isLocallyAuthored = true,
            createdAt = now,
            updatedAt = now
        )
        protocolDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl)
                .createProtocol(auth, CreateProtocolRequest(title, description, enabled))
        }
        return result.fold(
            onSuccess = { dto ->
                protocolDao(instanceId).upsert(entity.copy(serverId = dto.id))
                Result.success(Unit)
            },
            onFailure = { error -> handleCreateFailure(instanceId, error, OutboxOperationType.CREATE_PROTOCOL, entity.clientId) }
        )
    }

    suspend fun createSection(instanceId: String?, protocolClientId: String, description: String): Result<Unit> {
        val protocol = protocolDao(instanceId).getByClientId(protocolClientId)
            ?: return Result.failure(IllegalStateException("Protocol not found"))
        val order = sectionDao(instanceId).countForProtocol(protocolClientId)
        val entity = ProtocolSectionEntity(
            clientId = UUID.randomUUID().toString(),
            protocolClientId = protocolClientId,
            sectionDescription = description,
            order = order
        )
        sectionDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        if (protocol.serverId == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SECTION, entity.clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl)
                .createSection(auth, CreateSectionRequest(protocol.serverId, description, order))
        }
        return result.fold(
            onSuccess = { dto ->
                sectionDao(instanceId).upsert(entity.copy(serverId = dto.id))
                Result.success(Unit)
            },
            onFailure = { error -> handleCreateFailure(instanceId, error, OutboxOperationType.CREATE_SECTION, entity.clientId) }
        )
    }

    suspend fun createStep(instanceId: String?, sectionClientId: String, description: String, durationMinutes: Int?): Result<Unit> {
        val section = sectionDao(instanceId).getByClientId(sectionClientId)
            ?: return Result.failure(IllegalStateException("Section not found"))
        val order = stepDao(instanceId).countForSection(sectionClientId)
        val entity = ProtocolStepEntity(
            clientId = UUID.randomUUID().toString(),
            sectionClientId = sectionClientId,
            stepDescription = description,
            order = order,
            stepDuration = durationMinutes?.let { it * 60 }
        )
        stepDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        val protocol = protocolDao(instanceId).getByClientId(section.protocolClientId)
        if (section.serverId == null || protocol?.serverId == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_STEP, entity.clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl)
                .createStep(auth, CreateStepRequest(protocol.serverId, section.serverId, description, order, entity.stepDuration))
        }
        return result.fold(
            onSuccess = { dto ->
                stepDao(instanceId).upsert(entity.copy(serverId = dto.id))
                Result.success(Unit)
            },
            onFailure = { error -> handleCreateFailure(instanceId, error, OutboxOperationType.CREATE_STEP, entity.clientId) }
        )
    }

    private suspend fun handleCreateFailure(
        instanceId: String?,
        error: Throwable,
        operationType: OutboxOperationType,
        relatedClientId: String
    ): Result<Unit> = if (error is ApiError.Transport) {
        outboxRepository.enqueue(instanceId, operationType, relatedClientId)
        Result.success(Unit)
    } else {
        Result.failure(error)
    }

    // ---- Outbox replay targets: re-read current local state, not a frozen snapshot ----

    suspend fun syncLocallyCreatedProtocol(instanceId: String?, clientId: String) {
        val entity = protocolDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.protocolApi(baseUrl)
            .createProtocol(auth, CreateProtocolRequest(entity.protocolTitle, entity.protocolDescription, entity.enabled))
        protocolDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun syncLocallyCreatedSection(instanceId: String?, clientId: String) {
        val entity = sectionDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val protocolServerId = protocolDao(instanceId).getByClientId(entity.protocolClientId)?.serverId
            ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.protocolApi(baseUrl)
            .createSection(auth, CreateSectionRequest(protocolServerId, entity.sectionDescription, entity.order, entity.sectionDuration))
        sectionDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun syncLocallyCreatedStep(instanceId: String?, clientId: String) {
        val entity = stepDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val section = sectionDao(instanceId).getByClientId(entity.sectionClientId) ?: throw SyncDependencyException()
        val sectionServerId = section.serverId ?: throw SyncDependencyException()
        val protocolServerId = protocolDao(instanceId).getByClientId(section.protocolClientId)?.serverId
            ?: throw SyncDependencyException()
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.protocolApi(baseUrl)
            .createStep(auth, CreateStepRequest(protocolServerId, sectionServerId, entity.stepDescription, entity.order, entity.stepDuration))
        stepDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    // ---- Pull sync ----

    /**
     * Full re-page-through-everything pull, server-always-wins (doc 03 §3).
     * Also diffs returned server-ID sets against the local cache and removes
     * rows no longer present — a deliberate fix for doc 08 gap #2 (iOS never
     * does this), safe because it's purely additive correctness.
     */
    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.protocolApi(baseUrl)

        val allProtocols = mutableListOf<ProtocolDto>()
        var page = api.listProtocols(auth)
        allProtocols += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listProtocolsPage(nextUrl, auth)
            allProtocols += page.results
        }

        val protocols = protocolDao(instanceId)
        val sections = sectionDao(instanceId)
        val steps = stepDao(instanceId)

        val seenProtocolServerIds = mutableSetOf<Long>()
        for (protocolDto in allProtocols) {
            seenProtocolServerIds += protocolDto.id
            val existingProtocol = protocols.getByServerId(protocolDto.id)
            val protocolClientId = existingProtocol?.clientId ?: UUID.randomUUID().toString()
            protocols.upsert(
                ProtocolEntity(
                    clientId = protocolClientId,
                    serverId = protocolDto.id,
                    protocolTitle = protocolDto.protocolTitle,
                    protocolDescription = protocolDto.protocolDescription,
                    enabled = protocolDto.enabled,
                    isLocallyAuthored = existingProtocol?.isLocallyAuthored ?: false,
                    createdAt = existingProtocol?.createdAt ?: System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            val seenSectionServerIds = mutableSetOf<Long>()
            for (sectionDto in protocolDto.sections) {
                seenSectionServerIds += sectionDto.id
                val existingSection = sections.getByServerId(sectionDto.id)
                val sectionClientId = existingSection?.clientId ?: UUID.randomUUID().toString()
                sections.upsert(
                    ProtocolSectionEntity(
                        clientId = sectionClientId,
                        serverId = sectionDto.id,
                        protocolClientId = protocolClientId,
                        sectionDescription = sectionDto.sectionDescription,
                        order = sectionDto.order,
                        sectionDuration = sectionDto.sectionDuration
                    )
                )

                val seenStepServerIds = mutableSetOf<Long>()
                for (stepDto in sectionDto.steps) {
                    seenStepServerIds += stepDto.id
                    val existingStep = steps.getByServerId(stepDto.id)
                    steps.upsert(
                        ProtocolStepEntity(
                            clientId = existingStep?.clientId ?: UUID.randomUUID().toString(),
                            serverId = stepDto.id,
                            sectionClientId = sectionClientId,
                            stepDescription = stepDto.stepDescription,
                            order = stepDto.order,
                            stepDuration = stepDto.stepDuration
                        )
                    )
                }
                val staleSteps = steps.allSyncedForSection(sectionClientId)
                    .filter { it.serverId !in seenStepServerIds }
                if (staleSteps.isNotEmpty()) steps.deleteByClientIds(staleSteps.map { it.clientId })
            }
            val staleSections = sections.allSyncedForProtocol(protocolClientId)
                .filter { it.serverId !in seenSectionServerIds }
            if (staleSections.isNotEmpty()) sections.deleteByClientIds(staleSections.map { it.clientId })
        }
        val staleProtocols = protocols.allSynced().filter { it.serverId !in seenProtocolServerIds }
        if (staleProtocols.isNotEmpty()) protocols.deleteByClientIds(staleProtocols.map { it.clientId })
    }

    // ---- Deletes (doc 04 Part 3 point 2: direct call, no outbox queuing).
    // Deliberate improvement over iOS: a never-synced local row can always be
    // deleted purely locally, since deletes were never outbox-eligible anyway.

    suspend fun deleteProtocol(instanceId: String?, clientId: String): Result<Unit> {
        val entity = protocolDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        return deleteEntity(
            instanceId = instanceId,
            clientId = clientId,
            serverId = entity.serverId,
            localDelete = { protocolDao(instanceId).deleteByClientIds(listOf(clientId)) },
            remoteDelete = { baseUrl, auth, serverId -> apiClientProvider.protocolApi(baseUrl).deleteProtocol(auth, serverId) }
        )
    }

    suspend fun deleteSection(instanceId: String?, clientId: String): Result<Unit> {
        val entity = sectionDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        return deleteEntity(
            instanceId = instanceId,
            clientId = clientId,
            serverId = entity.serverId,
            localDelete = { sectionDao(instanceId).deleteByClientIds(listOf(clientId)) },
            remoteDelete = { baseUrl, auth, serverId -> apiClientProvider.protocolApi(baseUrl).deleteSection(auth, serverId) }
        )
    }

    suspend fun deleteStep(instanceId: String?, clientId: String): Result<Unit> {
        val entity = stepDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        return deleteEntity(
            instanceId = instanceId,
            clientId = clientId,
            serverId = entity.serverId,
            localDelete = { stepDao(instanceId).deleteByClientIds(listOf(clientId)) },
            remoteDelete = { baseUrl, auth, serverId -> apiClientProvider.protocolApi(baseUrl).deleteStep(auth, serverId) }
        )
    }

    private suspend fun deleteEntity(
        instanceId: String?,
        clientId: String,
        serverId: Long?,
        localDelete: suspend () -> Unit,
        remoteDelete: suspend (baseUrl: String, auth: String, serverId: Long) -> Unit
    ): Result<Unit> {
        if (serverId == null) {
            localDelete()
            outboxRepository.cancelPendingFor(instanceId, clientId)
            return Result.success(Unit)
        }

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        val result = safeApiCall { remoteDelete(baseUrl, auth, serverId) }
        return result.fold(
            onSuccess = { localDelete(); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    // ---- Updates (doc 04 Part 3 point 2: direct call, no outbox queuing).
    // Same deliberate improvement as deletes: a never-synced local row is a
    // pure Room write, no network dependency.

    suspend fun updateProtocol(instanceId: String?, clientId: String, title: String, description: String?, enabled: Boolean): Result<Unit> {
        val entity = protocolDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Protocol not found"))
        if (entity.serverId == null) {
            protocolDao(instanceId).upsert(entity.copy(protocolTitle = title, protocolDescription = description, enabled = enabled))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl).updateProtocol(auth, entity.serverId, CreateProtocolRequest(title, description, enabled))
        }
        return result.fold(
            onSuccess = { dto ->
                protocolDao(instanceId).upsert(
                    entity.copy(protocolTitle = dto.protocolTitle, protocolDescription = dto.protocolDescription, enabled = dto.enabled)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateSection(instanceId: String?, clientId: String, description: String?): Result<Unit> {
        val entity = sectionDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Section not found"))
        if (entity.serverId == null) {
            sectionDao(instanceId).upsert(entity.copy(sectionDescription = description))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl).updateSection(auth, entity.serverId, UpdateSectionRequest(description))
        }
        return result.fold(
            onSuccess = { dto ->
                sectionDao(instanceId).upsert(entity.copy(sectionDescription = dto.sectionDescription))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateStep(instanceId: String?, clientId: String, description: String, durationMinutes: Int?): Result<Unit> {
        val entity = stepDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Step not found"))
        val duration = durationMinutes?.let { it * 60 }
        if (entity.serverId == null) {
            stepDao(instanceId).upsert(entity.copy(stepDescription = description, stepDuration = duration))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl).updateStep(auth, entity.serverId, UpdateStepRequest(description, duration))
        }
        return result.fold(
            onSuccess = { dto ->
                stepDao(instanceId).upsert(entity.copy(stepDescription = dto.stepDescription, stepDuration = dto.stepDuration))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }
}
