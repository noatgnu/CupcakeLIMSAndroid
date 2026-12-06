package info.proteo.cupcakelims.metadata.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import java.util.UUID

@Entity(tableName = "favourite_metadata_options")
data class FavouriteMetadataOptionEntity(
    @PrimaryKey val clientId: String = UUID.randomUUID().toString(),
    val serverId: Long? = null,
    val name: String,
    val type: String,
    val value: String? = null,
    val displayValue: String? = null,
    val userId: Long? = null,
    val userUsername: String? = null,
    val labGroupId: Long? = null,
    val labGroupName: String? = null,
    val isGlobal: Boolean = false,
    val pendingDeletion: Boolean = false
)

@Dao
interface FavouriteMetadataOptionDao {
    @Query("SELECT * FROM favourite_metadata_options")
    suspend fun getAll(): List<FavouriteMetadataOptionEntity>

    @Query("SELECT * FROM favourite_metadata_options WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): FavouriteMetadataOptionEntity?

    @Query("SELECT * FROM favourite_metadata_options WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: Long): FavouriteMetadataOptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavouriteMetadataOptionEntity)

    @Query("DELETE FROM favourite_metadata_options WHERE clientId = :clientId")
    suspend fun deleteByClientId(clientId: String)

    @Query("DELETE FROM favourite_metadata_options WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: Long)
}
