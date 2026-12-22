package info.proteo.cupcakelims.transcription.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed class DictationTermParent {
    data object Global : DictationTermParent()
    data class Project(val clientId: String, val serverId: Long?) : DictationTermParent()
    data class Protocol(val clientId: String, val serverId: Long?) : DictationTermParent()

    val scope: TranscriptionTermScope
        get() = when (this) {
            Global -> TranscriptionTermScope.GLOBAL
            is Project -> TranscriptionTermScope.PROJECT
            is Protocol -> TranscriptionTermScope.PROTOCOL
        }

    fun contains(term: TranscriptionTermEntity): Boolean = when (this) {
        Global -> term.termScope == TranscriptionTermScope.GLOBAL
        is Project -> term.termScope == TranscriptionTermScope.PROJECT &&
            (term.projectClientId == clientId || (serverId != null && term.projectServerId == serverId))
        is Protocol -> term.termScope == TranscriptionTermScope.PROTOCOL &&
            (term.protocolClientId == clientId || (serverId != null && term.protocolServerId == serverId))
    }
}

data class DictationTermContext(
    val protocolClientIds: Set<String> = emptySet(),
    val protocolServerIds: Set<Long> = emptySet(),
    val projectServerIds: Set<Long> = emptySet()
)

class DictationTermNotAllowedException : Exception("You can't change dictation terms here.")

object DictationTermMerge {
    fun vocabulary(
        terms: List<TranscriptionTermEntity>,
        protocolClientIds: Set<String>,
        protocolServerIds: Set<Long>,
        projectServerIds: Set<Long>,
        automatic: List<String>,
        limit: Int = ProtocolTranscriptionContext.MAX_TERMS
    ): List<String> {
        val active = terms.filter { !it.pendingDeletion }
        val protocolTerms = active.filter {
            it.termScope == TranscriptionTermScope.PROTOCOL &&
                (it.protocolClientId in protocolClientIds || (it.protocolServerId != null && it.protocolServerId in protocolServerIds))
        }
        val projectTerms = active.filter {
            it.termScope == TranscriptionTermScope.PROJECT && it.projectServerId != null && it.projectServerId in projectServerIds
        }
        val globalTerms = active.filter { it.termScope == TranscriptionTermScope.GLOBAL }
        val ordered = (protocolTerms + projectTerms + globalTerms).map { it.text } + automatic
        return TranscriptionHints.deduplicated(ordered).take(limit)
    }

    fun spokenForms(terms: List<TranscriptionTermEntity>): Map<String, String> =
        terms.filter { !it.pendingDeletion && it.spokenForm.isNotBlank() }
            .associate { it.spokenForm.trim() to it.text }
}

@Singleton
class TranscriptionTermRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val outboxRepository: OutboxRepository,
    private val transcriptionStore: TranscriptionStore
) {
    private fun dao(instanceId: String?) = databaseProvider.databaseFor(instanceId).transcriptionTermDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private suspend fun connection(instanceId: String?): Pair<String, String>? {
        val baseUrl = resolveBaseUrl(instanceId) ?: return null
        val auth = authHeader(instanceId) ?: return null
        return baseUrl to auth
    }

    fun observeTerms(instanceId: String?, parent: DictationTermParent): Flow<List<TranscriptionTermEntity>> =
        dao(instanceId).observeAll().map { terms -> terms.filter { !it.pendingDeletion && parent.contains(it) } }

    suspend fun allTerms(instanceId: String?): List<TranscriptionTermEntity> =
        dao(instanceId).all().filter { !it.pendingDeletion }

    suspend fun globalTexts(instanceId: String?): List<String> =
        allTerms(instanceId).filter { it.termScope == TranscriptionTermScope.GLOBAL }.map { it.text }

    suspend fun spokenForms(instanceId: String?): Map<String, String> =
        DictationTermMerge.spokenForms(allTerms(instanceId))

    suspend fun vocabulary(instanceId: String?, context: DictationTermContext, automatic: List<String>): List<String> =
        DictationTermMerge.vocabulary(
            dao(instanceId).all(),
            context.protocolClientIds,
            context.protocolServerIds,
            context.projectServerIds,
            automatic
        )

    suspend fun normalize(instanceId: String?, text: String, vocabulary: List<String>): String =
        SpokenTermNormalizer.normalize(text, vocabulary, spokenForms(instanceId))

    suspend fun addTerm(instanceId: String?, parent: DictationTermParent, text: String, spokenForm: String): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        val existing = allTerms(instanceId).filter { parent.contains(it) }
        if (existing.any { it.text.equals(trimmed, ignoreCase = true) }) return Result.success(Unit)
        val entity = TranscriptionTermEntity(
            clientId = UUID.randomUUID().toString(),
            text = trimmed,
            spokenForm = spokenForm.trim(),
            scope = parent.scope.wireValue,
            projectClientId = (parent as? DictationTermParent.Project)?.clientId,
            projectServerId = (parent as? DictationTermParent.Project)?.serverId,
            protocolClientId = (parent as? DictationTermParent.Protocol)?.clientId,
            protocolServerId = (parent as? DictationTermParent.Protocol)?.serverId
        )
        dao(instanceId).upsert(entity)
        if (instanceId == null) return Result.success(Unit)
        if (connection(instanceId) == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_TRANSCRIPTION_TERM, entity.clientId)
            return Result.success(Unit)
        }
        return runCatching { syncLocallyCreatedTerm(instanceId, entity.clientId) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (isForbidden(error)) {
                    dao(instanceId).deleteByClientId(entity.clientId)
                    Result.failure(DictationTermNotAllowedException())
                } else {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_TRANSCRIPTION_TERM, entity.clientId)
                    Result.success(Unit)
                }
            }
        )
    }

    suspend fun updateTerm(instanceId: String?, clientId: String, text: String, spokenForm: String): Result<Unit> {
        val original = dao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        val updated = original.copy(text = trimmed, spokenForm = spokenForm.trim(), pendingUpdate = original.serverId != null)
        dao(instanceId).upsert(updated)
        if (instanceId == null || original.serverId == null) return Result.success(Unit)
        if (connection(instanceId) == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_TRANSCRIPTION_TERM, clientId)
            return Result.success(Unit)
        }
        return runCatching { syncLocalUpdate(instanceId, clientId) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (isForbidden(error)) {
                    dao(instanceId).upsert(original)
                    Result.failure(DictationTermNotAllowedException())
                } else {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_TRANSCRIPTION_TERM, clientId)
                    Result.success(Unit)
                }
            }
        )
    }

    suspend fun deleteTerm(instanceId: String?, clientId: String): Result<Unit> {
        val original = dao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        val serverId = original.serverId
        if (serverId == null || instanceId == null) {
            dao(instanceId).deleteByClientId(clientId)
            outboxRepository.cancelPendingFor(instanceId, clientId)
            return Result.success(Unit)
        }
        dao(instanceId).upsert(original.copy(pendingDeletion = true))
        outboxRepository.cancelPendingFor(instanceId, clientId)
        if (connection(instanceId) == null) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_TRANSCRIPTION_TERM, clientId, serverId.toString())
            return Result.success(Unit)
        }
        return runCatching { syncDeletedTerm(instanceId, serverId) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (isForbidden(error)) {
                    dao(instanceId).upsert(original)
                    Result.failure(DictationTermNotAllowedException())
                } else {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.DELETE_TRANSCRIPTION_TERM, clientId, serverId.toString())
                    Result.success(Unit)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedTerm(instanceId: String?, clientId: String) {
        val local = dao(instanceId).getByClientId(clientId) ?: return
        if (local.serverId != null || local.pendingDeletion) return
        val request = createRequest(instanceId, local)
        val (baseUrl, auth) = connection(instanceId) ?: throw IOException("Not signed in")
        val dto = call { apiClientProvider.transcriptionTermApi(baseUrl).create(auth, request) }
        val current = dao(instanceId).getByClientId(clientId) ?: return
        dao(instanceId).upsert(
            current.copy(
                serverId = dto.id,
                projectServerId = dto.project ?: current.projectServerId,
                protocolServerId = dto.protocol ?: current.protocolServerId,
                canEdit = dto.canEdit ?: true
            )
        )
    }

    suspend fun syncLocalUpdate(instanceId: String?, clientId: String) {
        val local = dao(instanceId).getByClientId(clientId) ?: return
        val serverId = local.serverId ?: return
        if (local.pendingDeletion) return
        val (baseUrl, auth) = connection(instanceId) ?: throw IOException("Not signed in")
        val dto = call {
            apiClientProvider.transcriptionTermApi(baseUrl)
                .update(auth, serverId, UpdateTranscriptionTermRequest(local.text, local.spokenForm))
        }
        val current = dao(instanceId).getByClientId(clientId) ?: return
        dao(instanceId).upsert(current.copy(text = dto.text, spokenForm = dto.spokenForm.orEmpty(), pendingUpdate = false))
    }

    suspend fun syncDeletedTerm(instanceId: String?, serverId: Long) {
        val (baseUrl, auth) = connection(instanceId) ?: throw IOException("Not signed in")
        try {
            call { apiClientProvider.transcriptionTermApi(baseUrl).delete(auth, serverId) }
        } catch (error: ApiError.Http) {
            if (error.status != 404) throw error
        }
        dao(instanceId).deleteByServerId(serverId)
    }

    suspend fun refetchAll(instanceId: String?) {
        val (baseUrl, auth) = connection(instanceId) ?: return
        val api = apiClientProvider.transcriptionTermApi(baseUrl)
        val collected = mutableListOf<TranscriptionTermDto>()
        var page = call { api.list(auth) }
        collected += page.results
        while (true) {
            val next = page.next ?: break
            page = call { api.listPage(next, auth) }
            collected += page.results
        }
        replaceServerTerms(instanceId, collected)
    }

    suspend fun replaceServerTerms(instanceId: String?, dtos: List<TranscriptionTermDto>) {
        val database = databaseProvider.databaseFor(instanceId)
        val termDao = database.transcriptionTermDao()
        val projects = database.projectDao().all().filter { it.serverId != null }.associateBy { it.serverId!! }
        val protocols = database.protocolDao().all().filter { it.serverId != null }.associateBy { it.serverId!! }
        val local = termDao.all()
        val byServerId = local.filter { it.serverId != null }.associateBy { it.serverId!! }
        val incomingIds = dtos.map { it.id }.toSet()

        for (term in local) {
            val serverId = term.serverId ?: continue
            if (serverId !in incomingIds && !term.pendingUpdate && !term.pendingDeletion) {
                termDao.deleteByClientId(term.clientId)
            }
        }
        for (dto in dtos) {
            val existing = byServerId[dto.id]
            if (existing != null && (existing.pendingUpdate || existing.pendingDeletion)) continue
            termDao.upsert(
                TranscriptionTermEntity(
                    clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                    serverId = dto.id,
                    text = dto.text,
                    spokenForm = dto.spokenForm.orEmpty(),
                    scope = dto.scope,
                    projectClientId = dto.project?.let { projects[it]?.clientId },
                    projectServerId = dto.project,
                    protocolClientId = dto.protocol?.let { protocols[it]?.clientId },
                    protocolServerId = dto.protocol,
                    canEdit = dto.canEdit ?: true,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun importDeviceListIfNeeded(instanceId: String?) {
        val storageKey = instanceId ?: LOCAL_STORAGE_KEY
        if (transcriptionStore.isVocabularyImported(storageKey)) return
        val deviceTerms = transcriptionStore.customVocabulary.first()
        for (term in deviceTerms) {
            addTerm(instanceId, DictationTermParent.Global, term, "")
        }
        transcriptionStore.markVocabularyImported(storageKey)
    }

    private suspend fun createRequest(instanceId: String?, term: TranscriptionTermEntity): CreateTranscriptionTermRequest {
        val database = databaseProvider.databaseFor(instanceId)
        return when (term.termScope) {
            TranscriptionTermScope.GLOBAL -> CreateTranscriptionTermRequest(term.text, term.spokenForm, term.scope)
            TranscriptionTermScope.PROJECT -> {
                val serverId = term.projectServerId
                    ?: term.projectClientId?.let { database.projectDao().getByClientId(it)?.serverId }
                    ?: throw SyncDependencyException()
                CreateTranscriptionTermRequest(term.text, term.spokenForm, term.scope, project = serverId)
            }
            TranscriptionTermScope.PROTOCOL -> {
                val serverId = term.protocolServerId
                    ?: term.protocolClientId?.let { database.protocolDao().getByClientId(it)?.serverId }
                    ?: throw SyncDependencyException()
                CreateTranscriptionTermRequest(term.text, term.spokenForm, term.scope, protocol = serverId)
            }
        }
    }

    private suspend fun <T> call(block: suspend () -> T): T {
        val result = safeApiCall { block() }
        return result.getOrElse { error ->
            if (error is ApiError.Transport) throw IOException(error.message, error)
            throw error
        }
    }

    private fun isForbidden(error: Throwable): Boolean = error is ApiError.Http && error.status == 403

    companion object {
        const val LOCAL_STORAGE_KEY = "local"
    }
}
