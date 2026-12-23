package info.proteo.cupcakelims.transcription.queue

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

enum class TranscriptionJobState { QUEUED, RUNNING }

@Entity(tableName = "transcription_jobs")
data class TranscriptionJobEntity(
    @PrimaryKey val annotationClientId: String,
    val audioFileName: String,
    val languageCode: String,
    val engineKind: String,
    val vocabularyJson: String,
    val spokenFormsJson: String,
    val translateToEnglish: Boolean,
    val clipDurationSeconds: Double,
    val state: String = TranscriptionJobState.QUEUED.name,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface TranscriptionJobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: TranscriptionJobEntity)

    @Query("SELECT * FROM transcription_jobs ORDER BY createdAt, annotationClientId")
    fun observeAll(): Flow<List<TranscriptionJobEntity>>

    @Query("SELECT * FROM transcription_jobs ORDER BY createdAt, annotationClientId")
    suspend fun all(): List<TranscriptionJobEntity>

    @Query("SELECT * FROM transcription_jobs ORDER BY createdAt, annotationClientId LIMIT 1")
    suspend fun next(): TranscriptionJobEntity?

    @Query("SELECT * FROM transcription_jobs WHERE annotationClientId = :annotationClientId")
    suspend fun get(annotationClientId: String): TranscriptionJobEntity?

    @Query("UPDATE transcription_jobs SET state = 'QUEUED' WHERE state = 'RUNNING'")
    suspend fun requeueRunning()

    @Query("DELETE FROM transcription_jobs WHERE annotationClientId = :annotationClientId")
    suspend fun delete(annotationClientId: String)

    @Query("SELECT COUNT(*) FROM transcription_jobs")
    suspend fun count(): Int
}
