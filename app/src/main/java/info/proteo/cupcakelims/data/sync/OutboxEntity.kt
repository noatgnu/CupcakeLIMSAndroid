package info.proteo.cupcakelims.data.sync

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val id: String,
    val operationType: String,
    val relatedClientId: String,
    val payloadJson: String? = null,
    val status: String = "pending",
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAt: Long,
    val sequence: Long
)

@Dao
interface OutboxDao {
    @Insert
    suspend fun insert(entry: OutboxEntity)

    @Query("SELECT MAX(sequence) FROM outbox")
    suspend fun maxSequence(): Long?

    @Query("SELECT * FROM outbox WHERE status NOT IN ('rejected', 'conflict') ORDER BY sequence ASC")
    suspend fun fetchPending(): List<OutboxEntity>

    @Query("SELECT * FROM outbox ORDER BY sequence ASC")
    suspend fun fetchAll(): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE id = :id LIMIT 1")
    suspend fun fetchById(id: String): OutboxEntity?

    @Query("SELECT * FROM outbox WHERE id IN (:ids)")
    suspend fun fetchByIds(ids: List<String>): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE status = 'rejected' ORDER BY sequence ASC")
    suspend fun fetchRejected(): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox WHERE status = 'rejected'")
    suspend fun countRejected(): Int

    @Query("SELECT COUNT(*) FROM outbox WHERE status NOT IN ('rejected', 'conflict') AND relatedClientId = :relatedClientId")
    suspend fun countPendingFor(relatedClientId: String): Int

    @Query("SELECT COUNT(*) FROM outbox WHERE status = 'rejected' AND relatedClientId IN (:clientIds)")
    suspend fun countRejectedFor(clientIds: List<String>): Int

    @Query("UPDATE outbox SET status = 'rejected', lastError = :error WHERE id = :id")
    suspend fun markRejected(id: String, error: String?)

    @Query("UPDATE outbox SET status = 'conflict', lastError = :error WHERE id = :id")
    suspend fun markConflict(id: String, error: String?)

    @Query("UPDATE outbox SET status = 'pending', lastError = NULL, payloadJson = :payloadJson WHERE id = :id")
    suspend fun requeueConflict(id: String, payloadJson: String)

    @Query("UPDATE outbox SET status = 'pending', lastError = NULL WHERE status = 'rejected' AND (id = :id OR lastError = :parentReason)")
    suspend fun requeueRejected(id: String, parentReason: String)

    @Query("UPDATE outbox SET status = 'pending', lastError = NULL WHERE status = 'rejected'")
    suspend fun requeueAllRejected()

    @Query("SELECT * FROM outbox ORDER BY sequence ASC")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<OutboxEntity>>

    @Query("UPDATE outbox SET status = 'pending', lastError = NULL WHERE status = 'failed'")
    suspend fun requeueFailed()

    @Query("UPDATE outbox SET status = 'pending', retryCount = retryCount + 1, lastError = :error WHERE id = :id")
    suspend fun recordRetry(id: String, error: String?)

    @Query("UPDATE outbox SET status = 'failed', lastError = :error WHERE id = :id")
    suspend fun markFailed(id: String, error: String?)

    @Query("UPDATE outbox SET payloadJson = :payloadJson WHERE id = :id")
    suspend fun updatePayload(id: String, payloadJson: String)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM outbox WHERE relatedClientId = :relatedClientId")
    suspend fun deleteByRelatedClientId(relatedClientId: String)
}
