package info.proteo.cupcakelims.session.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "step_variations")
data class StepVariationEntity(
    @PrimaryKey val serverId: Long,
    val stepServerId: Long,
    val sessionServerId: Long?,
    val variationDescription: String,
    val variationDuration: Int
)

@Dao
interface StepVariationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StepVariationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<StepVariationEntity>)

    @Query("SELECT * FROM step_variations WHERE sessionServerId = :sessionServerId ORDER BY serverId")
    fun observeForSession(sessionServerId: Long): Flow<List<StepVariationEntity>>

    @Query("SELECT * FROM step_variations ORDER BY serverId")
    suspend fun all(): List<StepVariationEntity>

    @Query("DELETE FROM step_variations WHERE sessionServerId = :sessionServerId AND serverId NOT IN (:keepServerIds)")
    suspend fun deleteMissingForSession(sessionServerId: Long, keepServerIds: List<Long>)

    @Query("DELETE FROM step_variations WHERE sessionServerId = :sessionServerId")
    suspend fun deleteAllForSession(sessionServerId: Long)
}
