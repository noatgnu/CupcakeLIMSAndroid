package info.proteo.cupcakelims.labgroup.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LabGroupDao {
    @Query("SELECT * FROM lab_groups ORDER BY name ASC")
    fun observeAll(): Flow<List<LabGroupEntity>>

    @Query("SELECT * FROM lab_groups")
    suspend fun all(): List<LabGroupEntity>

    @Query("SELECT * FROM lab_groups WHERE serverId = :serverId")
    fun observeByServerId(serverId: Long): Flow<LabGroupEntity?>

    @Query("SELECT * FROM lab_groups WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): LabGroupEntity?

    @Query("SELECT serverId FROM lab_groups")
    suspend fun allServerIds(): List<Long>

    @Upsert
    suspend fun upsert(entity: LabGroupEntity)

    @Query("DELETE FROM lab_groups WHERE serverId IN (:serverIds)")
    suspend fun deleteByServerIds(serverIds: List<Long>)
}
