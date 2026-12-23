package info.proteo.cupcakelims.transcription.queue

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.TranscriptionSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class TranscriptionJobRequest(
    val snapshot: TranscriptionSnapshot,
    val translateToEnglish: Boolean,
    val clipDurationSeconds: Double
)

@Singleton
class TranscriptionQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private fun dao(instanceId: String?) = databaseProvider.databaseFor(instanceId).transcriptionJobDao()

    private fun directory(instanceId: String?): File =
        File(context.filesDir, "transcription_queue/${storageKey(instanceId)}").apply { mkdirs() }

    fun audioFile(instanceId: String?, job: TranscriptionJobEntity): File = File(directory(instanceId), job.audioFileName)

    suspend fun enqueue(
        instanceId: String?,
        annotationClientId: String,
        audio: File,
        request: TranscriptionJobRequest
    ) = withContext(Dispatchers.IO) {
        val fileName = "$annotationClientId.${audio.extension.ifBlank { "m4a" }}"
        audio.copyTo(File(directory(instanceId), fileName), overwrite = true)
        dao(instanceId).upsert(jobFor(annotationClientId, fileName, request))
        schedule(instanceId)
    }

    fun observe(instanceId: String?): Flow<List<TranscriptionJobEntity>> =
        flow { emitAll(dao(instanceId).observeAll()) }.flowOn(Dispatchers.IO)

    suspend fun hasPendingJob(instanceId: String?, annotationClientId: String): Boolean =
        dao(instanceId).get(annotationClientId) != null

    suspend fun next(instanceId: String?): TranscriptionJobEntity? = dao(instanceId).next()

    suspend fun requeueInterrupted(instanceId: String?) = dao(instanceId).requeueRunning()

    suspend fun markRunning(instanceId: String?, job: TranscriptionJobEntity) =
        dao(instanceId).upsert(job.copy(state = TranscriptionJobState.RUNNING.name, attempts = job.attempts + 1))

    suspend fun markRetry(instanceId: String?, job: TranscriptionJobEntity, error: String?) =
        dao(instanceId).upsert(job.copy(state = TranscriptionJobState.QUEUED.name, lastError = error, createdAt = System.currentTimeMillis()))

    suspend fun pendingCount(instanceId: String?): Int = dao(instanceId).count()

    suspend fun remove(instanceId: String?, annotationClientId: String): Boolean = withContext(Dispatchers.IO) {
        val job = dao(instanceId).get(annotationClientId) ?: return@withContext false
        dao(instanceId).delete(annotationClientId)
        audioFile(instanceId, job).delete()
        true
    }

    fun schedule(instanceId: String?, delaySeconds: Long = 0) {
        val builder = OneTimeWorkRequestBuilder<TranscriptionQueueWorker>()
            .setInputData(workDataOf(TranscriptionQueueWorker.KEY_INSTANCE_ID to instanceId))
        val request = if (delaySeconds > 0) {
            builder.setInitialDelay(delaySeconds, TimeUnit.SECONDS).build()
        } else {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
        }
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(instanceId), ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    companion object {
        private val vocabularySerializer = ListSerializer(String.serializer())
        private val spokenFormsSerializer = MapSerializer(String.serializer(), String.serializer())

        fun jobFor(annotationClientId: String, audioFileName: String, request: TranscriptionJobRequest) = TranscriptionJobEntity(
            annotationClientId = annotationClientId,
            audioFileName = audioFileName,
            languageCode = request.snapshot.languageCode,
            engineKind = request.snapshot.engineKind.name,
            vocabularyJson = Json.encodeToString(vocabularySerializer, request.snapshot.vocabulary),
            spokenFormsJson = Json.encodeToString(spokenFormsSerializer, request.snapshot.spokenForms),
            translateToEnglish = request.translateToEnglish,
            clipDurationSeconds = request.clipDurationSeconds
        )

        fun snapshotOf(job: TranscriptionJobEntity): TranscriptionSnapshot = TranscriptionSnapshot(
            engineKind = runCatching { TranscriptionEngineKind.valueOf(job.engineKind) }.getOrDefault(TranscriptionEngineKind.WHISPER),
            languageCode = job.languageCode,
            vocabulary = runCatching { Json.decodeFromString(vocabularySerializer, job.vocabularyJson) }.getOrDefault(emptyList()),
            spokenForms = runCatching { Json.decodeFromString(spokenFormsSerializer, job.spokenFormsJson) }.getOrDefault(emptyMap())
        )

        fun workName(instanceId: String?): String = "transcription-queue-${storageKey(instanceId)}"

        private fun storageKey(instanceId: String?): String =
            (instanceId ?: "standalone").replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}
