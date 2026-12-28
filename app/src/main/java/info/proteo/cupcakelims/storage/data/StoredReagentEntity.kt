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
    tableName = "stored_reagents",
    foreignKeys = [
        ForeignKey(
            entity = StorageLocationEntity::class,
            parentColumns = ["serverId"],
            childColumns = ["storageLocationServerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("storageLocationServerId")]
)
data class StoredReagentEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val storageLocationServerId: Long,
    val reagentServerId: Long? = null,
    val reagentName: String,
    val reagentUnit: String,
    val quantity: Double,
    val currentQuantity: Double? = null,
    val molecularWeight: Double? = null,
    val notes: String? = null,
    val barcode: String? = null,
    val shareable: Boolean = true,
    val accessAll: Boolean = false,
    val accessUsersCsv: String = "",
    val accessLabGroupsCsv: String = "",
    val pngBase64: String? = null,
    val expirationDate: String? = null,
    val lowStockThreshold: Double? = null,
    val notifyOnLowStock: Boolean = false,
    val metadataTableId: Long? = null,
    val createdAt: Long,
    val missingSince: Long? = null
)

@Dao
interface StoredReagentDao {
    @Query("SELECT * FROM stored_reagents WHERE storageLocationServerId = :locationServerId ORDER BY reagentName ASC")
    fun observeForLocation(locationServerId: Long): Flow<List<StoredReagentEntity>>

    @Query("SELECT DISTINCT reagentName FROM stored_reagents WHERE reagentName IS NOT NULL AND reagentName != ''")
    suspend fun allReagentNames(): List<String>

    @Query("SELECT * FROM stored_reagents ORDER BY reagentName ASC")
    fun observeAll(): Flow<List<StoredReagentEntity>>

    @Query("SELECT * FROM stored_reagents ORDER BY reagentName ASC")
    suspend fun getAll(): List<StoredReagentEntity>

    @Query("SELECT * FROM stored_reagents WHERE LOWER(barcode) = LOWER(:barcode) ORDER BY reagentName ASC")
    suspend fun findByBarcode(barcode: String): List<StoredReagentEntity>

    @Query("DELETE FROM stored_reagents WHERE clientId = :clientId")
    suspend fun deleteByClientId(clientId: String)

    @Query("SELECT * FROM stored_reagents WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): StoredReagentEntity?

    @Query("SELECT * FROM stored_reagents WHERE clientId = :clientId")
    fun observeByClientId(clientId: String): Flow<StoredReagentEntity?>

    @Query("SELECT * FROM stored_reagents WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): StoredReagentEntity?

    @Query("SELECT * FROM stored_reagents WHERE storageLocationServerId = :locationServerId AND serverId IS NOT NULL")
    suspend fun allSyncedForLocation(locationServerId: Long): List<StoredReagentEntity>

    @Upsert
    suspend fun upsert(entity: StoredReagentEntity)

    @Query("DELETE FROM stored_reagents WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)

    @Query("SELECT * FROM stored_reagents WHERE storageLocationServerId = :locationServerId AND missingSince IS NULL ORDER BY reagentName ASC")
    fun observeAvailableForLocation(locationServerId: Long): Flow<List<StoredReagentEntity>>

    @Query("SELECT * FROM stored_reagents WHERE missingSince IS NULL ORDER BY reagentName ASC")
    fun observeAvailable(): Flow<List<StoredReagentEntity>>

    @Query("UPDATE stored_reagents SET missingSince = :at WHERE serverId IN (:serverIds) AND missingSince IS NULL")
    suspend fun markMissing(serverIds: List<Long>, at: Long)
}
