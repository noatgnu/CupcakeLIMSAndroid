package info.proteo.cupcakelims.job.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "job_bookings",
    foreignKeys = [
        ForeignKey(
            entity = JobEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["jobClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("jobClientId"), Index(value = ["serverId"], unique = true)]
)
data class JobBookingEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long,
    val jobClientId: String,
    val annotationText: String = "",
    val order: Int = 0,
    val instrumentUsageServerId: Long? = null
)

@Dao
interface JobBookingDao {
    @Query("SELECT * FROM job_bookings WHERE jobClientId = :jobClientId ORDER BY `order`, serverId")
    fun observeForJob(jobClientId: String): Flow<List<JobBookingEntity>>

    @Query("SELECT * FROM job_bookings WHERE jobClientId = :jobClientId")
    suspend fun forJob(jobClientId: String): List<JobBookingEntity>

    @Query("SELECT * FROM job_bookings")
    suspend fun all(): List<JobBookingEntity>

    @Query("SELECT * FROM job_bookings WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): JobBookingEntity?

    @Upsert
    suspend fun upsert(entity: JobBookingEntity)

    @Query("DELETE FROM job_bookings WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
