package info.proteo.cupcakelims.job.data

import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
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
import info.proteo.cupcakelims.metadata.data.AdvancedAutofillRequestDto
import info.proteo.cupcakelims.metadata.data.AdvancedAutofillResponseDto
import info.proteo.cupcakelims.metadata.data.BulkSampleValueEntry
import info.proteo.cupcakelims.metadata.data.BulkUpdateSampleValuesRequest
import info.proteo.cupcakelims.metadata.data.ColumnTemplateLookup
import info.proteo.cupcakelims.metadata.data.CreateMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.CreateMetadataTableTemplateRequest
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.CreateSamplePoolRequest
import info.proteo.cupcakelims.metadata.data.PatchMetadataColumnValueRequest
import info.proteo.cupcakelims.metadata.data.QueuedAddMetadataColumnPayload
import info.proteo.cupcakelims.metadata.data.QueuedBulkMetadataColumnValuesPayload
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import info.proteo.cupcakelims.metadata.data.RemoveSamplesRequestDto
import info.proteo.cupcakelims.metadata.data.SamplePoolDto
import info.proteo.cupcakelims.metadata.data.SamplesRemovedResponseDto
import info.proteo.cupcakelims.metadata.data.templateIdToSend
import info.proteo.cupcakelims.metadata.data.UpdateColumnValueRequest
import info.proteo.cupcakelims.metadata.data.UpdateMetadataColumnSettingsRequest
import info.proteo.cupcakelims.metadata.data.UpdateSamplePoolRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JobRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val metadataTableCacheStore: MetadataTableCacheStore
) {
    private val outboxJson = Json { ignoreUnknownKeys = true }
    private fun jobDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).jobDao()
    private fun projectDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).projectDao()

    fun observeJobs(instanceId: String?): Flow<List<JobEntity>> = jobDao(instanceId).observeAll()

    fun observeJob(instanceId: String?, clientId: String): Flow<JobEntity?> =
        jobDao(instanceId).observeByClientId(clientId)

    suspend fun getJob(instanceId: String?, clientId: String): JobEntity? =
        jobDao(instanceId).getByClientId(clientId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun fetchProjectColumnHistory(instanceId: String?, jobId: Long, columnName: String): ProjectColumnHistory {
        val baseUrl = resolveBaseUrl(instanceId) ?: return ProjectColumnHistory()
        val auth = authHeader(instanceId) ?: return ProjectColumnHistory()
        return safeApiCall {
            apiClientProvider.jobApi(baseUrl).projectColumnHistory(auth, jobId, columnName)
        }.getOrDefault(ProjectColumnHistory())
    }

    suspend fun createJob(instanceId: String?, jobName: String, jobType: String, projectClientId: String? = null): Result<Unit> {
        val now = System.currentTimeMillis()
        val project = projectClientId?.let { projectDao(instanceId).getByClientId(it) }
        val projectId = project?.serverId
        val entity = JobEntity(
            clientId = UUID.randomUUID().toString(),
            jobName = jobName,
            jobType = jobType,
            projectId = projectId,
            projectClientId = project?.clientId,
            isLocallyAuthored = true,
            createdAt = now,
            updatedAt = now
        )
        jobDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)
        if (project != null && projectId == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_JOB, entity.clientId)
            return Result.success(Unit)
        }

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).createJob(auth, CreateJobRequest(jobName, jobType, projectId))
        }
        return result.fold(
            onSuccess = { dto ->
                jobDao(instanceId).upsert(entity.copy(serverId = dto.id, status = dto.status))
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_JOB, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedJob(instanceId: String?, clientId: String) {
        val entity = jobDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val linkedProject = entity.projectClientId?.let { projectDao(instanceId).getByClientId(it) }
        if (linkedProject != null && linkedProject.serverId == null) {
            throw SyncDependencyException("Linked project has not synced yet")
        }
        val projectId = if (entity.projectClientId == null) entity.projectId else linkedProject?.serverId
        val dto = apiClientProvider.jobApi(baseUrl).createJob(auth, CreateJobRequest(entity.jobName, entity.jobType, projectId))
        jobDao(instanceId).upsert(
            entity.copy(serverId = dto.id, status = dto.status, projectId = projectId, projectClientId = linkedProject?.clientId)
        )
    }

    suspend fun updateProject(instanceId: String?, clientId: String, projectClientId: String?): Result<Unit> {
        val dao = jobDao(instanceId)
        val job = dao.getByClientId(clientId) ?: return Result.failure(IllegalStateException("Job not found"))
        val project = projectClientId?.let { projectDao(instanceId).getByClientId(it) }
        if (projectClientId != null && project == null) {
            return Result.failure(IllegalStateException("Project not found"))
        }
        val projectId = project?.serverId
        val serverId = job.serverId
        if (serverId == null) {
            dao.upsert(job.copy(projectId = projectId, projectClientId = project?.clientId))
            return Result.success(Unit)
        }
        if (project != null && projectId == null) {
            return Result.failure(IllegalStateException("This project has not synced yet. Sync it before linking it to a synced job."))
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(IllegalStateException("Not signed in"))

        return safeApiCall {
            val body = JsonObject(mapOf("project" to (projectId?.let(::JsonPrimitive) ?: JsonNull)))
            apiClientProvider.jobApi(baseUrl).updateProject(auth, serverId, body)
        }.map { dto ->
            val currentJob = dao.getByClientId(clientId)
            if (currentJob != null) {
                val linked = dto.project?.let { projectDao(instanceId).getByServerId(it) }
                dao.upsert(currentJob.copy(projectId = dto.project, projectClientId = linked?.clientId))
            }
        }
    }

    suspend fun submitJob(instanceId: String?, clientId: String): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.jobApi(baseUrl).submitJob(auth, serverId) }
        return result.fold(
            onSuccess = { response ->
                jobDao(instanceId).upsert(
                    entity.copy(status = response.job.status, submittedAt = response.job.submittedAt)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun cancelJob(instanceId: String?, clientId: String): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { apiClientProvider.jobApi(baseUrl).cancelJob(auth, serverId) }
        return result.fold(
            onSuccess = { response ->
                jobDao(instanceId).upsert(entity.copy(status = response.job.status))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateFunderCostCenter(instanceId: String?, clientId: String, funder: String?, costCenter: String?): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).updateFunderCostCenter(auth, serverId, fundingJson(funder, costCenter))
        }
        return result.fold(
            onSuccess = { dto ->
                jobDao(instanceId).upsert(entity.copy(funder = dto.funder, costCenter = dto.costCenter))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun jobDetails(instanceId: String?, clientId: String): Result<JobDetailsDto> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.jobApi(baseUrl).getJobDetails(auth, serverId) }
    }

    suspend fun updateJobDetails(instanceId: String?, clientId: String, update: JobDetailsUpdate): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.jobApi(baseUrl).updateJobDetails(auth, serverId, update.toJson()) }.fold(
            onSuccess = { dto ->
                jobDao(instanceId).upsert(entity.copy(jobName = dto.jobName))
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun jobAutocompleteFields(instanceId: String?): Result<JobAutocompleteFields> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { apiClientProvider.jobApi(baseUrl).autocompleteFields(auth) }
    }

    suspend fun updateJobLabGroup(instanceId: String?, clientId: String, labGroupServerId: Long?): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).updateLabGroup(auth, serverId, UpdateLabGroupRequest(labGroupServerId))
        }
        return result.fold(
            onSuccess = { dto ->
                jobDao(instanceId).upsert(
                    entity.copy(labGroupId = dto.labGroup, labGroupName = dto.labGroupName, staffUsernames = dto.staffUsernames)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateJobStaff(instanceId: String?, clientId: String, staffUserIds: List<Long>): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).updateStaff(auth, serverId, UpdateStaffRequest(staffUserIds))
        }
        return result.fold(
            onSuccess = { dto -> jobDao(instanceId).upsert(entity.copy(staffUsernames = dto.staffUsernames)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.jobApi(baseUrl)

        val allJobs = mutableListOf<JobDto>()
        var page = api.listJobs(auth)
        allJobs += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listJobsPage(nextUrl, auth)
            allJobs += page.results
        }

        val jobs = jobDao(instanceId)
        val seenServerIds = mutableSetOf<Long>()
        for (dto in allJobs) {
            seenServerIds += dto.id
            val existing = jobs.getByServerId(dto.id)
            jobs.upsert(
                JobEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    jobName = dto.jobName,
                    jobType = dto.jobType,
                    projectId = dto.project,
                    projectClientId = dto.project?.let { projectDao(instanceId).getByServerId(it)?.clientId },
                    status = dto.status,
                    submittedAt = dto.submittedAt,
                    completedAt = dto.completedAt,
                    funder = dto.funder,
                    costCenter = dto.costCenter,
                    labGroupId = dto.labGroup,
                    labGroupName = dto.labGroupName,
                    staffUsernames = dto.staffUsernames,
                    metadataTableId = dto.metadataTable,
                    metadataTableName = dto.metadataTableName,
                    canEditStaffOnlyColumns = dto.canEditStaffOnlyColumns,
                    ownerUsername = dto.userUsername,
                    instrumentServerId = dto.instrument,
                    isLocallyAuthored = existing?.isLocallyAuthored ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        val stale = jobs.allSynced().filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) jobs.deleteByClientIds(stale.map { it.clientId })
        jobs.relinkSyncedProjects()
    }

    suspend fun createMetadataTable(instanceId: String?, clientId: String, name: String, sampleCount: Int): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val templateResult = safeApiCall {
            apiClientProvider.metadataApi(baseUrl).createMetadataTableTemplate(auth, CreateMetadataTableTemplateRequest("$name Template"))
        }
        val template = templateResult.getOrElse { return Result.failure(it) }

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).createMetadataFromTemplate(
                auth, serverId, CreateMetadataFromTemplateRequest(template.id, sampleCount)
            )
        }
        return result.fold(
            onSuccess = { response ->
                jobDao(instanceId).upsert(
                    entity.copy(metadataTableId = response.metadataTable.id, metadataTableName = response.metadataTable.name)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun createMetadataTableFromExistingTemplate(
        instanceId: String?,
        clientId: String,
        templateId: Long,
        sampleCount: Int
    ): Result<Unit> {
        val entity = jobDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job not found"))
        val serverId = entity.serverId ?: return Result.failure(IllegalStateException("Job not synced yet"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.jobApi(baseUrl).createMetadataFromTemplate(
                auth, serverId, CreateMetadataFromTemplateRequest(templateId, sampleCount)
            )
        }
        return result.fold(
            onSuccess = { response ->
                jobDao(instanceId).upsert(
                    entity.copy(metadataTableId = response.metadataTable.id, metadataTableName = response.metadataTable.name)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun listMetadataTableTemplates(instanceId: String?, search: String?): Result<List<MetadataTableTemplateDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).listMetadataTableTemplates(auth, search?.ifBlank { null }).results
        }
    }

    suspend fun listColumnTemplates(instanceId: String?, search: String?): Result<List<MetadataColumnTemplateDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).listColumnTemplates(auth, search?.ifBlank { null }).results
        }
    }

    suspend fun groupedColumnTemplates(instanceId: String?, search: String?): Result<List<GroupedColumnTemplateDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).groupedColumnTemplates(auth, search?.ifBlank { null }).results
        }
    }

    fun observeMetadataTable(instanceId: String?, tableId: Long): Flow<MetadataTableDto?> =
        metadataTableCacheStore.observeTable(instanceId, MetadataTableCacheStore.tableKey(tableId))

    suspend fun loadCachedMetadataTable(instanceId: String?, tableId: Long): MetadataTableDto? =
        metadataTableCacheStore.loadTable(instanceId, MetadataTableCacheStore.tableKey(tableId))

    suspend fun fetchMetadataTable(instanceId: String?, tableId: Long): Result<MetadataTableDto> {
        val cacheKey = MetadataTableCacheStore.tableKey(tableId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            val cached = metadataTableCacheStore.loadTable(instanceId, cacheKey)
            return cached?.let { Result.success(it) }
                ?: Result.failure(ApiError.Transport(IOException("Not signed in")))
        }

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).getMetadataTable(auth, tableId) }.fold(
            onSuccess = { dto ->
                val protectedIds = outboxRepository.pendingOrConflictMetadataColumnIds(instanceId)
                metadataTableCacheStore.saveTable(instanceId, cacheKey, dto, preserveLocalColumnIds = protectedIds)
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

    suspend fun generateMetadataTableShareToken(instanceId: String?, tableId: Long): Result<String> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).generateShareToken(auth, tableId).shareToken }
    }

    suspend fun revokeMetadataTableShareToken(instanceId: String?, tableId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).revokeShareToken(auth, tableId) }
    }

    suspend fun advancedAutofill(instanceId: String?, tableId: Long, request: AdvancedAutofillRequestDto): Result<AdvancedAutofillResponseDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).advancedAutofill(auth, tableId, request) }
    }

    suspend fun removeSamples(instanceId: String?, tableId: Long, sampleIndices: List<Int>): Result<SamplesRemovedResponseDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).removeSamples(auth, tableId, RemoveSamplesRequestDto(sampleIndices))
        }
    }

    suspend fun addMetadataColumn(
        instanceId: String?,
        tableId: Long,
        name: String,
        type: String,
        value: String?,
        templateId: Long? = null,
        linkTemplate: Boolean = false
    ): Result<MetadataColumnDto> {
        val cacheKey = MetadataTableCacheStore.tableKey(tableId)
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) {
            return queueLocalAddColumn(instanceId, cacheKey, tableId, name, type, value, templateId, linkTemplate)
        }

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).createMetadataColumn(
                auth,
                CreateMetadataColumnRequest(tableId, name, type, value, template = templateId)
            )
        }.fold(
            onSuccess = { dto ->
                metadataTableCacheStore.appendServerColumn(instanceId, cacheKey, dto)
                Result.success(dto)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    queueLocalAddColumn(instanceId, cacheKey, tableId, name, type, value, templateId, linkTemplate)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    private suspend fun queueLocalAddColumn(
        instanceId: String?,
        cacheKey: String,
        tableId: Long,
        name: String,
        type: String,
        value: String?,
        templateId: Long?,
        linkTemplate: Boolean
    ): Result<MetadataColumnDto> {
        val localColumn = metadataTableCacheStore.applyLocalAddColumn(
            instanceId = instanceId,
            cacheKey = cacheKey,
            tableId = tableId,
            name = name,
            type = type,
            value = value,
            ontologyType = null
        )
        val payload = QueuedAddMetadataColumnPayload(
            scope = MetadataTableCacheStore.SCOPE_TABLE,
            ownerServerId = tableId,
            tableId = tableId,
            name = name,
            type = type,
            value = value,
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

    suspend fun updateMetadataColumnValue(
        instanceId: String?,
        columnId: Long,
        value: String,
        sampleIndices: List<Int>? = null,
        valueType: String = "default"
    ): Result<Boolean> {
        if (columnId > 0 && RestoredNotebookSummary.isRestoredKey(instanceId)) {
            return Result.failure(IllegalStateException("This metadata field came from the server, so it is read-only in this restored copy."))
        }
        val cachedMeta = metadataTableCacheStore.findColumnMetadata(instanceId, columnId)
        val tableId = cachedMeta?.first ?: 0L
        val expectedUpdatedAt = cachedMeta?.second?.updatedAt
        metadataTableCacheStore.applyLocalColumnValueUpdate(
            instanceId = instanceId,
            cacheKey = null,
            columnId = columnId,
            value = value,
            sampleIndices = sampleIndices,
            valueType = valueType
        )
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (columnId < 0 || baseUrl == null || auth == null) {
            enqueueColumnValueUpdate(instanceId, tableId, columnId, value, sampleIndices, valueType, expectedUpdatedAt)
            return Result.success(true)
        }

        val result = safeApiCall {
            apiClientProvider.metadataApi(baseUrl).updateColumnValue(
                auth,
                columnId,
                UpdateColumnValueRequest(
                    value = value,
                    sampleIndices = sampleIndices,
                    valueType = valueType,
                    expectedUpdatedAt = expectedUpdatedAt
                )
            )
        }
        return result.fold(
            onSuccess = { response ->
                metadataTableCacheStore.updateSingleColumn(instanceId, response.column)
                Result.success(false)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    enqueueColumnValueUpdate(instanceId, tableId, columnId, value, sampleIndices, valueType, expectedUpdatedAt)
                    Result.success(true)
                } else {
                    restoreServerColumn(instanceId, baseUrl, auth, columnId)
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun bulkUpdateMetadataColumnValues(
        instanceId: String?,
        columnId: Long,
        updates: List<BulkSampleValueEntry>,
        tableId: Long? = null
    ): Result<Boolean> {
        if (updates.isEmpty()) return Result.success(false)
        if (columnId > 0 && RestoredNotebookSummary.isRestoredKey(instanceId)) {
            return Result.failure(IllegalStateException("This metadata field came from the server, so it is read-only in this restored copy."))
        }
        val cachedMeta = metadataTableCacheStore.findColumnMetadata(instanceId, columnId)
        val resolvedTableId = tableId ?: cachedMeta?.first ?: 0L
        val expectedUpdatedAt = cachedMeta?.second?.updatedAt
        metadataTableCacheStore.applyLocalBulkSampleValueUpdates(
            instanceId = instanceId,
            cacheKey = null,
            columnId = columnId,
            updates = updates
        )
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (columnId < 0 || baseUrl == null || auth == null) {
            enqueueBulkColumnValuesUpdate(instanceId, resolvedTableId, columnId, updates, expectedUpdatedAt)
            return Result.success(true)
        }

        val result = safeApiCall {
            apiClientProvider.metadataApi(baseUrl).bulkUpdateSampleValues(
                auth,
                columnId,
                BulkUpdateSampleValuesRequest(
                    updates = updates,
                    expectedUpdatedAt = expectedUpdatedAt
                )
            )
        }
        return result.fold(
            onSuccess = { response ->
                metadataTableCacheStore.updateSingleColumn(instanceId, response.column)
                Result.success(false)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    enqueueBulkColumnValuesUpdate(instanceId, resolvedTableId, columnId, updates, expectedUpdatedAt)
                    Result.success(true)
                } else {
                    restoreServerColumn(instanceId, baseUrl, auth, columnId)
                    Result.failure(error)
                }
            }
        )
    }

    private suspend fun enqueueColumnValueUpdate(
        instanceId: String?,
        tableId: Long,
        columnId: Long,
        value: String,
        sampleIndices: List<Int>? = null,
        valueType: String = "default",
        expectedUpdatedAt: String? = null
    ) {
        val payload = QueuedMetadataValueUpdatePayload(
            scope = MetadataTableCacheStore.SCOPE_TABLE,
            ownerServerId = tableId,
            columnId = columnId,
            value = value,
            sampleIndices = sampleIndices,
            valueType = valueType,
            expectedUpdatedAt = expectedUpdatedAt
        )
        outboxRepository.enqueueOrMergeMetadataColumnValue(instanceId, payload)
    }

    private suspend fun enqueueBulkColumnValuesUpdate(
        instanceId: String?,
        tableId: Long,
        columnId: Long,
        updates: List<BulkSampleValueEntry>,
        expectedUpdatedAt: String? = null
    ) {
        val payload = QueuedBulkMetadataColumnValuesPayload(
            scope = MetadataTableCacheStore.SCOPE_TABLE,
            ownerServerId = tableId,
            columnId = columnId,
            updates = updates,
            expectedUpdatedAt = expectedUpdatedAt
        )
        outboxRepository.enqueueOrMergeBulkMetadataColumnValues(instanceId, payload)
    }

    suspend fun syncQueuedAddMetadataColumn(instanceId: String?, payload: QueuedAddMetadataColumnPayload): Long {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val cacheKey = MetadataTableCacheStore.tableKey(payload.tableId)
        val latestValue = metadataTableCacheStore.currentLocalColumnValue(instanceId, cacheKey, payload.localColumnId) ?: payload.value
        val api = apiClientProvider.metadataApi(baseUrl)
        val templateId = payload.templateIdToSend(
            ColumnTemplateLookup.from(api, auth),
            metadataTableCacheStore.loadTable(instanceId, cacheKey)?.columns.orEmpty()
        )
        val dto = api.createMetadataColumn(
            auth,
            CreateMetadataColumnRequest(payload.tableId, payload.name, payload.type, latestValue, payload.ontologyType, templateId)
        )
        metadataTableCacheStore.replaceLocalColumn(instanceId, cacheKey, payload.localColumnId, dto)
        return dto.id
    }

    private suspend fun restoreServerColumn(instanceId: String?, baseUrl: String, auth: String, columnId: Long) {
        safeApiCall { apiClientProvider.metadataApi(baseUrl).getMetadataColumn(auth, columnId) }
            .onSuccess { metadataTableCacheStore.updateSingleColumn(instanceId, it) }
    }

    suspend fun syncQueuedUpdateMetadataColumnValue(instanceId: String?, payload: QueuedMetadataValueUpdatePayload): String? {
        if (payload.columnId < 0) {
            throw SyncDependencyException("Waiting for metadata column to sync first")
        }
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val response = apiClientProvider.metadataApi(baseUrl).updateColumnValue(
            auth,
            payload.columnId,
            UpdateColumnValueRequest(
                value = payload.value,
                sampleIndices = payload.sampleIndices,
                valueType = payload.valueType,
                expectedUpdatedAt = payload.expectedUpdatedAt
            )
        )
        metadataTableCacheStore.updateSingleColumn(instanceId, response.column)
        return response.column.updatedAt
    }

    suspend fun syncQueuedBulkUpdateMetadataColumnValues(
        instanceId: String?,
        payload: QueuedBulkMetadataColumnValuesPayload
    ): String? {
        if (payload.columnId < 0) {
            throw SyncDependencyException("Waiting for metadata column to sync first")
        }
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val response = apiClientProvider.metadataApi(baseUrl).bulkUpdateSampleValues(
            auth,
            payload.columnId,
            BulkUpdateSampleValuesRequest(
                updates = payload.updates,
                expectedUpdatedAt = payload.expectedUpdatedAt
            )
        )
        metadataTableCacheStore.updateSingleColumn(instanceId, response.column)
        return response.column.updatedAt
    }

    suspend fun refreshMetadataTableFromServer(instanceId: String?, tableId: Long): Result<MetadataTableDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val result = safeApiCall { apiClientProvider.metadataApi(baseUrl).getMetadataTable(auth, tableId) }
        result.onSuccess { table ->
            metadataTableCacheStore.saveTable(instanceId, MetadataTableCacheStore.tableKey(tableId), table)
        }
        return result
    }

    suspend fun updateMetadataColumnSettings(
        instanceId: String?,
        columnId: Long,
        request: UpdateMetadataColumnSettingsRequest
    ): Result<MetadataColumnDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).updateMetadataColumnSettings(auth, columnId, request) }
    }

    suspend fun removeMetadataColumn(instanceId: String?, columnId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).deleteMetadataColumn(auth, columnId) }
    }

    suspend fun listSamplePools(instanceId: String?, metadataTableId: Long): Result<List<SamplePoolDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).listSamplePools(auth, metadataTableId).results
        }
    }

    suspend fun createSamplePool(
        instanceId: String?,
        metadataTableId: Long,
        poolName: String,
        poolDescription: String?,
        pooledOnlySamples: List<Int>,
        pooledAndIndependentSamples: List<Int>,
        isReference: Boolean
    ): Result<SamplePoolDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).createSamplePool(
                auth,
                CreateSamplePoolRequest(metadataTableId, poolName, poolDescription, pooledOnlySamples, pooledAndIndependentSamples, isReference)
            )
        }
    }

    suspend fun updateSamplePool(
        instanceId: String?,
        poolId: Long,
        poolName: String,
        poolDescription: String?,
        pooledOnlySamples: List<Int>,
        pooledAndIndependentSamples: List<Int>,
        isReference: Boolean
    ): Result<SamplePoolDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.metadataApi(baseUrl).updateSamplePool(
                auth, poolId,
                UpdateSamplePoolRequest(poolName, poolDescription, pooledOnlySamples, pooledAndIndependentSamples, isReference)
            )
        }
    }

    suspend fun deleteSamplePool(instanceId: String?, poolId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.metadataApi(baseUrl).deleteSamplePool(auth, poolId) }
    }
}
