package info.proteo.cupcakelims.metadata.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "cached_metadata_tables")
data class CachedMetadataTableEntity(
    @PrimaryKey val cacheKey: String,
    val tableId: Long,
    val payloadJson: String
)

@Dao
interface CachedMetadataTableDao {
    @Query("SELECT * FROM cached_metadata_tables WHERE cacheKey = :cacheKey")
    suspend fun getByKey(cacheKey: String): CachedMetadataTableEntity?

    @Query("SELECT * FROM cached_metadata_tables WHERE cacheKey = :cacheKey")
    fun observeByKey(cacheKey: String): Flow<CachedMetadataTableEntity?>

    @Query("SELECT * FROM cached_metadata_tables")
    suspend fun getAll(): List<CachedMetadataTableEntity>

    @Query("SELECT * FROM cached_metadata_tables")
    fun observeAll(): Flow<List<CachedMetadataTableEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedMetadataTableEntity)
}

@Serializable
data class QueuedMetadataValueUpdatePayload(
    val scope: String,
    val ownerServerId: Long,
    val columnId: Long,
    val value: String,
    val sampleIndices: List<Int>? = null,
    val valueType: String = "default",
    val expectedUpdatedAt: String? = null
)

@Serializable
data class QueuedBulkMetadataColumnValuesPayload(
    val scope: String,
    val ownerServerId: Long,
    val columnId: Long,
    val updates: List<BulkSampleValueEntry>,
    val expectedUpdatedAt: String? = null
) {
    companion object {
        fun mergedUpdates(
            existing: List<BulkSampleValueEntry>,
            incoming: List<BulkSampleValueEntry>
        ): List<BulkSampleValueEntry> {
            val bySample = linkedMapOf<Int, String>()
            for (item in existing) {
                bySample[item.sampleIndex] = item.value
            }
            for (item in incoming) {
                bySample[item.sampleIndex] = item.value
            }
            return bySample.keys.sorted().map { sampleIndex ->
                BulkSampleValueEntry(sampleIndex = sampleIndex, value = bySample[sampleIndex].orEmpty())
            }
        }
    }
}

@Serializable
data class QueuedAddMetadataColumnPayload(
    val scope: String,
    val ownerServerId: Long,
    val tableId: Long,
    val name: String,
    val type: String,
    val value: String? = null,
    val ontologyType: String? = null,
    val localColumnId: Long,
    val templateId: Long? = null,
    val linkTemplate: Boolean = false
)
