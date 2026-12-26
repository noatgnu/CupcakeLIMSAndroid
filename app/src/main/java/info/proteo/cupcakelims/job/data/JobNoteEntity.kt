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
    tableName = "job_notes",
    foreignKeys = [
        ForeignKey(
            entity = JobEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["jobClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("jobClientId"), Index("serverId"), Index("annotationServerId")]
)
data class JobNoteEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val annotationServerId: Long? = null,
    val jobClientId: String,
    val annotationText: String = "",
    val annotationType: String = "text",
    val role: String = "user",
    val order: Int = 0,
    val authorUsername: String? = null,
    val transcription: String? = null,
    val transcriptionLanguage: String? = null,
    val translation: String? = null,
    val transcribed: Boolean = false,
    val pendingFileName: String? = null,
    val fileUrl: String? = null,
    val scratched: Boolean = false,
    val canEdit: Boolean = true,
    val canDelete: Boolean = true,
    val createdAt: Long
)

@Dao
interface JobNoteDao {
    @Query("SELECT * FROM job_notes WHERE jobClientId = :jobClientId ORDER BY `order`, createdAt")
    fun observeForJob(jobClientId: String): Flow<List<JobNoteEntity>>

    @Query("SELECT * FROM job_notes WHERE jobClientId = :jobClientId ORDER BY `order`, createdAt")
    suspend fun forJob(jobClientId: String): List<JobNoteEntity>

    @Query("SELECT * FROM job_notes")
    suspend fun all(): List<JobNoteEntity>

    @Query("SELECT * FROM job_notes WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): JobNoteEntity?

    @Query("SELECT * FROM job_notes WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): JobNoteEntity?

    @Query("SELECT * FROM job_notes WHERE annotationServerId = :annotationServerId LIMIT 1")
    suspend fun getByAnnotationServerId(annotationServerId: Long): JobNoteEntity?

    @Upsert
    suspend fun upsert(entity: JobNoteEntity)

    @Query("UPDATE job_notes SET transcription = :transcription, transcriptionLanguage = :language, translation = :translation, transcribed = :transcribed WHERE clientId = :clientId")
    suspend fun setTranscription(clientId: String, transcription: String?, language: String?, translation: String?, transcribed: Boolean)

    @Query("UPDATE job_notes SET scratched = :scratched WHERE clientId = :clientId")
    suspend fun setScratched(clientId: String, scratched: Boolean)

    @Query("UPDATE job_notes SET serverId = :serverId, pendingFileName = NULL WHERE clientId = :clientId")
    suspend fun markUploaded(clientId: String, serverId: Long)

    @Query("DELETE FROM job_notes WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
