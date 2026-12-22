package info.proteo.cupcakelims.transcription.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

enum class TranscriptionTermScope(val wireValue: String) {
    GLOBAL("global"),
    PROJECT("project"),
    PROTOCOL("protocol");

    companion object {
        fun fromWireValue(value: String): TranscriptionTermScope =
            entries.firstOrNull { it.wireValue == value } ?: GLOBAL
    }
}

@Entity(tableName = "transcription_terms")
data class TranscriptionTermEntity(
    @PrimaryKey val clientId: String = UUID.randomUUID().toString(),
    val serverId: Long? = null,
    val text: String,
    val spokenForm: String = "",
    val scope: String,
    val projectClientId: String? = null,
    val projectServerId: Long? = null,
    val protocolClientId: String? = null,
    val protocolServerId: Long? = null,
    val canEdit: Boolean = true,
    val pendingDeletion: Boolean = false,
    val pendingUpdate: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val termScope: TranscriptionTermScope get() = TranscriptionTermScope.fromWireValue(scope)
}

@Dao
interface TranscriptionTermDao {
    @Query("SELECT * FROM transcription_terms ORDER BY createdAt, clientId")
    fun observeAll(): Flow<List<TranscriptionTermEntity>>

    @Query("SELECT * FROM transcription_terms ORDER BY createdAt, clientId")
    suspend fun all(): List<TranscriptionTermEntity>

    @Query("SELECT * FROM transcription_terms WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): TranscriptionTermEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TranscriptionTermEntity)

    @Query("DELETE FROM transcription_terms WHERE clientId = :clientId")
    suspend fun deleteByClientId(clientId: String)

    @Query("DELETE FROM transcription_terms WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: Long)
}
