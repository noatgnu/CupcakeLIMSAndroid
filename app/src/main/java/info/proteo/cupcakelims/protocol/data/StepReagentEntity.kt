package info.proteo.cupcakelims.protocol.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "step_reagents",
    foreignKeys = [
        ForeignKey(
            entity = ProtocolStepEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["stepClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("stepClientId"), Index("serverId")]
)
data class StepReagentEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val stepClientId: String,
    val reagentServerId: Long? = null,
    val reagentName: String,
    val reagentUnit: String,
    val quantity: Double = 0.0,
    val scalable: Boolean = false,
    val scalableFactor: Double = 1.0
)

@Dao
interface StepReagentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StepReagentEntity)

    @Update
    suspend fun update(entity: StepReagentEntity)

    @Query("SELECT * FROM step_reagents WHERE stepClientId = :stepClientId ORDER BY reagentName")
    fun observeForStep(stepClientId: String): Flow<List<StepReagentEntity>>

    @Query("SELECT * FROM step_reagents WHERE stepClientId = :stepClientId ORDER BY reagentName")
    suspend fun forStep(stepClientId: String): List<StepReagentEntity>

    @Query("SELECT * FROM step_reagents WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): StepReagentEntity?

    @Query("SELECT * FROM step_reagents WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): StepReagentEntity?

    @Query("SELECT * FROM step_reagents")
    suspend fun all(): List<StepReagentEntity>

    @Query("SELECT * FROM step_reagents ORDER BY reagentName")
    fun observeAll(): Flow<List<StepReagentEntity>>

    @Query("SELECT DISTINCT reagentName FROM step_reagents")
    suspend fun allReagentNames(): List<String>

    @Query("SELECT * FROM step_reagents WHERE serverId IS NOT NULL")
    suspend fun allSynced(): List<StepReagentEntity>

    @Query("DELETE FROM step_reagents WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
