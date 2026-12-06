package info.proteo.cupcakelims.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "instance_metadata")
data class InstanceMetadataEntity(
    @PrimaryKey val id: Int = 0,
    val currentUserId: Long? = null,
    val isStaff: Boolean = false,
    val baseUrlString: String? = null,
    val username: String? = null,
    val email: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val isForceOffline: Boolean = false
)

@Dao
interface InstanceMetadataDao {
    @Query("SELECT * FROM instance_metadata WHERE id = 0")
    fun observe(): Flow<InstanceMetadataEntity?>

    @Query("SELECT * FROM instance_metadata WHERE id = 0")
    suspend fun get(): InstanceMetadataEntity?

    @Upsert
    suspend fun upsert(entity: InstanceMetadataEntity)

    @Query("DELETE FROM instance_metadata")
    suspend fun clear()
}
