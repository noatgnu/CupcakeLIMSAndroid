package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OutboxRepository @Inject constructor(
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private fun daoFor(instanceId: String?) = databaseProvider.databaseFor(instanceId).outboxDao()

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

    fun observeEntries(instanceId: String?): kotlinx.coroutines.flow.Flow<List<OutboxEntity>> =
        databaseProvider.databaseFor(instanceId).outboxDao().observeAll()

    suspend fun requeueFailed(instanceId: String?) {
        databaseProvider.databaseFor(instanceId).outboxDao().requeueFailed()
    }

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
