package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.IdempotencyKey
import info.proteo.cupcakelims.core.network.isIdempotentRequestInProgress
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.metadata.data.AttachLocalSdrfToJobPayload
import info.proteo.cupcakelims.metadata.data.BulkSampleValueEntry
import info.proteo.cupcakelims.metadata.data.QueuedBulkMetadataColumnValuesPayload
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OutboxRepository @Inject constructor(
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun daoFor(instanceId: String?) = databaseProvider.databaseFor(instanceId).outboxDao()

    suspend fun cancelPendingFor(instanceId: String?, relatedClientId: String) {
        daoFor(instanceId).deleteByRelatedClientId(relatedClientId)
    }

    suspend fun enqueue(
        instanceId: String?,
        operationType: OutboxOperationType,
        relatedClientId: String,
        payloadJson: String? = null
    ) {
        val dao = daoFor(instanceId)
        val nextSequence = (dao.maxSequence() ?: 0L) + 1L
        dao.insert(
            OutboxEntity(
                id = UUID.randomUUID().toString(),
                operationType = operationType.wireValue,
                relatedClientId = relatedClientId,
                payloadJson = payloadJson,
                createdAt = System.currentTimeMillis(),
                sequence = nextSequence
            )
        )
    }

    suspend fun enqueueOrMergeBulkMetadataColumnValues(
        instanceId: String?,
        incoming: QueuedBulkMetadataColumnValuesPayload
    ) {
        if (incoming.updates.isEmpty()) return
        val dao = daoFor(instanceId)
        val pending = dao.fetchPending()
        val bulkOp = OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue
        val singleOp = OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue

        var combinedUpdates = emptyList<BulkSampleValueEntry>()
        var earliestExpected: String? = null
        var resolvedOwnerId = incoming.ownerServerId
        val obsoleteIds = mutableListOf<String>()

        for (entry in pending) {
            val raw = entry.payloadJson ?: continue
            if (entry.operationType == bulkOp) {
                val decoded = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: continue
                if (decoded.columnId != incoming.columnId) continue
                combinedUpdates = QueuedBulkMetadataColumnValuesPayload.mergedUpdates(combinedUpdates, decoded.updates)
                if (earliestExpected == null) earliestExpected = decoded.expectedUpdatedAt
                if (resolvedOwnerId == 0L && decoded.ownerServerId != 0L) resolvedOwnerId = decoded.ownerServerId
                obsoleteIds += entry.id
            } else if (entry.operationType == singleOp) {
                val decoded = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: continue
                if (decoded.columnId != incoming.columnId || decoded.valueType != "sample_specific") continue
                val indices = decoded.sampleIndices.orEmpty()
                if (indices.isEmpty()) continue
                val converted = indices.map { BulkSampleValueEntry(sampleIndex = it, value = decoded.value) }
                combinedUpdates = QueuedBulkMetadataColumnValuesPayload.mergedUpdates(combinedUpdates, converted)
                if (earliestExpected == null) earliestExpected = decoded.expectedUpdatedAt
                if (resolvedOwnerId == 0L && decoded.ownerServerId != 0L) resolvedOwnerId = decoded.ownerServerId
                obsoleteIds += entry.id
            }
        }

        val mergedPayload = QueuedBulkMetadataColumnValuesPayload(
            scope = incoming.scope,
            ownerServerId = resolvedOwnerId,
            columnId = incoming.columnId,
            updates = QueuedBulkMetadataColumnValuesPayload.mergedUpdates(combinedUpdates, incoming.updates),
            expectedUpdatedAt = earliestExpected ?: incoming.expectedUpdatedAt
        )
        val encoded = json.encodeToString(mergedPayload)

        for (obsoleteId in obsoleteIds) {
            dao.delete(obsoleteId)
        }
        enqueue(
            instanceId = instanceId,
            operationType = OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES,
            relatedClientId = UUID.randomUUID().toString(),
            payloadJson = encoded
        )
    }

    suspend fun enqueueOrMergeMetadataColumnValue(
        instanceId: String?,
        incoming: QueuedMetadataValueUpdatePayload
    ) {
        val dao = daoFor(instanceId)
        val pending = dao.fetchPending()
        val bulkOp = OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue
        val singleOp = OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue

        if (incoming.valueType == "sample_specific" && !incoming.sampleIndices.isNullOrEmpty()) {
            val hasExistingSampleEdit = pending.any { entry ->
                val raw = entry.payloadJson ?: return@any false
                when (entry.operationType) {
                    bulkOp -> runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }
                        .getOrNull()?.columnId == incoming.columnId
                    singleOp -> runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }
                        .getOrNull()?.let { it.columnId == incoming.columnId && it.valueType == "sample_specific" } == true
                    else -> false
                }
            }
            if (hasExistingSampleEdit) {
                val updates = incoming.sampleIndices.map { BulkSampleValueEntry(sampleIndex = it, value = incoming.value) }
                enqueueOrMergeBulkMetadataColumnValues(
                    instanceId = instanceId,
                    incoming = QueuedBulkMetadataColumnValuesPayload(
                        scope = incoming.scope,
                        ownerServerId = incoming.ownerServerId,
                        columnId = incoming.columnId,
                        updates = updates,
                        expectedUpdatedAt = incoming.expectedUpdatedAt
                    )
                )
                return
            }
        }

        var earliestExpected: String? = null
        var resolvedOwnerId = incoming.ownerServerId
        val obsoleteIds = mutableListOf<String>()

        for (entry in pending) {
            val raw = entry.payloadJson ?: continue
            if (entry.operationType == singleOp) {
                val decoded = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: continue
                if (decoded.columnId != incoming.columnId) continue
                if (incoming.valueType == "replace_all" || decoded.valueType == incoming.valueType) {
                    if (earliestExpected == null) earliestExpected = decoded.expectedUpdatedAt
                    if (resolvedOwnerId == 0L && decoded.ownerServerId != 0L) resolvedOwnerId = decoded.ownerServerId
                    obsoleteIds += entry.id
                }
            } else if (incoming.valueType == "replace_all" && entry.operationType == bulkOp) {
                val decoded = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: continue
                if (decoded.columnId != incoming.columnId) continue
                if (earliestExpected == null) earliestExpected = decoded.expectedUpdatedAt
                if (resolvedOwnerId == 0L && decoded.ownerServerId != 0L) resolvedOwnerId = decoded.ownerServerId
                obsoleteIds += entry.id
            }
        }

        val finalPayload = incoming.copy(
            ownerServerId = resolvedOwnerId,
            expectedUpdatedAt = earliestExpected ?: incoming.expectedUpdatedAt
        )
        val encoded = json.encodeToString(finalPayload)

        for (obsoleteId in obsoleteIds) {
            dao.delete(obsoleteId)
        }
        enqueue(
            instanceId = instanceId,
            operationType = OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE,
            relatedClientId = UUID.randomUUID().toString(),
            payloadJson = encoded
        )
    }

    suspend fun restampMetadataExpectation(
        instanceId: String?,
        columnId: Long,
        oldValue: String?,
        newValue: String?,
        sentId: String
    ) {
        if (oldValue == null || newValue == null || oldValue == newValue) return
        val dao = daoFor(instanceId)
        for (entry in dao.fetchPending()) {
            if (entry.id == sentId) continue
            val raw = entry.payloadJson ?: continue
            when (entry.operationType) {
                OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue -> {
                    val payload = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: continue
                    if (payload.columnId == columnId && payload.expectedUpdatedAt == oldValue) {
                        dao.updatePayload(entry.id, json.encodeToString(payload.copy(expectedUpdatedAt = newValue)))
                    }
                }
                OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue -> {
                    val payload = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: continue
                    if (payload.columnId == columnId && payload.expectedUpdatedAt == oldValue) {
                        dao.updatePayload(entry.id, json.encodeToString(payload.copy(expectedUpdatedAt = newValue)))
                    }
                }
            }
        }
    }

    suspend fun remapMetadataColumnId(instanceId: String?, oldColumnId: Long, newColumnId: Long) {
        val dao = daoFor(instanceId)
        val pending = dao.fetchPending()
        for (entry in pending) {
            val raw = entry.payloadJson ?: continue
            if (entry.operationType == OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue) {
                val payload = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: continue
                if (payload.columnId == oldColumnId) {
                    dao.updatePayload(entry.id, json.encodeToString(payload.copy(columnId = newColumnId)))
                }
            } else if (entry.operationType == OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue) {
                val payload = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: continue
                if (payload.columnId == oldColumnId) {
                    dao.updatePayload(entry.id, json.encodeToString(payload.copy(columnId = newColumnId)))
                }
            }
        }
    }

    suspend fun keepLocalMetadataConflict(instanceId: String?, id: String) {
        val dao = daoFor(instanceId)
        val entry = dao.fetchById(id) ?: return
        val raw = entry.payloadJson ?: return
        val updatedJson = when (entry.operationType) {
            OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue -> {
                val payload = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: return
                json.encodeToString(payload.copy(expectedUpdatedAt = null))
            }
            OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue -> {
                val payload = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: return
                json.encodeToString(payload.copy(expectedUpdatedAt = null))
            }
            else -> return
        }
        dao.requeueConflict(id, updatedJson)
    }

    suspend fun pendingOrConflictMetadataColumnIds(instanceId: String?): Set<Long> {
        val entries = daoFor(instanceId).fetchAll()
        val ids = mutableSetOf<Long>()
        for (entry in entries) {
            if (entry.status == "rejected") continue
            val raw = entry.payloadJson ?: continue
            val columnId = when (entry.operationType) {
                OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue ->
                    runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw).columnId }.getOrNull()
                OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue ->
                    runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw).columnId }.getOrNull()
                else -> null
            } ?: continue
            ids += columnId
        }
        return ids
    }

    suspend fun metadataConflictTarget(instanceId: String?, id: String): Pair<Long, Long>? {
        val entry = daoFor(instanceId).fetchById(id) ?: return null
        val raw = entry.payloadJson ?: return null
        return when (entry.operationType) {
            OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue -> {
                val payload = runCatching { json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw) }.getOrNull() ?: return null
                payload.ownerServerId to payload.columnId
            }
            OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue -> {
                val payload = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: return null
                payload.ownerServerId to payload.columnId
            }
            else -> null
        }
    }

    fun observeEntries(instanceId: String?): kotlinx.coroutines.flow.Flow<List<OutboxEntity>> =
        databaseProvider.databaseFor(instanceId).outboxDao().observeAll()

    suspend fun requeueFailed(instanceId: String?) {
        databaseProvider.databaseFor(instanceId).outboxDao().requeueFailed()
    }

    suspend fun retryRejected(instanceId: String?, id: String) {
        daoFor(instanceId).requeueRejected(id, PARENT_REJECTED_REASON)
    }

    suspend fun retryAllRejected(instanceId: String?) {
        daoFor(instanceId).requeueAllRejected()
    }

    suspend fun discard(instanceId: String?, id: String) {
        daoFor(instanceId).delete(id)
    }

    suspend fun enqueueAttachLocalSdrfToJob(
        instanceId: String?,
        payload: AttachLocalSdrfToJobPayload
    ): String {
        val dao = daoFor(instanceId)
        val op = OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue
        for (entry in dao.fetchAll()) {
            if (entry.operationType != op) continue
            val existing = entry.payloadJson?.let {
                runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(it) }.getOrNull()
            }
            if (existing?.localDocumentId == payload.localDocumentId || existing?.jobClientId == payload.jobClientId) {
                dao.delete(entry.id)
            }
        }
        val id = UUID.randomUUID().toString()
        val nextSequence = (dao.maxSequence() ?: 0L) + 1L
        dao.insert(
            OutboxEntity(
                id = id,
                operationType = op,
                relatedClientId = payload.jobClientId,
                payloadJson = json.encodeToString(payload),
                createdAt = System.currentTimeMillis(),
                sequence = nextSequence
            )
        )
        return id
    }

    suspend fun updateQueuedAttachLocalSdrfSnapshot(
        instanceId: String?,
        localDocumentId: String,
        tsvSnapshot: String,
        snapshotVersion: Int
    ) {
        val dao = daoFor(instanceId)
        val op = OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue
        for (entry in dao.fetchPending()) {
            if (entry.operationType != op) continue
            val raw = entry.payloadJson ?: continue
            val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull() ?: continue
            if (payload.localDocumentId == localDocumentId) {
                val updated = payload.copy(tsvSnapshot = tsvSnapshot, snapshotVersion = snapshotVersion)
                dao.updatePayload(entry.id, json.encodeToString(updated))
            }
        }
    }

    suspend fun updateAttachLocalSdrfMetadataTableId(
        instanceId: String?,
        entryId: String,
        metadataTableServerId: Long
    ) {
        val dao = daoFor(instanceId)
        val entry = dao.fetchById(entryId) ?: return
        val raw = entry.payloadJson ?: return
        val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull() ?: return
        dao.updatePayload(entry.id, json.encodeToString(payload.copy(metadataTableServerId = metadataTableServerId)))
    }

    suspend fun pendingAttachLocalSdrfPayload(
        instanceId: String?,
        localDocumentId: String
    ): AttachLocalSdrfToJobPayload? {
        val dao = daoFor(instanceId)
        val op = OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue
        for (entry in dao.fetchPending()) {
            if (entry.operationType != op) continue
            val raw = entry.payloadJson ?: continue
            val payload = runCatching { json.decodeFromString<AttachLocalSdrfToJobPayload>(raw) }.getOrNull() ?: continue
            if (payload.localDocumentId == localDocumentId) return payload
        }
        return null
    }

    suspend fun hasPending(instanceId: String?, relatedClientId: String): Boolean =
        daoFor(instanceId).countPendingFor(relatedClientId) > 0

    suspend fun replayPending(
        instanceId: String?,
        replay: suspend (OutboxEntity) -> Unit
    ) {
        replayPending(instanceId, onEntryFailedOrRejected = null, replay = replay)
    }

    suspend fun replayPending(
        instanceId: String?,
        onEntryFailedOrRejected: (suspend (OutboxEntity) -> Unit)? = null,
        replay: suspend (OutboxEntity) -> Unit
    ) {
        val dao = daoFor(instanceId)
        for (snapshot in dao.fetchPending()) {
            val entry = if (snapshot.operationType in REFRESH_BEFORE_REPLAY_OPERATIONS) {
                dao.fetchById(snapshot.id) ?: continue
            } else {
                snapshot
            }
            try {
                IdempotencyKey.withKey(entry.id) { replay(entry) }
                dao.delete(entry.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncDependencyException) {
                if (hasRejectedParent(instanceId, entry)) {
                    dao.markRejected(entry.id, PARENT_REJECTED_REASON)
                    onEntryFailedOrRejected?.invoke(entry)
                } else {
                    dao.recordRetry(entry.id, e.message)
                }
            } catch (e: IOException) {
                dao.recordRetry(entry.id, e.message)
            } catch (e: HttpException) {
                val body = e.response()?.errorBody()?.string().orEmpty()
                handleHttpError(dao, entry, ApiError.Http(e.code(), body), onEntryFailedOrRejected)
            } catch (e: ApiError.Http) {
                handleHttpError(dao, entry, e, onEntryFailedOrRejected)
            } catch (e: Exception) {
                if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
                    dao.markRejected(entry.id, e.message ?: UNAVAILABLE_REASON)
                    onEntryFailedOrRejected?.invoke(entry)
                } else {
                    dao.markFailed(entry.id, e.message)
                }
            }
        }
    }

    private suspend fun handleHttpError(
        dao: OutboxDao,
        entry: OutboxEntity,
        e: ApiError.Http,
        onEntryFailedOrRejected: (suspend (OutboxEntity) -> Unit)?
    ) {
        if (e.isIdempotentRequestInProgress) {
            dao.recordRetry(entry.id, STILL_PROCESSING_REASON)
        } else if (e.status == CONFLICT_HTTP_STATUS &&
            (entry.operationType == OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue ||
                entry.operationType == OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue)
        ) {
            dao.markConflict(entry.id, METADATA_CONFLICT_REASON)
        } else if (e.status in UNAVAILABLE_HTTP_STATUSES) {
            val reason = if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
                when (e.status) {
                    403 -> "You do not have permission to modify this job's metadata table."
                    404, 410 -> "The target job is no longer available on the server."
                    else -> UNAVAILABLE_REASON
                }
            } else {
                UNAVAILABLE_REASON
            }
            dao.markRejected(entry.id, reason)
            onEntryFailedOrRejected?.invoke(entry)
        } else if (e.status in PERMANENT_HTTP_STATUSES) {
            dao.markRejected(entry.id, e.userFacingMessage)
            onEntryFailedOrRejected?.invoke(entry)
        } else if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
            dao.recordRetry(entry.id, e.userFacingMessage)
        } else {
            dao.markFailed(entry.id, e.userFacingMessage)
        }
    }

    suspend fun outcomes(instanceId: String?, ids: List<String>): Map<String, OutboxOutcome> {
        val entries = daoFor(instanceId).fetchByIds(ids).associateBy { it.id }
        return ids.associateWith { id ->
            val entry = entries[id]
            when {
                entry == null -> OutboxOutcome.Sent
                entry.status == "rejected" || entry.status == "conflict" -> OutboxOutcome.Rejected(entry.lastError.orEmpty())
                else -> OutboxOutcome.Waiting(entry.lastError)
            }
        }
    }

    private suspend fun hasRejectedParent(instanceId: String?, entry: OutboxEntity): Boolean {
        if (daoFor(instanceId).countRejected() == 0) return false
        val parents = parentClientIds(instanceId, entry)
        if (parents.isEmpty()) return false
        return daoFor(instanceId).countRejectedFor(parents) > 0
    }

    private fun parentClientIds(instanceId: String?, entry: OutboxEntity): List<String> {
        val type = OutboxOperationType.entries.firstOrNull { it.wireValue == entry.operationType } ?: return emptyList()
        if (type == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB) {
            return listOf(entry.relatedClientId)
        }
        val query = when (type) {
            OutboxOperationType.CREATE_SECTION -> "SELECT protocolClientId FROM protocol_sections WHERE clientId = ?"
            OutboxOperationType.CREATE_STEP -> "SELECT sectionClientId FROM protocol_steps WHERE clientId = ?"
            OutboxOperationType.CREATE_STEP_REAGENT -> "SELECT stepClientId FROM step_reagents WHERE clientId = ?"
            OutboxOperationType.CREATE_REAGENT_ACTION -> "SELECT storedReagentClientId FROM reagent_actions WHERE clientId = ?"
            OutboxOperationType.CREATE_JOB -> "SELECT projectClientId FROM jobs WHERE clientId = ?"
            OutboxOperationType.CREATE_TEXT_ANNOTATION, OutboxOperationType.CREATE_FILE_ANNOTATION ->
                "SELECT sessionClientId, stepClientId FROM step_annotations WHERE clientId = ?"
            OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION -> "SELECT sessionClientId FROM step_annotations WHERE clientId = ?"
            OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE,
            OutboxOperationType.UPDATE_ANNOTATION_TRANSCRIPTION,
            OutboxOperationType.REQUEST_SERVER_TRANSCRIPTION -> "SELECT clientId FROM step_annotations WHERE clientId = ?"
            OutboxOperationType.CREATE_JOB_TEXT_NOTE, OutboxOperationType.CREATE_JOB_FILE_NOTE ->
                "SELECT jobClientId FROM job_notes WHERE clientId = ?"
            OutboxOperationType.UPDATE_JOB_NOTE_TRANSCRIPTION,
            OutboxOperationType.REQUEST_JOB_NOTE_TRANSCRIPTION -> "SELECT clientId FROM job_notes WHERE clientId = ?"
            OutboxOperationType.SYNC_TIME_KEEPER_ACTION -> "SELECT sessionClientId, stepClientId FROM time_keepers WHERE clientId = ?"
            OutboxOperationType.CREATE_SESSION -> "SELECT protocolClientIds FROM sessions WHERE clientId = ?"
            OutboxOperationType.CREATE_TRANSCRIPTION_TERM ->
                "SELECT projectClientId, protocolClientId FROM transcription_terms WHERE clientId = ?"
            else -> return emptyList()
        }
        val database = databaseProvider.databaseFor(instanceId).openHelper.readableDatabase
        database.query(query, arrayOf(entry.relatedClientId)).use { cursor ->
            if (!cursor.moveToFirst()) return emptyList()
            if (type == OutboxOperationType.CREATE_SESSION) {
                val raw = cursor.getString(0) ?: return emptyList()
                return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            }
            return (0 until cursor.columnCount).mapNotNull { index ->
                if (cursor.isNull(index)) null else cursor.getString(index)
            }
        }
    }

    companion object {
        const val PARENT_REJECTED_REASON = "Parent change was rejected"
        const val STILL_PROCESSING_REASON = "The server is still saving an earlier copy of this change. It is checked again on the next sync."
        const val UNAVAILABLE_REASON = "What this change belongs to is no longer available to you. It may have been deleted, or you may no longer have access to it."
        const val METADATA_CONFLICT_REASON = "This metadata column changed on the server since your last sync. Choose Keep Mine to overwrite the server, or Use Server to drop this local edit."
        const val CONFLICT_HTTP_STATUS = 409
        val METADATA_VALUE_OPERATIONS = setOf(
            OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue,
            OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue
        )
        val REFRESH_BEFORE_REPLAY_OPERATIONS = METADATA_VALUE_OPERATIONS +
            OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue
        val UNAVAILABLE_HTTP_STATUSES = setOf(403, 404, 410)
        val PERMANENT_HTTP_STATUSES = setOf(400, 403, 404, 410, 422)
    }
}

sealed interface OutboxOutcome {
    data object Sent : OutboxOutcome
    data class Waiting(val reason: String?) : OutboxOutcome
    data class Rejected(val reason: String) : OutboxOutcome
}
