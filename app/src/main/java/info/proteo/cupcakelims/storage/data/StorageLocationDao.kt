package info.proteo.cupcakelims.storage.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StorageLocationDao {
    @Query(
        "SELECT * FROM storage_locations WHERE " +
            "(:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId " +
            "ORDER BY name ASC"
    )
    fun observeChildren(parentId: Long?): Flow<List<StorageLocationEntity>>

    @Query("SELECT * FROM storage_locations ORDER BY name ASC")
    fun observeAll(): Flow<List<StorageLocationEntity>>

    @Query("SELECT * FROM storage_locations ORDER BY name ASC")
    suspend fun getAll(): List<StorageLocationEntity>

    @Query("SELECT * FROM storage_locations WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): StorageLocationEntity?

    @Query("SELECT serverId FROM storage_locations WHERE " +
        "(:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId")
    suspend fun childServerIds(parentId: Long?): List<Long>

    @Upsert
    suspend fun upsert(entity: StorageLocationEntity)

    @Query("DELETE FROM storage_locations WHERE serverId IN (:serverIds)")
    suspend fun deleteByServerIds(serverIds: List<Long>)
}
