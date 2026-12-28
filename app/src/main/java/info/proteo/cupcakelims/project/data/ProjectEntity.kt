package info.proteo.cupcakelims.project.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val projectName: String,
    val projectDescription: String? = null,
    val sessionCount: Int = 0,
    val createdAt: Long,
    val missingSince: Long? = null
)

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects")
    suspend fun all(): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE clientId = :clientId")
    fun observeByClientId(clientId: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE clientId = :clientId")
    suspend fun deleteByClientId(clientId: String)

    @Query("SELECT * FROM projects WHERE missingSince IS NULL ORDER BY createdAt DESC")
    fun observeAvailable(): Flow<List<ProjectEntity>>

    @Query("SELECT serverId FROM projects WHERE serverId IS NOT NULL")
    suspend fun allServerIds(): List<Long>

    @Query("UPDATE projects SET missingSince = :at WHERE serverId IN (:serverIds) AND missingSince IS NULL")
    suspend fun markMissing(serverIds: List<Long>, at: Long)
}
