package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.IdempotencyKey
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.job.data.JobEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalSdrfAttachCoordinator @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore,
    private val outboxRepository: OutboxRepository,
    private val metadataTableCacheStore: MetadataTableCacheStore,
    private val documentStore: LocalSdrfDocumentStore
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun jobDao(instanceId: String?) = databaseProvider.databaseFor(instanceId).jobDao()

    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun jobHasExistingMetadataData(
        instanceId: String?,
        job: JobEntity
    ): Boolean {
        val pending = documentStore.pendingDocumentForJob(job.clientId)
        val cachedTable = job.metadataTableId?.let {
            metadataTableCacheStore.loadTable(instanceId, MetadataTableCacheStore.tableKey(it))
        }
        return Companion.jobHasExistingMetadataData(job, cachedTable, pending)
    }

    suspend fun skippedStaffColumnNames(
        instanceId: String?,
        document: LocalSdrfDocument,
        job: JobEntity
    ): List<String> {
        val cachedTable = job.metadataTableId?.let {
            metadataTableCacheStore.loadTable(instanceId, MetadataTableCacheStore.tableKey(it))
        }
        return Companion.skippedStaffColumnNames(document, cachedTable)
    }

    suspend fun attach(
        instanceId: String?,
        document: LocalSdrfDocument,
        job: JobEntity
    ): LocalSdrfDocument {
        documentStore.documents.value
            .filter { other ->
                val state = other.attachmentState
                other.id != document.id &&
                    state is LocalSdrfAttachmentState.WaitingToAttach &&
                    state.jobClientId == job.clientId
            }
            .forEach { other -> documentStore.updateAttachmentState(other.id, LocalSdrfAttachmentState.Detached) }
        val tsv = LocalSdrfTsvCodec.write(document)
        val jobName = job.jobName?.takeIf { it.isNotBlank() } ?: "Untitled Job"
        val payload = AttachLocalSdrfToJobPayload(
            localDocumentId = document.id,
            jobClientId = job.clientId,
            jobName = jobName,
            fileName = document.suggestedFileName,
            tsvSnapshot = tsv,
            snapshotVersion = document.localVersion,
            metadataTableServerId = job.metadataTableId
        )
        val entryId = outboxRepository.enqueueAttachLocalSdrfToJob(instanceId, payload)
        return documentStore.updateAttachmentState(
            documentId = document.id,
            state = LocalSdrfAttachmentState.WaitingToAttach(
                jobClientId = job.clientId,
                jobName = jobName,
                outboxEntryId = entryId
            )
        ) ?: document.copy(
            attachmentState = LocalSdrfAttachmentState.WaitingToAttach(
                jobClientId = job.clientId,
                jobName = jobName,
                outboxEntryId = entryId
            )
        )
    }

    suspend fun syncPendingJobEdits(instanceId: String?, document: LocalSdrfDocument) {
        if (!document.attachmentState.isWaitingToAttach) return
        val tsv = LocalSdrfTsvCodec.write(document)
        outboxRepository.updateQueuedAttachLocalSdrfSnapshot(
            instanceId = instanceId,
            localDocumentId = document.id,
            tsvSnapshot = tsv,
            snapshotVersion = document.localVersion
        )
    }

    fun markDetachedForEntry(entry: OutboxEntity) {
        val raw = entry.payloadJson ?: return
        val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull() ?: return
        documentStore.updateAttachmentState(payload.localDocumentId, LocalSdrfAttachmentState.Detached)
    }

    fun markWaitingForEntry(entry: OutboxEntity) {
        val raw = entry.payloadJson ?: return
        val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull() ?: return
        documentStore.updateAttachmentState(
            payload.localDocumentId,
            LocalSdrfAttachmentState.WaitingToAttach(
                jobClientId = payload.jobClientId,
                jobName = payload.jobName,
                outboxEntryId = entry.id
            )
        )
    }

    suspend fun deleteDocument(instanceId: String?, documentId: String) {
        val state = documentStore.document(documentId)?.attachmentState
        if (state is LocalSdrfAttachmentState.WaitingToAttach) {
            outboxRepository.discard(instanceId, state.outboxEntryId)
        }
        documentStore.delete(documentId)
    }

    suspend fun syncQueuedAttach(instanceId: String?, entry: OutboxEntity) {
        if (holdQueuedAttachForUiTesting) throw SyncDependencyException("Held for UI testing")
        val raw = entry.payloadJson ?: throw ApiError.Http(400, """{"detail":"Missing SDRF attachment payload."}""")
        val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull()
            ?: throw ApiError.Http(400, """{"detail":"Invalid SDRF attachment payload."}""")

        val job = jobDao(instanceId).getByClientId(payload.jobClientId)
            ?: throw ApiError.Http(404, """{"detail":"Target job no longer exists."}""")
        val jobServerId = job.serverId
            ?: throw SyncDependencyException("Waiting for job to sync first")

        val baseUrl = resolveBaseUrl(instanceId) ?: throw IOException("No server configured")
        val auth = authHeader(instanceId) ?: throw IOException("Not signed in")
        val jobApi = apiClientProvider.jobApi(baseUrl)
        val metadataApi = apiClientProvider.metadataApi(baseUrl)

        var tableServerId = payload.metadataTableServerId
        if (tableServerId == null) {
            var discoveredTableId = job.metadataTableId
            if (discoveredTableId == null) {
                val remoteJob = executeHttp { jobApi.getJob(auth, jobServerId) }
                discoveredTableId = remoteJob.metadataTable
                if (discoveredTableId != null) {
                    jobDao(instanceId).upsert(
                        job.copy(
                            metadataTableId = discoveredTableId,
                            metadataTableName = remoteJob.metadataTableName ?: job.metadataTableName
                        )
                    )
                }
            }
            if (discoveredTableId != null) {
                val existing = executeHttp { metadataApi.getMetadataTable(auth, discoveredTableId) }
                outboxRepository.updateAttachLocalSdrfMetadataTableId(instanceId, entry.id, discoveredTableId)
                if (existing.columns.isNotEmpty()) {
                    throw ServerTableHasDataException()
                }
                tableServerId = discoveredTableId
            }
        }

        if (tableServerId == null) {
            val parsed = LocalSdrfTsvCodec.parse(payload.tsvSnapshot, payload.jobName)
            val tableName = payload.fileName
                .removeSuffix(".sdrf.tsv")
                .removeSuffix(".tsv")
                .ifBlank { payload.jobName }
            val created = executeHttp {
                metadataApi.createMetadataTable(
                    auth,
                    CreateMetadataTableRequest(
                        name = tableName,
                        sampleCount = parsed.sampleCount.coerceAtLeast(1)
                    )
                )
            }
            outboxRepository.updateAttachLocalSdrfMetadataTableId(instanceId, entry.id, created.id)
            executeHttp {
                jobApi.attachMetadataTable(
                    auth,
                    jobServerId,
                    JsonObject(mapOf("metadata_table" to JsonPrimitive(created.id)))
                )
            }
            tableServerId = created.id
            jobDao(instanceId).upsert(
                job.copy(
                    metadataTableId = created.id,
                    metadataTableName = created.name ?: tableName
                )
            )
        }

        val targetTableId: Long = checkNotNull(tableServerId)
        val textPlain = "text/plain".toMediaType()
        val tsvMedia = "text/tab-separated-values".toMediaType()
        var uploadedTsv = payload.tsvSnapshot
        var uploadedVersion = payload.snapshotVersion
        var reuploads = 0
        var latestJob = job
        while (true) {
            val filePart = MultipartBody.Part.createFormData(
                "file",
                payload.fileName,
                uploadedTsv.toRequestBody(tsvMedia)
            )
            IdempotencyKey.withKey("${entry.id}:v$uploadedVersion") {
                executeHttp {
                    metadataApi.importSdrfFileSync(
                        authorization = auth,
                        file = filePart,
                        metadataTableId = targetTableId.toString().toRequestBody(textPlain),
                        replaceExisting = "true".toRequestBody(textPlain),
                        createPools = "true".toRequestBody(textPlain),
                        importType = "user_metadata".toRequestBody(textPlain),
                        overrideSampleCount = "true".toRequestBody(textPlain),
                        asyncProcessing = "false".toRequestBody(textPlain)
                    )
                }
            }

            val refreshedTable = executeHttp { metadataApi.getMetadataTable(auth, targetTableId) }
            val tableKey = MetadataTableCacheStore.tableKey(targetTableId)
            metadataTableCacheStore.replaceTable(instanceId, tableKey, refreshedTable)
            latestJob = jobDao(instanceId).getByClientId(payload.jobClientId) ?: job
            jobDao(instanceId).upsert(
                latestJob.copy(
                    metadataTableId = targetTableId,
                    metadataTableName = refreshedTable.name ?: latestJob.metadataTableName
                )
            )

            val currentLocalDoc = documentStore.document(payload.localDocumentId)
            if (currentLocalDoc == null || currentLocalDoc.localVersion <= uploadedVersion) break
            if (LocalSdrfTsvCodec.canCarryOverAsValueChanges(uploadedTsv, currentLocalDoc)) {
                preservePostSnapshotEdits(
                    instanceId = instanceId,
                    uploadedTsv = uploadedTsv,
                    currentDocument = currentLocalDoc,
                    serverTable = refreshedTable
                )
                break
            }
            if (reuploads >= MAX_REUPLOADS) break
            reuploads += 1
            uploadedTsv = LocalSdrfTsvCodec.write(currentLocalDoc)
            uploadedVersion = currentLocalDoc.localVersion
            outboxRepository.updateQueuedAttachLocalSdrfSnapshot(
                instanceId = instanceId,
                localDocumentId = payload.localDocumentId,
                tsvSnapshot = uploadedTsv,
                snapshotVersion = uploadedVersion
            )
        }

        documentStore.updateAttachmentState(
            documentId = payload.localDocumentId,
            state = LocalSdrfAttachmentState.Attached(
                jobClientId = payload.jobClientId,
                jobName = latestJob.jobName?.takeIf { it.isNotBlank() } ?: payload.jobName,
                jobServerId = jobServerId,
                metadataTableServerId = targetTableId
            )
        )
    }

    private suspend fun preservePostSnapshotEdits(
        instanceId: String?,
        uploadedTsv: String,
        currentDocument: LocalSdrfDocument,
        serverTable: MetadataTableDto
    ) {
        val diffs = LocalSdrfTsvCodec.diffChanges(uploadedTsv, currentDocument)
        if (diffs.isEmpty()) return
        val tableKey = MetadataTableCacheStore.tableKey(serverTable.id)
        for (diff in diffs) {
            val serverCol = LocalSdrfTsvCodec.submitterColumn(diff, serverTable.columns) ?: continue
            val entries = diff.changes.map { BulkSampleValueEntry(it.sampleIndex, it.value) }
            metadataTableCacheStore.applyLocalBulkSampleValueUpdates(
                instanceId = instanceId,
                cacheKey = tableKey,
                columnId = serverCol.id,
                updates = entries
            )
            outboxRepository.enqueueOrMergeBulkMetadataColumnValues(
                instanceId = instanceId,
                incoming = QueuedBulkMetadataColumnValuesPayload(
                    scope = MetadataTableCacheStore.SCOPE_TABLE,
                    ownerServerId = serverTable.id,
                    columnId = serverCol.id,
                    updates = entries,
                    expectedUpdatedAt = serverCol.updatedAt
                )
            )
        }
    }

    private suspend fun <T> executeHttp(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            val body = e.response()?.errorBody()?.string().orEmpty()
            throw ApiError.Http(e.code(), body)
        }
    }

    class ServerTableHasDataException : Exception(
        "This job already has a metadata table on the server. Retry replaces it with this file; Discard keeps the server table."
    )

    companion object {
        const val MAX_REUPLOADS = 3

        @Volatile
        var holdQueuedAttachForUiTesting = false

        fun skippedStaffColumnNames(document: LocalSdrfDocument, cachedTable: MetadataTableDto?): List<String> {
            val staffNames = cachedTable?.columns.orEmpty()
                .filter { it.staffOnly }
                .map { it.name.lowercase() }
                .toSet()
            if (staffNames.isEmpty()) return emptyList()
            val seen = mutableSetOf<String>()
            return document.columns
                .sortedBy { it.columnPosition }
                .filter { column ->
                    val key = column.name.lowercase()
                    if (key !in staffNames || key in seen) return@filter false
                    val hasValue = !column.value.isNullOrBlank() || column.modifiers.any { it.value.isNotBlank() }
                    if (hasValue) seen += key
                    hasValue
                }
                .map { it.name }
        }

        fun replacePromptMessage(jobName: String, fileName: String, skippedStaffColumns: List<String>): String {
            val base = "\"$jobName\" already has a metadata table. Attaching \"$fileName\" replaces its submitter columns and sample rows. Staff-only columns and their values are kept."
            if (skippedStaffColumns.isEmpty()) return base
            return "$base Values in ${skippedStaffColumns.joinToString(", ")} will not be uploaded because those columns are staff-only on this job."
        }

        fun jobHasExistingMetadataData(
            job: JobEntity,
            cachedTable: MetadataTableDto?,
            pendingDocument: LocalSdrfDocument?
        ): Boolean {
            if (pendingDocument != null) return true
            if (job.metadataTableId == null) return false
            if (cachedTable != null) {
                return cachedTable.columns.isNotEmpty() || cachedTable.sampleCount > 0
            }
            return true
        }
    }
}
