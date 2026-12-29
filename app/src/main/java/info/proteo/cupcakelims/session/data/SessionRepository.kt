package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.record
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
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
import info.proteo.cupcakelims.instrument.data.CreateBookingRequest
import info.proteo.cupcakelims.instrument.data.bookingEntityFrom
import info.proteo.cupcakelims.instrument.data.instrumentEntityFrom
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val protocolRepository: ProtocolRepository,
    private val pendingAnnotationFileStorage: PendingAnnotationFileStorage,
    private val okHttpClient: OkHttpClient,
    private val timerAlertScheduler: LocalTimerAlertScheduler,
    private val benchChecklistStore: BenchChecklistStore,
    private val transcriptionQueue: TranscriptionQueue
) {
    private fun sessionDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).sessionDao()
    private fun protocolDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).protocolDao()
    private fun stepAnnotationDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).stepAnnotationDao()
    private fun recordAuthorDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).recordAuthorDao()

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
        protocolClientIds: List<String>,
        projectIds: List<Long> = emptyList()
    ): Result<String> {
        val protocolDao = protocolDao(instanceId)
        val attachedProtocols = protocolClientIds.mapNotNull { protocolDao.getByClientId(it) }
        val entity = SessionEntity(
            clientId = UUID.randomUUID().toString(),
            name = name,
            enabled = enabled,
            protocolClientIds = protocolClientIds,
            projectIds = projectIds,
            protocolServerIds = attachedProtocols.mapNotNull { it.serverId },
            isLocallyAuthored = true,
            createdAt = System.currentTimeMillis()
        )
        sessionDao(instanceId).upsert(entity)

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.success(entity.clientId)

        val allProtocolsResolved = attachedProtocols.size == protocolClientIds.size &&
            attachedProtocols.all { it.serverId != null }
        if (!allProtocolsResolved) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION, entity.clientId)
            return Result.success(entity.clientId)
        }

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl)
                .createSession(auth, CreateSessionRequest(name, enabled, entity.protocolServerIds, projectIds.ifEmpty { null }))
        }
        return result.fold(
            onSuccess = { dto ->
                sessionDao(instanceId).upsert(entity.copy(serverId = dto.id, status = dto.status))
                Result.success(entity.clientId)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION, entity.clientId)
                    Result.success(entity.clientId)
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
            .createSession(auth, CreateSessionRequest(entity.name, entity.enabled, resolvedServerIds, entity.projectIds.ifEmpty { null }))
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
        val authors = recordAuthorDao(instanceId)
        for (dto in allSessions) {
            seenServerIds += dto.id
            authors.record(RecordAuthorKind.Session, dto.id, dto.owner, dto.ownerUsername)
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
                    projectIds = dto.projects ?: existing?.projectIds.orEmpty(),
                    protocolClientIds = resolvedClientIds,
                    isLocallyAuthored = existing?.isLocallyAuthored ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }
        val stale = dao.allSynced().filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) {
            val staleIds = stale.map { it.clientId }
            dao.deleteByClientIds(staleIds)
            val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
            staleIds.forEach { benchChecklistStore.clearSession(contextKey, it) }
        }
    }

    suspend fun deleteSession(instanceId: String?, clientId: String): Result<Unit> {
        val entity = sessionDao(instanceId).getByClientId(clientId) ?: return Result.success(Unit)
        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        if (entity.serverId == null) {
            sessionDao(instanceId).deleteByClientIds(listOf(clientId))
            outboxRepository.cancelPendingFor(instanceId, clientId)
            benchChecklistStore.clearSession(contextKey, clientId)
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
                benchChecklistStore.clearSession(contextKey, clientId)
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateSession(instanceId: String?, clientId: String, name: String?, enabled: Boolean, projectIds: List<Long>? = null): Result<Unit> {
        val entity = sessionDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Session not found"))
        if (entity.serverId == null) {
            sessionDao(instanceId).upsert(entity.copy(name = name, enabled = enabled, projectIds = projectIds ?: entity.projectIds))
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl).updateSession(auth, entity.serverId, UpdateSessionRequest(name, enabled, projectIds))
        }
        return result.fold(
            onSuccess = { dto ->
                sessionDao(instanceId).upsert(entity.copy(name = dto.name, enabled = dto.enabled, status = dto.status, projectIds = dto.projects ?: projectIds ?: entity.projectIds))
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
        text: String,
        annotationType: String = "text"
    ): Result<Unit> {
        val entity = StepAnnotationEntity(
            clientId = UUID.randomUUID().toString(),
            sessionClientId = sessionClientId,
            stepClientId = stepClientId,
            annotationText = text,
            annotationType = annotationType,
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
                    AnnotationDataPayload(annotationType = annotationType, annotation = text, autoTranscribe = false)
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

    suspend fun createBookingAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        instrumentServerId: Long,
        instrumentName: String,
        timeStarted: String,
        timeEnded: String?,
        usageDescription: String
    ): Result<Unit> {
        val session = sessionDao(instanceId).getByClientId(sessionClientId)
        val step = protocolRepository.getStep(instanceId, stepClientId)
        val sessionServerId = session?.serverId
        val stepServerId = step?.serverId
        if (sessionServerId == null || stepServerId == null) {
            return Result.failure(IllegalStateException("Session and step must be synced online before booking an instrument"))
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            val usage = apiClientProvider.instrumentApi(baseUrl).createBooking(
                auth,
                CreateBookingRequest(
                    instrument = instrumentServerId,
                    timeStarted = timeStarted,
                    timeEnded = timeEnded,
                    description = usageDescription,
                    maintenance = false
                )
            )
            val annotationText = "Instrument booking: $instrumentName"
            val annotationDto = apiClientProvider.sessionApi(baseUrl).createStepAnnotation(
                auth,
                CreateStepAnnotationRequest(
                    sessionServerId, stepServerId, 0,
                    AnnotationDataPayload(annotationType = "booking", annotation = annotationText, autoTranscribe = false)
                )
            )
            apiClientProvider.sessionApi(baseUrl).linkInstrumentUsageStepAnnotation(
                auth,
                CreateInstrumentUsageStepAnnotationRequest(stepAnnotation = annotationDto.id, instrumentUsage = usage.id)
            )
            val bookingDao = databaseProvider.databaseFor(instanceId).bookingDao()
            bookingDao.upsert(bookingEntityFrom(usage, bookingDao.getByServerId(usage.id)?.clientId))
            stepAnnotationDao(instanceId).upsert(
                StepAnnotationEntity(
                    clientId = UUID.randomUUID().toString(),
                    serverId = annotationDto.id,
                    sessionClientId = sessionClientId,
                    stepClientId = stepClientId,
                    annotationText = annotationText,
                    annotationType = "booking",
                    createdAt = System.currentTimeMillis(),
                    instrumentUsageServerId = usage.id
                )
            )
        }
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
                AnnotationDataPayload(annotationType = entity.annotationType, annotation = entity.annotationText, autoTranscribe = false)
            )
        )
        stepAnnotationDao(instanceId).upsert(entity.copy(serverId = dto.id))
    }

    suspend fun refetchStepAnnotations(instanceId: String?, sessionClientId: String, sessionServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val api = apiClientProvider.sessionApi(baseUrl)
        val syncedBeforeFetch = stepAnnotationDao(instanceId).allSyncedForSession(sessionClientId)

        val allAnnotations = mutableListOf<StepAnnotationDto>()
        var page = api.listStepAnnotationsForSession(auth, sessionServerId)
        allAnnotations += page.results
        while (true) {
            val nextUrl = page.next ?: break
            page = api.listStepAnnotationsPage(nextUrl, auth)
            allAnnotations += page.results
        }

        val database = databaseProvider.databaseFor(instanceId)
        val dao = database.stepAnnotationDao()
        val authors = recordAuthorDao(instanceId)
        val seenServerIds = mutableSetOf<Long>()
        for (dto in allAnnotations) {
            val stepClientId = protocolRepository.getStepByServerId(instanceId, dto.step)?.clientId ?: continue
            seenServerIds += dto.id
            authors.record(RecordAuthorKind.StepAnnotation, dto.id, dto.annotationOwner, dto.annotationOwnerUsername)
            database.withTransaction {
                val existing = dao.getByServerId(dto.id)
                dao.upsert(
                    StepAnnotationEntity(
                        clientId = existing?.clientId ?: UUID.randomUUID().toString(),
                        serverId = dto.id,
                        sessionClientId = sessionClientId,
                        stepClientId = stepClientId,
                        annotationText = dto.annotationText.orEmpty(),
                        annotationType = dto.annotationType,
                        fileUrl = dto.fileUrl,
                        transcription = dto.transcription ?: existing?.transcription,
                        transcriptionLanguage = dto.language ?: existing?.transcriptionLanguage,
                        translation = dto.translation ?: existing?.translation,
                        scratched = dto.scratched,
                        order = dto.order,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        instrumentUsageServerId = existing?.instrumentUsageServerId
                    )
                )
            }
        }
        val stale = syncedBeforeFetch.filter { it.serverId !in seenServerIds }
        if (stale.isNotEmpty()) dao.deleteByClientIds(stale.map { it.clientId })
        linkBookingAnnotations(instanceId, sessionClientId, baseUrl, auth)
    }

    internal suspend fun linkBookingAnnotations(instanceId: String?, sessionClientId: String, baseUrl: String, auth: String) {
        val dao = stepAnnotationDao(instanceId)
        val database = databaseProvider.databaseFor(instanceId)
        val bookingDao = database.bookingDao()
        val instrumentDao = database.instrumentDao()
        val unlinked = dao.allSyncedForSession(sessionClientId)
            .filter { it.annotationType == "booking" && it.instrumentUsageServerId == null }
        for (annotation in unlinked) {
            val annotationServerId = annotation.serverId ?: continue
            try {
                val link = apiClientProvider.sessionApi(baseUrl)
                    .listInstrumentUsageStepAnnotations(auth, annotationServerId)
                    .results.firstOrNull() ?: continue
                val instrumentApi = apiClientProvider.instrumentApi(baseUrl)
                val usage = instrumentApi.getBooking(auth, link.instrumentUsage)
                if (instrumentDao.getByServerId(usage.instrument) == null) {
                    instrumentDao.upsert(instrumentEntityFrom(instrumentApi.getInstrument(auth, usage.instrument)))
                }
                bookingDao.upsert(bookingEntityFrom(usage, bookingDao.getByServerId(usage.id)?.clientId))
                dao.getByClientId(annotation.clientId)?.let { dao.upsert(it.copy(instrumentUsageServerId = usage.id)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return
            } catch (e: Exception) {
                continue
            }
        }
    }

    private fun textPart(value: String): RequestBody = value.toRequestBody("text/plain".toMediaTypeOrNull())

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun annotationMimeType(annotationType: String, fileExtension: String): String = when (annotationType) {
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

    private suspend fun uploadFileAnnotation(
        instanceId: String?,
        baseUrl: String,
        auth: String,
        sessionServerId: Long,
        stepServerId: Long?,
        entity: StepAnnotationEntity
    ): AnnotationChunkedUploadResponse {
        val fileName = entity.pendingFileName ?: throw IllegalStateException("No pending file for annotation ${entity.clientId}")
        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        val allowLegacyFallback = !RestoredNotebookSummary.isRestoredKey(instanceId) && !TutorialNotebook.isTutorialKey(instanceId)
        val bytes = pendingAnnotationFileStorage.file(fileName, contextKey, allowLegacyFallback).readBytes()
        val mimeType = annotationMimeType(entity.annotationType, fileName.substringAfterLast('.', ""))
        val filePart = MultipartBody.Part.createFormData(
            "file", fileName, bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        )
        val autoTranscribe = textPart(
            if (entity.annotationType in setOf("audio", "video") && entity.transcription == null &&
                !transcriptionQueue.hasPendingJob(instanceId, entity.clientId)
            ) "true" else "false"
        )
        val api = apiClientProvider.sessionApi(baseUrl)
        if (stepServerId == null) {
            return api.uploadSessionAnnotationFile(
                auth,
                sessionId = textPart(sessionServerId.toString()),
                annotationType = textPart(entity.annotationType),
                autoTranscribe = autoTranscribe,
                sha256 = textPart(sha256Hex(bytes)),
                filename = textPart(fileName),
                file = filePart
            )
        }
        return api.uploadStepAnnotationFile(
            auth,
            sessionId = textPart(sessionServerId.toString()),
            stepId = textPart(stepServerId.toString()),
            annotationType = textPart(entity.annotationType),
            autoTranscribe = autoTranscribe,
            sha256 = textPart(sha256Hex(bytes)),
            filename = textPart(fileName),
            file = filePart
        )
    }

    private fun uploadedAnnotationId(entity: StepAnnotationEntity, response: AnnotationChunkedUploadResponse): Long? =
        if (entity.stepClientId.isEmpty()) response.sessionAnnotationId else response.stepAnnotationId

    suspend fun createImageAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        imageBytes: ByteArray
    ): Result<Unit> = createFileAnnotation(instanceId, sessionClientId, stepClientId, imageBytes, "jpg", "image").map { }

    suspend fun createVideoAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        videoBytes: ByteArray,
        fileExtension: String,
        transcription: String? = null,
        languageCode: String? = null,
        translation: String? = null,
        onPersisted: suspend (String) -> Unit = {}
    ): Result<Unit> = createFileAnnotation(
        instanceId, sessionClientId, stepClientId, videoBytes, fileExtension, "video",
        transcription, languageCode, translation, onPersisted
    ).map { }

    suspend fun createSketchAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        sketchJsonBytes: ByteArray
    ): Result<Unit> = createFileAnnotation(instanceId, sessionClientId, stepClientId, sketchJsonBytes, "json", "sketch").map { }

    suspend fun createAudioAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        audioBytes: ByteArray,
        transcription: String? = null,
        languageCode: String? = null,
        translation: String? = null,
        onPersisted: suspend (String) -> Unit = {}
    ): Result<String> = createFileAnnotation(
        instanceId, sessionClientId, stepClientId, audioBytes, "m4a", "audio",
        transcription, languageCode, translation, onPersisted
    )

    suspend fun fetchSketchData(fileUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(fileUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body?.string() ?: throw IOException("Empty response body")
            }
        }
    }

    private fun timeKeeperDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).timeKeeperDao()

    fun observeTimeKeepers(instanceId: String?, sessionClientId: String): Flow<List<TimeKeeperEntity>> =
        timeKeeperDao(instanceId).observeForSession(sessionClientId)

    suspend fun refetchTimeKeepers(instanceId: String?, sessionClientId: String, sessionServerId: Long) {
        val baseUrl = resolveBaseUrl(instanceId) ?: return
        val auth = authHeader(instanceId) ?: return
        val result = safeApiCall {
            apiClientProvider.sessionApi(baseUrl).listTimeKeepers(auth, sessionServerId)
        }
        result.onSuccess { page ->
            val dao = timeKeeperDao(instanceId)
            val existing = dao.getForSession(sessionClientId)
            val incomingServerIds = page.results.map { it.id }.toSet()
            for (local in existing) {
                val sid = local.serverId
                if (sid != null && sid !in incomingServerIds) {
                    dao.deleteSyncedForSession(sessionClientId)
                    break
                }
            }
            for (dto in page.results) {
                recordAuthorDao(instanceId).record(RecordAuthorKind.TimeKeeper, dto.id, dto.user, dto.userUsername)
                val stepClientId = dto.step?.let { protocolRepository.getStepByServerId(instanceId, it)?.clientId }
                val matched = existing.firstOrNull { it.serverId == dto.id }
                    ?: existing.firstOrNull { it.serverId == null && it.stepClientId == stepClientId }
                dao.upsert(
                    dto.toEntity(
                        instanceId = instanceId,
                        sessionClientId = sessionClientId,
                        existingClientId = matched?.clientId
                    )
                )
            }
        }
    }

    private suspend fun TimeKeeperDto.toEntity(
        instanceId: String?,
        sessionClientId: String,
        existingClientId: String? = null
    ): TimeKeeperEntity =
        TimeKeeperEntity(
            clientId = existingClientId ?: UUID.randomUUID().toString(),
            serverId = id,
            sessionClientId = sessionClientId,
            stepClientId = step?.let { protocolRepository.getStepByServerId(instanceId, it)?.clientId },
            started = started,
            startTime = startTime,
            currentDuration = currentDuration ?: 0,
            originalDuration = originalDuration ?: 0
        )

    suspend fun startStepTimer(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        durationSeconds: Int
    ): Result<Unit> {
        val dao = timeKeeperDao(instanceId)
        val existing = dao.getForSession(sessionClientId).firstOrNull { it.stepClientId == stepClientId }
        if (isLockedTimer(instanceId, existing)) return Result.success(Unit)
        val nowIso = java.time.Instant.now().toString()
        val updated = if (existing != null) {
            val remaining = if (existing.currentDuration > 0) existing.currentDuration else durationSeconds
            existing.copy(started = true, startTime = nowIso, currentDuration = remaining)
        } else {
            TimeKeeperEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = null,
                sessionClientId = sessionClientId,
                stepClientId = stepClientId,
                started = true,
                startTime = nowIso,
                currentDuration = durationSeconds,
                originalDuration = durationSeconds
            )
        }
        dao.upsert(updated)
        if (TutorialNotebook.isTutorialKey(instanceId)) {
            TutorialNotebook.reportSimulatedAction("timer notification")
        } else {
            timerAlertScheduler.schedule(updated.clientId, updated.currentDuration)
        }
        return trySyncOrEnqueueTimeKeeperAction(instanceId, updated.clientId, "start_timer")
    }

    suspend fun stopStepTimer(
        instanceId: String?,
        timeKeeperClientId: String
    ): Result<Unit> {
        val dao = timeKeeperDao(instanceId)
        val existing = dao.getByClientId(timeKeeperClientId) ?: return Result.success(Unit)
        if (isLockedTimer(instanceId, existing)) return Result.success(Unit)
        val nowMillis = System.currentTimeMillis()
        val remaining = if (existing.started && existing.startTime != null) {
            val startMillis = runCatching { java.time.Instant.parse(existing.startTime).toEpochMilli() }.getOrNull()
            if (startMillis != null) {
                val elapsed = ((nowMillis - startMillis) / 1000L).toInt()
                (existing.currentDuration - elapsed).coerceAtLeast(0)
            } else {
                existing.currentDuration
            }
        } else {
            existing.currentDuration
        }
        dao.upsert(existing.copy(started = false, startTime = null, currentDuration = remaining))
        if (!TutorialNotebook.isTutorialKey(instanceId)) {
            timerAlertScheduler.cancel(timeKeeperClientId)
        }
        return trySyncOrEnqueueTimeKeeperAction(instanceId, timeKeeperClientId, "stop_timer")
    }

    suspend fun resetStepTimer(
        instanceId: String?,
        timeKeeperClientId: String
    ): Result<Unit> {
        val dao = timeKeeperDao(instanceId)
        val existing = dao.getByClientId(timeKeeperClientId) ?: return Result.success(Unit)
        if (isLockedTimer(instanceId, existing)) return Result.success(Unit)
        dao.upsert(existing.copy(started = false, startTime = null, currentDuration = existing.originalDuration))
        if (!TutorialNotebook.isTutorialKey(instanceId)) {
            timerAlertScheduler.cancel(timeKeeperClientId)
        }
        return trySyncOrEnqueueTimeKeeperAction(instanceId, timeKeeperClientId, "reset")
    }

    private fun isLockedTimer(instanceId: String?, timer: TimeKeeperEntity?): Boolean =
        RestoredNotebookSummary.isRestoredKey(instanceId) && timer?.serverId != null

    private suspend fun trySyncOrEnqueueTimeKeeperAction(
        instanceId: String?,
        timeKeeperClientId: String,
        action: String
    ): Result<Unit> {
        return try {
            syncLocalTimeKeeperAction(instanceId, timeKeeperClientId, action)
            Result.success(Unit)
        } catch (_: SyncDependencyException) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.SYNC_TIME_KEEPER_ACTION, timeKeeperClientId, action)
            Result.success(Unit)
        } catch (_: IOException) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.SYNC_TIME_KEEPER_ACTION, timeKeeperClientId, action)
            Result.success(Unit)
        } catch (error: ApiError.Transport) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.SYNC_TIME_KEEPER_ACTION, timeKeeperClientId, action)
            Result.success(Unit)
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun syncLocalTimeKeeperAction(
        instanceId: String?,
        timeKeeperClientId: String,
        action: String
    ) {
        val dao = timeKeeperDao(instanceId)
        val local = dao.getByClientId(timeKeeperClientId) ?: return
        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val api = apiClientProvider.sessionApi(baseUrl)

        var serverId = local.serverId
        if (serverId == null) {
            val sessionServerId = sessionDao(instanceId).getByClientId(local.sessionClientId)?.serverId
                ?: throw SyncDependencyException("Waiting for session to sync first")
            val stepServerId = local.stepClientId?.let { protocolRepository.getStep(instanceId, it)?.serverId }
                ?: throw SyncDependencyException("Waiting for step to sync first")
            val created = api.createTimeKeeper(
                auth,
                CreateTimeKeeperRequest(
                    session = sessionServerId,
                    step = stepServerId,
                    currentDuration = local.currentDuration,
                    originalDuration = local.originalDuration
                )
            )
            serverId = created.id
            dao.upsert(local.copy(serverId = created.id))
        }

        val response = api.timeKeeperAction(auth, serverId, action)
        dao.upsert(
            response.timeKeeper.toEntity(
                instanceId = instanceId,
                sessionClientId = local.sessionClientId,
                existingClientId = local.clientId
            )
        )
    }

    suspend fun downloadAnnotationMedia(fileUrl: String, target: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(fileUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty response body")
                target.outputStream().use { output -> body.byteStream().use { it.copyTo(output) } }
            }
            if (target.length() == 0L) throw IOException("Downloaded media was empty")
            target
        }.onFailure { target.delete() }
    }

    private suspend fun createFileAnnotation(
        instanceId: String?,
        sessionClientId: String,
        stepClientId: String,
        fileBytes: ByteArray,
        fileExtension: String,
        annotationType: String,
        transcription: String? = null,
        languageCode: String? = null,
        translation: String? = null,
        onPersisted: suspend (String) -> Unit = {}
    ): Result<String> {
        val clientId = UUID.randomUUID().toString()
        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        val fileName = pendingAnnotationFileStorage.persist(fileBytes, clientId, fileExtension, contextKey)
        val isSessionNote = stepClientId.isEmpty()
        val order = if (isSessionNote) {
            (stepAnnotationDao(instanceId).sessionNotes(sessionClientId).maxOfOrNull { it.order } ?: -1) + 1
        } else {
            0
        }
        val entity = StepAnnotationEntity(
            clientId = clientId,
            sessionClientId = sessionClientId,
            stepClientId = stepClientId,
            annotationText = "",
            annotationType = annotationType,
            pendingFileName = fileName,
            transcription = transcription,
            transcriptionLanguage = transcription?.let { languageCode },
            translation = transcription?.let { translation },
            order = order,
            createdAt = System.currentTimeMillis()
        )
        stepAnnotationDao(instanceId).upsert(entity)
        onPersisted(clientId)

        val session = sessionDao(instanceId).getByClientId(sessionClientId)
        val sessionServerId = session?.serverId
        val stepServerId = if (isSessionNote) null else protocolRepository.getStep(instanceId, stepClientId)?.serverId
        if (sessionServerId == null || (!isSessionNote && stepServerId == null)) {
            outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_FILE_ANNOTATION, entity.clientId)
            return Result.success(clientId)
        }

        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall { uploadFileAnnotation(instanceId, baseUrl, auth, sessionServerId, stepServerId, entity) }
        return result.fold(
            onSuccess = { response ->
                val stepAnnotationId = uploadedAnnotationId(entity, response)
                if (stepAnnotationId == null || response.warning != null) {
                    return Result.failure(
                        IllegalStateException(response.warning ?: response.message ?: "Upload did not return an annotation id")
                    )
                }
                pendingAnnotationFileStorage.remove(
                    fileName,
                    contextKey,
                    !RestoredNotebookSummary.isRestoredKey(instanceId) && !TutorialNotebook.isTutorialKey(instanceId)
                )
                markUploaded(instanceId, clientId, stepAnnotationId)
                Result.success(clientId)
            },
            onFailure = { error ->
                if (error is ApiError.Transport) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.CREATE_FILE_ANNOTATION, entity.clientId)
                    Result.success(clientId)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncLocallyCreatedFileAnnotation(instanceId: String?, clientId: String) {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId) ?: return
        if (entity.serverId != null) return
        val sessionServerId = sessionDao(instanceId).getByClientId(entity.sessionClientId)?.serverId
            ?: throw SyncDependencyException()
        val stepServerId = if (entity.stepClientId.isEmpty()) {
            null
        } else {
            protocolRepository.getStep(instanceId, entity.stepClientId)?.serverId ?: throw SyncDependencyException()
        }
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")

        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        val response = uploadFileAnnotation(instanceId, baseUrl, auth, sessionServerId, stepServerId, entity)
        val stepAnnotationId = uploadedAnnotationId(entity, response)
        if (stepAnnotationId == null || response.warning != null) {
            throw IllegalStateException(response.warning ?: response.message ?: "Upload did not return an annotation id")
        }
        entity.pendingFileName?.let {
            pendingAnnotationFileStorage.remove(
                it,
                contextKey,
                !RestoredNotebookSummary.isRestoredKey(instanceId) && !TutorialNotebook.isTutorialKey(instanceId)
            )
        }
        markUploaded(instanceId, entity.clientId, stepAnnotationId)
    }

    private suspend fun markUploaded(instanceId: String?, clientId: String, stepAnnotationId: Long) {
        val database = databaseProvider.databaseFor(instanceId)
        database.withTransaction {
            val dao = database.stepAnnotationDao()
            val isSessionNote = dao.getByClientId(clientId)?.stepClientId?.isEmpty() == true
            val duplicate = if (isSessionNote) dao.getSessionNoteByServerId(stepAnnotationId) else dao.getByServerId(stepAnnotationId)
            if (duplicate != null && duplicate.clientId != clientId) dao.deleteByClientIds(listOf(duplicate.clientId))
            dao.markUploaded(clientId, stepAnnotationId)
        }
        val current = stepAnnotationDao(instanceId).getByClientId(clientId) ?: return
        val existingTranscription = current.transcription
        if (!existingTranscription.isNullOrBlank()) {
            updateTranscription(
                instanceId, clientId, existingTranscription, current.transcriptionLanguage, current.translation
            )
        }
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
            val api = apiClientProvider.sessionApi(baseUrl)
            val body = UpdateStepAnnotationRequest(AnnotationDataPayload(scratched = scratched))
            if (entity.stepClientId.isEmpty()) api.updateSessionAnnotation(auth, serverId, body) else api.updateStepAnnotation(auth, serverId, body)
        }
        return result.fold(
            onSuccess = { stepAnnotationDao(instanceId).upsert(entity.copy(scratched = scratched)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun updateTranscription(
        instanceId: String?,
        clientId: String,
        transcription: String,
        languageCode: String? = null,
        translation: String? = null
    ): Result<Unit> {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Annotation not found"))
        val updated = entity.copy(
            transcription = transcription,
            transcriptionLanguage = languageCode ?: entity.transcriptionLanguage,
            translation = translation ?: entity.translation
        )
        stepAnnotationDao(instanceId).setTranscription(
            clientId, updated.transcription, updated.transcriptionLanguage, updated.translation
        )
        val serverId = stepAnnotationDao(instanceId).getByClientId(clientId)?.serverId ?: return Result.success(Unit)
        val result = runCatching { pushTranscription(instanceId, serverId, updated) }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport || error is SyncDependencyException) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.UPDATE_ANNOTATION_TRANSCRIPTION, clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncAnnotationTranscription(instanceId: String?, clientId: String) {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId) ?: return
        val serverId = entity.serverId ?: throw SyncDependencyException()
        if (entity.transcription.isNullOrBlank()) return
        pushTranscription(instanceId, serverId, entity)
    }

    private suspend fun pushTranscription(instanceId: String?, serverId: Long, entity: StepAnnotationEntity) {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        val body = UpdateStepAnnotationRequest(
            AnnotationDataPayload(
                transcription = entity.transcription,
                language = entity.transcriptionLanguage,
                translation = entity.translation
            )
        )
        safeApiCall {
            val api = apiClientProvider.sessionApi(baseUrl)
            if (entity.stepClientId.isEmpty()) api.updateSessionAnnotation(auth, serverId, body) else api.updateStepAnnotation(auth, serverId, body)
        }.getOrThrow()
    }

    suspend fun requestServerTranscription(instanceId: String?, clientId: String): Result<Unit> {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId)
            ?: return Result.success(Unit)
        if (!entity.transcription.isNullOrBlank()) return Result.success(Unit)
        val serverId = entity.serverId ?: return Result.success(Unit)
        val result = runCatching { pushServerTranscriptionRequest(instanceId, serverId, entity.stepClientId.isEmpty()) }
        return result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                if (error is ApiError.Transport || error is SyncDependencyException) {
                    outboxRepository.enqueue(instanceId, OutboxOperationType.REQUEST_SERVER_TRANSCRIPTION, clientId)
                    Result.success(Unit)
                } else {
                    Result.failure(error)
                }
            }
        )
    }

    suspend fun syncServerTranscriptionRequest(instanceId: String?, clientId: String) {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId) ?: return
        val serverId = entity.serverId ?: throw SyncDependencyException()
        if (!entity.transcription.isNullOrBlank()) return
        pushServerTranscriptionRequest(instanceId, serverId, entity.stepClientId.isEmpty())
    }

    private suspend fun pushServerTranscriptionRequest(instanceId: String?, serverId: Long, isSessionNote: Boolean) {
        val baseUrl = resolveBaseUrl(instanceId) ?: throw SyncDependencyException("No server configured")
        val auth = authHeader(instanceId) ?: throw SyncDependencyException("Not signed in")
        safeApiCall {
            val api = apiClientProvider.sessionApi(baseUrl)
            if (isSessionNote) api.requestSessionAnnotationTranscription(auth, serverId) else api.requestStepAnnotationTranscription(auth, serverId)
        }.getOrThrow()
    }

    suspend fun deleteStepAnnotation(instanceId: String?, clientId: String): Result<Unit> {
        val entity = stepAnnotationDao(instanceId).getByClientId(clientId)
            ?: return Result.failure(IllegalStateException("Annotation not found"))
        val serverId = entity.serverId
        transcriptionQueue.remove(instanceId, clientId)
        if (serverId == null) {
            stepAnnotationDao(instanceId).deleteByClientIds(listOf(clientId))
            outboxRepository.cancelPendingFor(instanceId, clientId)
            return Result.success(Unit)
        }
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        val result = safeApiCall {
            val api = apiClientProvider.sessionApi(baseUrl)
            if (entity.stepClientId.isEmpty()) api.deleteSessionAnnotation(auth, serverId) else api.deleteStepAnnotation(auth, serverId)
        }
        return result.fold(
            onSuccess = { stepAnnotationDao(instanceId).deleteByClientIds(listOf(clientId)); Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }
}
