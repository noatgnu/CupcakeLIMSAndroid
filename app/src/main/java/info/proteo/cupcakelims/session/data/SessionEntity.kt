package info.proteo.cupcakelims.session.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Dual-ID pattern (doc 01) — mirrors `CachedSession`. */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val name: String? = null,
    val enabled: Boolean = false,
    val status: String = "draft",
    /** Server IDs of protocols attached to this session — may be a subset of
     *  [protocolClientIds] if some haven't synced yet. */
    val protocolServerIds: List<Long> = emptyList(),
    /** Source of truth for "which protocols are attached" — local IDs,
     *  resolved to server IDs at sync time (doc 01's dual-array pattern). */
    val protocolClientIds: List<String> = emptyList(),
    val isLocallyAuthored: Boolean = false,
    val createdAt: Long
)

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE clientId = :clientId")
    fun observeByClientId(clientId: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE serverId IS NOT NULL")
    suspend fun allSynced(): List<SessionEntity>

    @Upsert
    suspend fun upsert(entity: SessionEntity)

    @Query("DELETE FROM sessions WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
