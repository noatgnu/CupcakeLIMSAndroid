package info.proteo.cupcakelims.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import kotlinx.coroutines.flow.Flow

enum class RecordAuthorKind(val raw: String) {
    StepAnnotation("step_annotation"),
    SessionAnnotation("session_annotation"),
    StoredReagentAnnotation("stored_reagent_annotation"),
    ReagentAction("reagent_action"),
    TimeKeeper("time_keeper"),
    InstrumentUsage("instrument_usage"),
    Session("session"),
    Protocol("protocol")
}

@Entity(tableName = "record_authors", primaryKeys = ["kind", "recordServerId"])
data class RecordAuthorEntity(
    val kind: String,
    val recordServerId: Long,
    val authorServerId: Long?,
    val authorUsername: String?
) {
    val displayName: String?
        get() = authorUsername?.takeIf { it.isNotBlank() } ?: authorServerId?.let { "user #$it" }
}

@Dao
interface RecordAuthorDao {
    @Upsert
    suspend fun upsert(author: RecordAuthorEntity)

    @Query("SELECT * FROM record_authors WHERE kind = :kind AND recordServerId = :recordServerId")
    suspend fun get(kind: String, recordServerId: Long): RecordAuthorEntity?

    @Query("SELECT * FROM record_authors WHERE kind = :kind")
    suspend fun allOfKind(kind: String): List<RecordAuthorEntity>

    @Query("SELECT * FROM record_authors WHERE kind = :kind")
    fun observeKind(kind: String): Flow<List<RecordAuthorEntity>>
}

suspend fun RecordAuthorDao.record(kind: RecordAuthorKind, recordServerId: Long?, authorServerId: Long?, authorUsername: String?) {
    if (recordServerId == null || (authorServerId == null && authorUsername.isNullOrBlank())) return
    upsert(RecordAuthorEntity(kind.raw, recordServerId, authorServerId, authorUsername?.takeIf { it.isNotBlank() }))
}

suspend fun RecordAuthorDao.authorsByServerId(kind: RecordAuthorKind): Map<Long, RecordAuthorEntity> =
    allOfKind(kind.raw).associateBy { it.recordServerId }

val StepAnnotationEntity.authorKind: RecordAuthorKind
    get() = if (stepClientId.isEmpty()) RecordAuthorKind.SessionAnnotation else RecordAuthorKind.StepAnnotation
