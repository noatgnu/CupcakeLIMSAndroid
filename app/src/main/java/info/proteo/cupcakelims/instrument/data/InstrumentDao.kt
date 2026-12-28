package info.proteo.cupcakelims.instrument.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface InstrumentDao {
    @Query("SELECT * FROM instruments ORDER BY name ASC")
    fun observeAll(): Flow<List<InstrumentEntity>>

    @Query("SELECT * FROM instruments")
    suspend fun all(): List<InstrumentEntity>

    @Query("SELECT * FROM instruments WHERE serverId = :serverId")
    fun observeByServerId(serverId: Long): Flow<InstrumentEntity?>

    @Query("SELECT * FROM instruments WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): InstrumentEntity?

    @Query("SELECT serverId FROM instruments")
    suspend fun allServerIds(): List<Long>

    @Upsert
    suspend fun upsert(entity: InstrumentEntity)

    @Query("DELETE FROM instruments WHERE serverId IN (:serverIds)")
    suspend fun deleteByServerIds(serverIds: List<Long>)

    @Query("SELECT * FROM instruments WHERE missingSince IS NULL ORDER BY name ASC")
    fun observeAvailable(): Flow<List<InstrumentEntity>>

    @Query("UPDATE instruments SET missingSince = :at WHERE serverId IN (:serverIds) AND missingSince IS NULL")
    suspend fun markMissing(serverIds: List<Long>, at: Long)
}
