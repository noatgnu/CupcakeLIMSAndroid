package info.proteo.cupcakelims.storage.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "reagent_actions",
    foreignKeys = [
        ForeignKey(
            entity = StoredReagentEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["storedReagentClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("storedReagentClientId")]
)
data class ReagentActionEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val storedReagentClientId: String,
    val actionType: String,
    val quantity: Double,
    val notes: String? = null,
    val sessionServerId: Long? = null,
    val stepServerId: Long? = null,
    val stepReagentServerId: Long? = null,
    val createdAt: Long
)

@Dao
interface ReagentActionDao {
    @Query("SELECT * FROM reagent_actions WHERE storedReagentClientId = :storedReagentClientId ORDER BY createdAt DESC")
    fun observeForReagent(storedReagentClientId: String): Flow<List<ReagentActionEntity>>

    @Query("SELECT * FROM reagent_actions")
    suspend fun all(): List<ReagentActionEntity>

    @Query("SELECT * FROM reagent_actions")
    fun observeAll(): Flow<List<ReagentActionEntity>>

    @Query("SELECT * FROM reagent_actions WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): ReagentActionEntity?

    @Upsert
    suspend fun upsert(entity: ReagentActionEntity)

    @Query("DELETE FROM reagent_actions WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
