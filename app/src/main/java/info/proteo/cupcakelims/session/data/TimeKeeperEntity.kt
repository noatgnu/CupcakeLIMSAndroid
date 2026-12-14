package info.proteo.cupcakelims.session.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "time_keepers")
data class TimeKeeperEntity(
    @PrimaryKey val clientId: String = UUID.randomUUID().toString(),
    val serverId: Long? = null,
    val sessionClientId: String,
    val stepClientId: String?,
    val started: Boolean = false,
    val startTime: String? = null,
    val currentDuration: Int = 0,
    val originalDuration: Int = 0
)

@Dao
interface TimeKeeperDao {
    @Query("SELECT * FROM time_keepers WHERE sessionClientId = :sessionClientId")
    fun observeForSession(sessionClientId: String): Flow<List<TimeKeeperEntity>>

    @Query("SELECT * FROM time_keepers")
    suspend fun all(): List<TimeKeeperEntity>

    @Query("SELECT * FROM time_keepers")
    fun observeAll(): Flow<List<TimeKeeperEntity>>

    @Query("SELECT * FROM time_keepers WHERE sessionClientId = :sessionClientId")
    suspend fun getForSession(sessionClientId: String): List<TimeKeeperEntity>

    @Query("SELECT * FROM time_keepers WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): TimeKeeperEntity?

    @Query("SELECT * FROM time_keepers WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): TimeKeeperEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TimeKeeperEntity)

    @Query("DELETE FROM time_keepers WHERE sessionClientId = :sessionClientId AND serverId IS NOT NULL")
    suspend fun deleteSyncedForSession(sessionClientId: String)

    @Query("DELETE FROM time_keepers WHERE sessionClientId = :sessionClientId")
    suspend fun deleteForSession(sessionClientId: String)
}
