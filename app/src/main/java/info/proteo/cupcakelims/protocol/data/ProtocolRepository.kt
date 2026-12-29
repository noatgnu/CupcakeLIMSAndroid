package info.proteo.cupcakelims.protocol.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.record
import info.proteo.cupcakelims.data.sync.MissingRecordCheck
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.protocolsio.data.ImportProtocolFromAccountRequest
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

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
    private fun stepReagentDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).stepReagentDao()
    private fun ratingDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolRatingDao()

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

    suspend fun exportUrl(instanceId: String?, protocolServerId: Long): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.protocolApi(baseUrl).exportUrl(auth, protocolServerId).downloadUrl }
    }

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

    suspend fun createStep(instanceId: String?, sectionClientId: String, description: String, durationSeconds: Int?): Result<Unit> {
        val section = sectionDao(instanceId).getByClientId(sectionClientId)
            ?: return Result.failure(IllegalStateException("Section not found"))
        val order = stepDao(instanceId).countForSection(sectionClientId)
        val entity = ProtocolStepEntity(
            clientId = UUID.randomUUID().toString(),
            sectionClientId = sectionClientId,
            stepDescription = description,
            order = order,
            stepDuration = durationSeconds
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

    private suspend fun upsertProtocolGraph(
        protocolDto: ProtocolDto,
        protocols: ProtocolDao,
        sections: ProtocolSectionDao,
        steps: ProtocolStepDao
    ): String {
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
        return protocolClientId
    }


    fun observeStepReagents(instanceId: String?, stepClientId: String): Flow<List<StepReagentEntity>> =
        stepReagentDao(instanceId).observeForStep(stepClientId)

    suspend fun stepReagentNames(instanceId: String?): List<String> =
        stepReagentDao(instanceId).allReagentNames().filter { it.isNotBlank() }

    suspend fun searchReagents(instanceId: String?, query: String): List<ReagentDto> {
        val baseUrl = resolveBaseUrl(instanceId) ?: return emptyList()
        val auth = authHeader(instanceId) ?: return emptyList()
        return runCatching {
            apiClientProvider.protocolApi(baseUrl).searchReagents(auth, query.ifBlank { null }).results
        }.getOrDefault(emptyList())
    }

    suspend fun attachReagentToStep(
        instanceId: String?,
        stepClientId: String,
        reagentServerId: Long?,
        reagentName: String,
        reagentUnit: String,
        quantity: Double,
        scalable: Boolean,
        scalableFactor: Double
    ): Result<String> {
        val clientId = UUID.randomUUID().toString()
        val entity = StepReagentEntity(
            clientId = clientId,
            stepClientId = stepClientId,
            reagentServerId = reagentServerId,
            reagentName = reagentName.trim(),
            reagentUnit = reagentUnit.trim(),
            quantity = quantity,
            scalable = scalable,
            scalableFactor = scalableFactor
        )
        stepReagentDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(clientId)

        return try {
            syncLocallyCreatedStepReagent(instanceId, clientId)
            Result.success(clientId)
        } catch (error: SyncDependencyException) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_STEP_REAGENT, clientId)
            Result.success(clientId)
        } catch (error: IOException) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_STEP_REAGENT, clientId)
            Result.success(clientId)
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun syncLocallyCreatedStepReagent(instanceId: String?, clientId: String) {
        val dao = stepReagentDao(instanceId)
        val entity = dao.getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val stepServerId = stepDao(instanceId).getByClientId(entity.stepClientId)?.serverId
            ?: throw SyncDependencyException()

        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No base URL")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val api = apiClientProvider.protocolApi(baseUrl)

        val reagentServerId = entity.reagentServerId ?: api.createReagent(
            auth,
            CreateReagentRequest(entity.reagentName, entity.reagentUnit)
        ).id

        val dto = api.createStepReagent(
            auth,
            CreateStepReagentRequest(
                step = stepServerId,
                reagentId = reagentServerId,
                quantity = entity.quantity,
                scalable = entity.scalable,
                scalableFactor = entity.scalableFactor
            )
        )
        dao.upsert(
            entity.copy(
                serverId = dto.id,
                reagentServerId = dto.reagent.id,
                reagentName = dto.reagent.name,
                reagentUnit = dto.reagent.unit,
                quantity = dto.quantity,
                scalable = dto.scalable,
                scalableFactor = dto.scalableFactor
            )
        )
    }

    suspend fun updateStepReagent(
        instanceId: String?,
        clientId: String,
        quantity: Double,
        scalable: Boolean,
        scalableFactor: Double
    ): Result<Unit> {
        val dao = stepReagentDao(instanceId)
        val entity = dao.getByClientId(clientId) ?: return Result.success(Unit)
        dao.upsert(entity.copy(quantity = quantity, scalable = scalable, scalableFactor = scalableFactor))

        val serverId = entity.serverId ?: return Result.success(Unit)
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.success(Unit)
        val auth = authHeader(instanceId) ?: return Result.success(Unit)

        return safeApiCall {
            apiClientProvider.protocolApi(baseUrl).updateStepReagent(
                auth, serverId, UpdateStepReagentRequest(quantity, scalable, scalableFactor)
            )
            Unit
        }
    }

    suspend fun deleteStepReagent(instanceId: String?, clientId: String): Result<Unit> {
        val dao = stepReagentDao(instanceId)
        val entity = dao.getByClientId(clientId) ?: return Result.success(Unit)
        dao.deleteByClientIds(listOf(clientId))
        outboxRepository.cancelPendingFor(instanceId, clientId)

        val serverId = entity.serverId ?: return Result.success(Unit)
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.success(Unit)
        val auth = authHeader(instanceId) ?: return Result.success(Unit)

        return safeApiCall {
            apiClientProvider.protocolApi(baseUrl).deleteStepReagent(auth, serverId)
        }
    }

    suspend fun refetchStepReagents(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.protocolApi(baseUrl)
        val steps = stepDao(instanceId)
        val dao = stepReagentDao(instanceId)

        val all = mutableListOf<StepReagentDto>()
        var offset = 0
        while (true) {
            val page = api.listStepReagents(auth, 200, offset)
            all += page.results
            if (page.next == null || page.results.isEmpty()) break
            offset += page.results.size
        }

        val seen = mutableSetOf<Long>()
        for (dto in all) {
            val stepClientId = steps.getByServerId(dto.step)?.clientId ?: continue
            seen += dto.id
            val existing = dao.getByServerId(dto.id)
            dao.upsert(
                StepReagentEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    stepClientId = stepClientId,
                    reagentServerId = dto.reagent.id,
                    reagentName = dto.reagent.name,
                    reagentUnit = dto.reagent.unit,
                    quantity = dto.quantity,
                    scalable = dto.scalable,
                    scalableFactor = dto.scalableFactor
                )
            )
        }
        val stale = dao.allSynced().filter { it.serverId !in seen }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
    }

    suspend fun importFromProtocolsIo(instanceId: String?, url: String): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        return safeApiCall {
            val dto = apiClientProvider.protocolApi(baseUrl)
                .importFromProtocolsIo(auth, ImportProtocolFromUrlRequest(url.trim()))
            upsertProtocolGraph(dto, protocolDao(instanceId), sectionDao(instanceId), stepDao(instanceId))
        }
    }

    suspend fun importFromProtocolsIoAccount(instanceId: String?, protocolReference: String): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        return safeApiCall {
            val dto = apiClientProvider.protocolsIOApi(baseUrl)
                .importFromAccount(auth, ImportProtocolFromAccountRequest(protocolReference.trim()))
            upsertProtocolGraph(dto, protocolDao(instanceId), sectionDao(instanceId), stepDao(instanceId))
        }
    }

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

        val authors = databaseProvider.databaseFor(instanceId).recordAuthorDao()
        val seenProtocolServerIds = mutableSetOf<Long>()
        for (protocolDto in allProtocols) {
            seenProtocolServerIds += protocolDto.id
            authors.record(RecordAuthorKind.Protocol, protocolDto.id, protocolDto.owner, protocolDto.ownerUsername)
            upsertProtocolGraph(protocolDto, protocols, sections, steps)
        }
        val missing = MissingRecordCheck.confirmMissing(
            candidates = protocols.allSynced().mapNotNull { it.serverId }.filter { it !in seenProtocolServerIds },
            fetch = { id -> api.getProtocol(auth, id) },
            refresh = { protocolDto ->
                authors.record(RecordAuthorKind.Protocol, protocolDto.id, protocolDto.owner, protocolDto.ownerUsername)
                upsertProtocolGraph(protocolDto, protocols, sections, steps)
            }
        )
        if (missing.isNotEmpty()) protocols.markMissing(missing.toList(), System.currentTimeMillis())
    }

    fun observeAvailableProtocols(instanceId: String?): Flow<List<ProtocolEntity>> = protocolDao(instanceId).observeAvailable()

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

    suspend fun updateStep(instanceId: String?, clientId: String, description: String, durationSeconds: Int?): Result<Unit> {
        val entity = stepDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Step not found"))
        val duration = durationSeconds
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

    fun observeRating(instanceId: String?, protocolServerId: Long): Flow<ProtocolRatingEntity?> =
        ratingDao(instanceId).observeForProtocol(protocolServerId)

    suspend fun refetchMyRatings(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val dao = ratingDao(instanceId)
        val ratings = apiClientProvider.protocolApi(baseUrl).myRatings(auth)
        ratings.forEach { dao.upsert(it.toEntity()) }
        if (ratings.isEmpty()) dao.deleteAll() else dao.deleteMissing(ratings.map { it.protocol })
    }

    suspend fun rateProtocol(
        instanceId: String?,
        protocolServerId: Long,
        complexityRating: Int,
        durationRating: Int
    ): Result<ProtocolRatingEntity> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.protocolApi(baseUrl).rateProtocol(
                auth,
                RateProtocolRequest(protocolServerId, complexityRating, durationRating)
            )
        }
        return result.fold(
            onSuccess = { response ->
                val entity = response.rating.toEntity()
                ratingDao(instanceId).upsert(entity)
                Result.success(entity)
            },
            onFailure = { Result.failure(it) }
        )
    }

    private fun ProtocolRatingDto.toEntity() = ProtocolRatingEntity(
        protocolServerId = protocol,
        serverId = id,
        complexityRating = complexityRating,
        durationRating = durationRating
    )
}
