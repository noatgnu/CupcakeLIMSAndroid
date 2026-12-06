package info.proteo.cupcakelims.protocol.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "protocol_ratings")
data class ProtocolRatingEntity(
    @PrimaryKey val protocolServerId: Long,
    val serverId: Long,
    val complexityRating: Int,
    val durationRating: Int
)

@Dao
interface ProtocolRatingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProtocolRatingEntity)

    @Query("SELECT * FROM protocol_ratings WHERE protocolServerId = :protocolServerId")
    fun observeForProtocol(protocolServerId: Long): Flow<ProtocolRatingEntity?>

    @Query("SELECT * FROM protocol_ratings WHERE protocolServerId = :protocolServerId")
    suspend fun forProtocol(protocolServerId: Long): ProtocolRatingEntity?

    @Query("SELECT * FROM protocol_ratings")
    suspend fun all(): List<ProtocolRatingEntity>

    @Query("DELETE FROM protocol_ratings WHERE protocolServerId NOT IN (:protocolServerIds)")
    suspend fun deleteMissing(protocolServerIds: List<Long>)

    @Query("DELETE FROM protocol_ratings")
    suspend fun deleteAll()
}
