package info.proteo.cupcakelims.session.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "step_annotations",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["sessionClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionClientId"), Index("stepClientId")]
)
data class StepAnnotationEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val sessionClientId: String,
    val stepClientId: String,
    val annotationText: String,
    val annotationType: String = "text",
    val pendingFileName: String? = null,
    val fileUrl: String? = null,
    val transcription: String? = null,
    val scratched: Boolean = false,
    val order: Int = 0,
    val createdAt: Long,
    val transcriptionLanguage: String? = null,
    val translation: String? = null,
    val instrumentUsageServerId: Long? = null,
    val annotationServerId: Long? = null
)

@Dao
interface StepAnnotationDao {
    @Query("SELECT * FROM step_annotations")
    suspend fun all(): List<StepAnnotationEntity>

    @Query("SELECT * FROM step_annotations")
    fun observeAll(): Flow<List<StepAnnotationEntity>>

    @Query("SELECT * FROM step_annotations WHERE sessionClientId = :sessionClientId ORDER BY stepClientId, `order`, createdAt")
    fun observeForSession(sessionClientId: String): Flow<List<StepAnnotationEntity>>

    @Query("SELECT * FROM step_annotations WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): StepAnnotationEntity?

    @Query("SELECT * FROM step_annotations WHERE serverId = :serverId AND stepClientId != '' LIMIT 1")
    suspend fun getByServerId(serverId: Long): StepAnnotationEntity?

    @Query("SELECT * FROM step_annotations WHERE sessionClientId = :sessionClientId AND serverId IS NOT NULL AND stepClientId != ''")
    suspend fun allSyncedForSession(sessionClientId: String): List<StepAnnotationEntity>

    @Query("SELECT * FROM step_annotations WHERE sessionClientId = :sessionClientId AND serverId IS NOT NULL AND stepClientId = ''")
    suspend fun allSyncedSessionNotes(sessionClientId: String): List<StepAnnotationEntity>

    @Query("SELECT * FROM step_annotations WHERE serverId = :serverId AND stepClientId = '' LIMIT 1")
    suspend fun getSessionNoteByServerId(serverId: Long): StepAnnotationEntity?

    @Query("SELECT * FROM step_annotations WHERE sessionClientId = :sessionClientId AND stepClientId = '' ORDER BY `order`, createdAt")
    fun observeSessionNotes(sessionClientId: String): Flow<List<StepAnnotationEntity>>

    @Query("SELECT * FROM step_annotations WHERE sessionClientId = :sessionClientId AND stepClientId = '' ORDER BY `order`, createdAt")
    suspend fun sessionNotes(sessionClientId: String): List<StepAnnotationEntity>

    @Upsert
    suspend fun upsert(entity: StepAnnotationEntity)

    @Query("UPDATE step_annotations SET transcription = :transcription, transcriptionLanguage = :language, translation = :translation WHERE clientId = :clientId")
    suspend fun setTranscription(clientId: String, transcription: String?, language: String?, translation: String?)

    @Query("UPDATE step_annotations SET serverId = :serverId, pendingFileName = NULL WHERE clientId = :clientId")
    suspend fun markUploaded(clientId: String, serverId: Long)

    @Query("DELETE FROM step_annotations WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
