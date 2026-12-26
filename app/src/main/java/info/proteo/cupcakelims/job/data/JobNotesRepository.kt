package info.proteo.cupcakelims.job.data

import androidx.room.withTransaction
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class JobNoteRole(val wireValue: String) {
    USER("user"),
    STAFF("staff")
}

@Singleton
class JobNotesRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val pendingAnnotationFileStorage: PendingAnnotationFileStorage,
    private val transcriptionQueue: TranscriptionQueue
) {
    private fun noteDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).jobNoteDao()
    private fun jobDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).jobDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private suspend fun api(instanceId: String?): Pair<JobApi, String> {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        return apiClientProvider.jobApi(baseUrl) to auth
    }

    private fun allowsLegacyFiles(instanceId: String?): Boolean =
        !RestoredNotebookSummary.isRestoredKey(instanceId) && !TutorialNotebook.isTutorialKey(instanceId)

    fun observeNotes(instanceId: String?, jobClientId: String): Flow<List<JobNoteEntity>> =
        noteDao(instanceId).observeForJob(jobClientId)

    suspend fun contains(instanceId: String?, clientId: String): Boolean =
        noteDao(instanceId).getByClientId(clientId) != null

    suspend fun refresh(instanceId: String?, jobClientId: String): Result<Unit> = safeApiCall {
        val jobServerId = jobDao(instanceId).getByClientId(jobClientId)?.serverId ?: return@safeApiCall
        val (api, auth) = api(instanceId)
        val notes = mutableListOf<JobNoteDto>()
        var page = api.listJobNotes(auth, jobServerId)
        notes += page.results
        while (true) {
            val next = page.next ?: break
            page = api.listJobNotesPage(next, auth)
            notes += page.results
        }
        replaceServerNotes(instanceId, jobClientId, notes.filter { it.annotationType != "booking" })
    }

    internal suspend fun replaceServerNotes(instanceId: String?, jobClientId: String, dtos: List<JobNoteDto>) {
        val database = databaseProvider.databaseFor(instanceId)
        database.withTransaction {
            val dao = database.jobNoteDao()
            val existing = dao.forJob(jobClientId)
            val byServerId = existing.filter { it.serverId != null }.associateBy { it.serverId!! }
            val fetched = dtos.map { it.id }.toSet()
            val removed = existing.filter { it.serverId != null && it.serverId !in fetched }.map { it.clientId }
            if (removed.isNotEmpty()) dao.deleteByClientIds(removed)
            for (dto in dtos) {
                val current = byServerId[dto.id]
                dao.upsert(applyServer(dto, current ?: JobNoteEntity(
                    clientId = UUID.randomUUID().toString(),
                    serverId = dto.id,
                    jobClientId = jobClientId,
                    createdAt = System.currentTimeMillis()
                )))
            }
        }
    }

    private fun applyServer(dto: JobNoteDto, entity: JobNoteEntity): JobNoteEntity = entity.copy(
        serverId = dto.id,
        annotationServerId = dto.annotation,
        annotationText = dto.annotationText.orEmpty(),
        annotationType = dto.annotationType ?: "text",
        role = dto.role,
        order = dto.order,
        authorUsername = dto.annotationUser,
        transcription = dto.transcription,
        transcriptionLanguage = dto.language,
        translation = dto.translation,
        transcribed = dto.transcribed ?: (dto.transcription != null),
        fileUrl = dto.fileUrl,
        scratched = dto.scratched ?: false,
        canEdit = dto.canEdit ?: false,
        canDelete = dto.canDelete ?: false,
        createdAt = dto.createdAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: entity.createdAt
    )

    private suspend fun nextOrder(instanceId: String?, jobClientId: String): Int =
        (noteDao(instanceId).forJob(jobClientId).maxOfOrNull { it.order } ?: -1) + 1

    suspend fun addTextNote(instanceId: String?, jobClientId: String, text: String, role: JobNoteRole?): Result<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("A note needs some text"))
        val entity = JobNoteEntity(
            clientId = UUID.randomUUID().toString(),
            jobClientId = jobClientId,
            annotationText = trimmed,
            role = role?.wireValue.orEmpty(),
            order = nextOrder(instanceId, jobClientId),
            createdAt = System.currentTimeMillis()
        )
        noteDao(instanceId).upsert(entity)
        return syncOrQueue(instanceId, entity.clientId, OutboxOperationType.CREATE_JOB_TEXT_NOTE) {
            syncLocallyCreatedTextNote(instanceId, entity.clientId)
        }
    }

    suspend fun addFileNote(
        instanceId: String?,
        jobClientId: String,
        bytes: ByteArray,
        fileExtension: String,
        annotationType: String,
        role: JobNoteRole?,
        transcription: String? = null,
        languageCode: String? = null,
        translation: String? = null,
        onPersisted: suspend (String) -> Unit = {}
    ): Result<String> {
        val clientId = UUID.randomUUID().toString()
        val fileName = pendingAnnotationFileStorage.persist(bytes, clientId, fileExtension, PendingAnnotationFileStorage.contextKey(instanceId))
        val entity = JobNoteEntity(
            clientId = clientId,
            jobClientId = jobClientId,
            annotationType = annotationType,
            role = role?.wireValue.orEmpty(),
            order = nextOrder(instanceId, jobClientId),
            transcription = transcription,
            transcriptionLanguage = transcription?.let { languageCode },
            translation = transcription?.let { translation },
            transcribed = transcription != null,
            pendingFileName = fileName,
            createdAt = System.currentTimeMillis()
        )
        noteDao(instanceId).upsert(entity)
        onPersisted(clientId)
        return syncOrQueue(instanceId, clientId, OutboxOperationType.CREATE_JOB_FILE_NOTE) {
            syncLocallyCreatedFileNote(instanceId, clientId)
        }
    }

    private suspend fun syncOrQueue(
        instanceId: String?,
        clientId: String,
        operation: OutboxOperationType,
        block: suspend () -> Unit
    ): Result<String> {
        if (resolveBaseUrl(instanceId) == null || authHeader(instanceId) == null) {
            outboxRepository.enqueue(instanceId, operation, clientId)
            return Result.success(clientId)
        }
        val outcome = runCatching { block() }
        val error = outcome.exceptionOrNull() ?: return Result.success(clientId)
        return if (error is ApiError.Transport || error is SyncDependencyException || error is IOException) {
            outboxRepository.enqueue(instanceId, operation, clientId)
            Result.success(clientId)
        } else {
            Result.failure(error)
        }
    }

    suspend fun syncLocallyCreatedTextNote(instanceId: String?, clientId: String) {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val jobServerId = jobDao(instanceId).getByClientId(entity.jobClientId)?.serverId ?: throw SyncDependencyException()
        val (api, auth) = api(instanceId)
        val dto = safeApiCall {
            api.createJobNote(
                auth,
                CreateJobNoteRequest(
                    instrumentJob = jobServerId,
                    annotationData = JobNoteTextData(annotation = entity.annotationText),
                    role = entity.role.ifEmpty { null }
                )
            )
        }.getOrThrow()
        noteDao(instanceId).upsert(applyServer(dto, entity))
    }

    suspend fun syncLocallyCreatedFileNote(instanceId: String?, clientId: String) {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val jobServerId = jobDao(instanceId).getByClientId(entity.jobClientId)?.serverId ?: throw SyncDependencyException()
        val fileName = entity.pendingFileName ?: throw IllegalStateException("No pending file for job note $clientId")
        val (api, auth) = api(instanceId)
        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        val bytes = pendingAnnotationFileStorage.file(fileName, contextKey, allowsLegacyFiles(instanceId)).readBytes()
        val isMedia = entity.annotationType in setOf("audio", "video")
        val autoTranscribe = isMedia && entity.transcription == null && !transcriptionQueue.hasPendingJob(instanceId, clientId)
        val response = safeApiCall {
            api.uploadJobNoteFile(
                auth,
                jobId = textPart(jobServerId.toString()),
                annotationType = textPart(entity.annotationType),
                autoTranscribe = textPart(if (autoTranscribe) "true" else "false"),
                sha256 = textPart(sha256Hex(bytes)),
                filename = textPart(fileName),
                role = entity.role.ifEmpty { null }?.let(::textPart),
                file = MultipartBody.Part.createFormData(
                    "file", fileName, bytes.toRequestBody(mimeType(entity.annotationType, fileName.substringAfterLast('.', "")).toMediaTypeOrNull())
                )
            )
        }.getOrThrow()
        val serverId = response.instrumentJobAnnotationId
        if (serverId == null || response.warning != null || response.error != null) {
            throw IllegalStateException(response.warning ?: response.error ?: response.message ?: "Upload did not return a job note id")
        }
        noteDao(instanceId).markUploaded(clientId, serverId)
        pendingAnnotationFileStorage.remove(fileName, contextKey, allowsLegacyFiles(instanceId))
        val current = noteDao(instanceId).getByClientId(clientId) ?: return
        if (!current.transcription.isNullOrBlank()) {
            pushTranscription(instanceId, serverId, current)
        }
        runCatching { safeApiCall { api.getJobNote(auth, serverId) }.getOrThrow() }
            .onSuccess { dto -> noteDao(instanceId).getByClientId(clientId)?.let { noteDao(instanceId).upsert(applyServer(dto, it)) } }
    }

    suspend fun updateTranscription(
        instanceId: String?,
        clientId: String,
        transcription: String,
        languageCode: String? = null,
        translation: String? = null
    ): Result<Unit> {
        val entity = noteDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Job note not found"))
        val updated = entity.copy(
            transcription = transcription,
            transcriptionLanguage = languageCode ?: entity.transcriptionLanguage,
            translation = translation ?: entity.translation,
            transcribed = true
        )
        noteDao(instanceId).setTranscription(clientId, updated.transcription, updated.transcriptionLanguage, updated.translation, true)
        val serverId = updated.serverId ?: return Result.success(Unit)
        return runCatching { pushTranscription(instanceId, serverId, updated) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport || error is SyncDependencyException) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_JOB_NOTE_TRANSCRIPTION, clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncTranscription(instanceId: String?, clientId: String) {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return
        val serverId = entity.serverId ?: throw SyncDependencyException()
        if (entity.transcription.isNullOrBlank()) return
        pushTranscription(instanceId, serverId, entity)
    }

    private suspend fun pushTranscription(instanceId: String?, serverId: Long, entity: JobNoteEntity) {
        val (api, auth) = api(instanceId)
        safeApiCall {
            api.updateJobNoteTranscription(
                auth,
                serverId,
                UpdateJobNoteTranscriptionRequest(
                    JobNoteTranscriptionData(entity.transcription, entity.transcriptionLanguage, entity.translation)
                )
            )
        }.getOrThrow()
    }

    suspend fun requestServerTranscription(instanceId: String?, clientId: String): Result<Unit> {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        if (!entity.transcription.isNullOrBlank()) return Result.success(Unit)
        val serverId = entity.serverId ?: return Result.success(Unit)
        return runCatching { retrigger(instanceId, serverId) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport || error is SyncDependencyException) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.REQUEST_JOB_NOTE_TRANSCRIPTION, clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncServerTranscriptionRequest(instanceId: String?, clientId: String) {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return
        val serverId = entity.serverId ?: throw SyncDependencyException()
        if (!entity.transcription.isNullOrBlank()) return
        retrigger(instanceId, serverId)
    }

    suspend fun retranscribe(instanceId: String?, clientId: String): Result<Unit> = runCatching {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: throw IllegalStateException("Job note not found")
        val serverId = entity.serverId ?: throw SyncDependencyException()
        retrigger(instanceId, serverId)
        noteDao(instanceId).setTranscription(clientId, null, null, null, false)
    }

    private suspend fun retrigger(instanceId: String?, serverId: Long) {
        val (api, auth) = api(instanceId)
        safeApiCall { api.retranscribeJobNote(auth, serverId) }.getOrThrow()
    }

    suspend fun refreshTranscription(instanceId: String?, annotationServerId: Long): Boolean {
        val entity = noteDao(instanceId).getByAnnotationServerId(annotationServerId) ?: return false
        val serverId = entity.serverId ?: return false
        val (api, auth) = api(instanceId)
        val dto = safeApiCall { api.getJobNote(auth, serverId) }.getOrNull() ?: return false
        noteDao(instanceId).upsert(applyServer(dto, entity))
        return true
    }

    suspend fun setScratched(instanceId: String?, clientId: String, scratched: Boolean): Result<Unit> = safeApiCall {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: throw IllegalStateException("Job note not found")
        val serverId = entity.serverId ?: throw SyncDependencyException()
        val (api, auth) = api(instanceId)
        api.updateJobNoteScratched(auth, serverId, UpdateJobNoteScratchedRequest(scratched))
        noteDao(instanceId).setScratched(clientId, scratched)
    }

    suspend fun delete(instanceId: String?, clientId: String): Result<Unit> {
        val entity = noteDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        transcriptionQueue.remove(instanceId, clientId)
        val serverId = entity.serverId
        if (serverId == null) {
            noteDao(instanceId).deleteByClientIds(listOf(clientId))
            outboxRepository.cancelPendingFor(instanceId, clientId)
            entity.pendingFileName?.let {
                pendingAnnotationFileStorage.remove(it, PendingAnnotationFileStorage.contextKey(instanceId), allowsLegacyFiles(instanceId))
            }
            return Result.success(Unit)
        }
        return safeApiCall {
            val (api, auth) = api(instanceId)
            api.deleteJobNote(auth, serverId)
            noteDao(instanceId).deleteByClientIds(listOf(clientId))
        }
    }

    fun localFile(instanceId: String?, note: JobNoteEntity): File? {
        val fileName = note.pendingFileName ?: return null
        return pendingAnnotationFileStorage.file(fileName, PendingAnnotationFileStorage.contextKey(instanceId), allowsLegacyFiles(instanceId))
            .takeIf { it.exists() }
    }

    private fun textPart(value: String): RequestBody = value.toRequestBody("text/plain".toMediaTypeOrNull())

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun mimeType(annotationType: String, fileExtension: String): String = when (annotationType) {
        "image" -> "image/jpeg"
        "video" -> when (fileExtension.lowercase()) {
            "mov" -> "video/quicktime"
            "m4v" -> "video/x-m4v"
            else -> "video/mp4"
        }
        "sketch" -> "application/json"
        "audio" -> "audio/mp4"
        else -> "application/octet-stream"
    }
}
