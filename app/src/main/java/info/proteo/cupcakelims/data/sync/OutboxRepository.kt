package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generic FIFO outbox queue (doc 03 §2). Entity-agnostic — doesn't know how
 * to actually replay an entry, that's supplied by the caller (`SyncCoordinator`)
 * so this repository never needs to depend on every feature's repository.
 */
@Singleton
class OutboxRepository @Inject constructor(
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private fun daoFor(instanceId: String?) = databaseProvider.databaseFor(instanceId).outboxDao()

    /** A record about to be deleted locally can no longer be replayed — drop any queued entry for it. */
    suspend fun cancelPendingFor(instanceId: String?, relatedClientId: String) {
        daoFor(instanceId).deleteByRelatedClientId(relatedClientId)
    }

    suspend fun enqueue(instanceId: String?, operationType: OutboxOperationType, relatedClientId: String) {
        val dao = daoFor(instanceId)
        val nextSequence = (dao.maxSequence() ?: 0L) + 1L
        dao.insert(
            OutboxEntity(
                id = UUID.randomUUID().toString(),
                operationType = operationType.wireValue,
                relatedClientId = relatedClientId,
                createdAt = System.currentTimeMillis(),
                sequence = nextSequence
            )
        )
    }

    /**
     * Replays every pending (and failed — doc 03: failed is UI-only, still
     * retried) entry in strict FIFO order, one at a time. Retry
     * classification exactly mirrors `OutboxService.replayPending`:
     * transport/dependency failures requeue indefinitely, anything else is
     * marked failed but remains eligible for the next replay pass.
     */
    suspend fun replayPending(instanceId: String?, replay: suspend (OutboxEntity) -> Unit) {
        val dao = daoFor(instanceId)
        for (entry in dao.fetchPending()) {
            try {
                replay(entry)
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
