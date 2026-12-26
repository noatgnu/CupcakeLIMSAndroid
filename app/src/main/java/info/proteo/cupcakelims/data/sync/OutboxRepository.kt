package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.IdempotencyKey
import info.proteo.cupcakelims.core.network.isIdempotentRequestInProgress
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    suspend fun remapMetadataColumnId(instanceId: String?, oldColumnId: Long, newColumnId: Long) {
        val dao = daoFor(instanceId)
        val pending = dao.fetchPending()
        for (entry in pending) {
            if (entry.operationType != OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE.wireValue) continue
            val raw = entry.payloadJson ?: continue
            val payload = runCatching { json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw) }.getOrNull() ?: continue
            if (payload.columnId == oldColumnId) {
                dao.updatePayload(entry.id, json.encodeToString(payload.copy(columnId = newColumnId)))
            }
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

    suspend fun hasPending(instanceId: String?, relatedClientId: String): Boolean =
        daoFor(instanceId).countPendingFor(relatedClientId) > 0

    suspend fun replayPending(instanceId: String?, replay: suspend (OutboxEntity) -> Unit) {
        val dao = daoFor(instanceId)
        for (entry in dao.fetchPending()) {
            try {
                IdempotencyKey.withKey(entry.id) { replay(entry) }
                dao.delete(entry.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncDependencyException) {
                if (hasRejectedParent(instanceId, entry)) {
                    dao.markRejected(entry.id, PARENT_REJECTED_REASON)
                } else {
                    dao.recordRetry(entry.id, e.message)
                }
            } catch (e: IOException) {
                dao.recordRetry(entry.id, e.message)
            } catch (e: ApiError.Http) {
                if (e.isIdempotentRequestInProgress) {
                    dao.recordRetry(entry.id, STILL_PROCESSING_REASON)
                } else if (e.status in UNAVAILABLE_HTTP_STATUSES) {
                    dao.markRejected(entry.id, UNAVAILABLE_REASON)
                } else if (e.status in PERMANENT_HTTP_STATUSES) {
                    dao.markRejected(entry.id, e.userFacingMessage)
                } else {
                    dao.markFailed(entry.id, e.userFacingMessage)
                }
            } catch (e: Exception) {
                dao.markFailed(entry.id, e.message)
            }
        }
    }

    suspend fun outcomes(instanceId: String?, ids: List<String>): Map<String, OutboxOutcome> {
        val entries = daoFor(instanceId).fetchByIds(ids).associateBy { it.id }
        return ids.associateWith { id ->
            val entry = entries[id]
            when {
                entry == null -> OutboxOutcome.Sent
                entry.status == "rejected" -> OutboxOutcome.Rejected(entry.lastError.orEmpty())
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
        val UNAVAILABLE_HTTP_STATUSES = setOf(403, 404, 410)
        val PERMANENT_HTTP_STATUSES = setOf(400, 403, 404, 410, 422)
    }
}

sealed interface OutboxOutcome {
    data object Sent : OutboxOutcome
    data class Waiting(val reason: String?) : OutboxOutcome
    data class Rejected(val reason: String) : OutboxOutcome
}
