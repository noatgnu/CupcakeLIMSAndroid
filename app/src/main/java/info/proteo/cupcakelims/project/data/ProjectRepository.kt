package info.proteo.cupcakelims.project.data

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
import java.io.IOException
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

@Singleton
class ProjectRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository
) {
    private fun projectDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).projectDao()

    fun observeProjects(instanceId: String?): Flow<List<ProjectEntity>> = projectDao(instanceId).observeAll()

    fun observeProject(instanceId: String?, clientId: String): Flow<ProjectEntity?> =
        projectDao(instanceId).observeByClientId(clientId)

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun createProject(instanceId: String?, name: String, description: String?): Result<Unit> {
        val entity = ProjectEntity(
            clientId = UUID.randomUUID().toString(),
            projectName = name,
            projectDescription = description,
            createdAt = System.currentTimeMillis()
        )
        projectDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(Unit)

        val result = safeApiCall {
            apiClientProvider.projectApi(baseUrl)
                .createProject(auth, CreateProjectRequest(name, description))
        }
        return result.fold(
            onSuccess = { dto ->
                projectDao(instanceId).upsert(entity.copy(serverId = dto.id))
                Result.success(Unit)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_PROJECT, entity.clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedProject(instanceId: String?, clientId: String) {
        val entity = projectDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val dto = apiClientProvider.projectApi(baseUrl)
            .createProject(auth, CreateProjectRequest(entity.projectName, entity.projectDescription))
        projectDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun updateProject(
        instanceId: String?,
        clientId: String,
        name: String,
        description: String?
    ): Result<Unit> {
        val entity = projectDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Project not found"))
        val serverId = entity.serverId
            ?: return Result.failure(IllegalStateException("Project must be synced before editing"))
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.projectApi(baseUrl)
                .updateProject(auth, serverId, UpdateProjectRequest(name, description))
        }.fold(
            onSuccess = { dto ->
                projectDao(instanceId).upsert(
                    entity.copy(projectName = dto.projectName, projectDescription = dto.projectDescription)
                )
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun deleteProject(instanceId: String?, clientId: String): Result<Unit> {
        val entity = projectDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Project not found"))
        val serverId = entity.serverId
        if (serverId == null) {
            projectDao(instanceId).deleteByClientId(clientId)
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.projectApi(baseUrl).deleteProject(auth, serverId) }.fold(
            onSuccess = { projectDao(instanceId).deleteByClientId(clientId); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    private fun parseTimestamp(value: String?): Long? =
        value?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    suspend fun refetchAll(instanceId: String?) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.projectApi(baseUrl)

        val all = mutableListOf<ProjectDto>()
        var page = api.listProjects(auth)
        all += page.results
        while (true) {
            val next = page.next ?: break
            page = api.listProjectsPage(next, auth)
            all += page.results
        }

        val dao = projectDao(instanceId)
        val upsertFromServer: suspend (ProjectDto) -> Unit = { dto ->
            val existing = dao.getByServerId(dto.id)
            dao.upsert(
                ProjectEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    projectName = dto.projectName,
                    projectDescription = dto.projectDescription,
                    sessionCount = dto.sessionCount,
                    createdAt = parseTimestamp(dto.createdAt)
                        ?: existing?.createdAt
                        ?: System.currentTimeMillis()
                )
            )
        }
        for (dto in all) upsertFromServer(dto)
        val seenServerIds = all.map { it.id }.toSet()
        val missing = MissingRecordCheck.confirmMissing(
            candidates = dao.allServerIds().filter { it !in seenServerIds },
            fetch = { id -> api.getProject(auth, id) },
            refresh = upsertFromServer
        )
        if (missing.isNotEmpty()) dao.markMissing(missing.toList(), System.currentTimeMillis())
        databaseProvider.databaseFor(instanceId).jobDao().relinkSyncedProjects()
    }

    fun observeAvailableProjects(instanceId: String?): Flow<List<ProjectEntity>> = projectDao(instanceId).observeAvailable()
}
