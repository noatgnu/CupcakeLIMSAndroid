package info.proteo.cupcakelims.job.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<JobEntity>>

    @Query(
        "UPDATE jobs SET projectClientId = (SELECT clientId FROM projects WHERE projects.serverId = jobs.projectId LIMIT 1) " +
            "WHERE projectId IS NOT NULL"
    )
    suspend fun relinkSyncedProjects()

    @Query("SELECT * FROM jobs")
    suspend fun all(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE clientId = :clientId")
    fun observeByClientId(clientId: String): Flow<JobEntity?>

    @Query("SELECT * FROM jobs WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): JobEntity?

    @Query("SELECT * FROM jobs WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): JobEntity?

    @Query("SELECT * FROM jobs WHERE serverId IS NOT NULL")
    suspend fun allSynced(): List<JobEntity>

    @Upsert
    suspend fun upsert(entity: JobEntity)

    @Query("DELETE FROM jobs WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
