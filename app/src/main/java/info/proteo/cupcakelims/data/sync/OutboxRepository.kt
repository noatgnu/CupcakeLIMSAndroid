package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.core.network.IdempotencyKey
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

    suspend fun replayPending(instanceId: String?, replay: suspend (OutboxEntity) -> Unit) {
        val dao = daoFor(instanceId)
        for (entry in dao.fetchPending()) {
            try {
                IdempotencyKey.withKey(entry.id) { replay(entry) }
                dao.delete(entry.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncDependencyException) {
                dao.recordRetry(entry.id, e.message)
            } catch (e: IOException) {
                dao.recordRetry(entry.id, e.message)
            } catch (e: Exception) {
                dao.markFailed(entry.id, e.message)
            }
        }
    }
}
