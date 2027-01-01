package info.proteo.cupcakelims.transcription.queue

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import info.proteo.cupcakelims.R
import info.proteo.cupcakelims.job.data.JobNotesRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.TranscriptionOutcome
import kotlinx.coroutines.CancellationException

@HiltWorker
class TranscriptionQueueWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val queue: TranscriptionQueue,
    private val coordinator: TranscriptionCoordinator,
    private val translator: Translator,
    private val sessionRepository: SessionRepository,
    private val jobNotesRepository: JobNotesRepository
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val instanceId = inputData.getString(KEY_INSTANCE_ID)
        queue.requeueInterrupted(instanceId)
        val processor = TranscriptionQueueProcessor(
            queue = TranscriptionQueueStore.from(queue),
            transcribe = { job -> coordinator.transcribe(queue.audioFile(instanceId, job), TranscriptionQueue.snapshotOf(job), job.clipDurationSeconds) },
            translate = { text, language ->
                if (translator.isAvailable) translator.translateToEnglish(text, language).getOrNull() else null
            },
            translateRecording = { job, language ->
                if (translator.isAvailable) {
                    null
                } else {
                    coordinator.translateRecordingToEnglish(queue.audioFile(instanceId, job), language, job.clipDurationSeconds)
                }
            },
            applyTranscript = { clientId, transcript, language, translation ->
                if (jobNotesRepository.contains(instanceId, clientId)) {
                    jobNotesRepository.updateTranscription(instanceId, clientId, transcript, language, translation).isSuccess
                } else {
                    sessionRepository.updateTranscription(instanceId, clientId, transcript, language, translation).isSuccess
                }
            },
            requestServerTranscription = { clientId ->
                if (jobNotesRepository.contains(instanceId, clientId)) {
                    jobNotesRepository.requestServerTranscription(instanceId, clientId)
                } else {
                    sessionRepository.requestServerTranscription(instanceId, clientId)
                }
            },
            onProgress = { remaining -> runCatching { setForeground(foregroundInfo(remaining)) } }
        )
        val waiting = coordinator.withEnginesWarm { processor.drain(instanceId) }
        if (waiting) queue.schedule(instanceId, delaySeconds = MODEL_WAIT_SECONDS)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(queue.pendingCount(inputData.getString(KEY_INSTANCE_ID)))

    private fun foregroundInfo(remaining: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Transcription", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val title = if (remaining == 1) "Transcribing 1 note" else "Transcribing $remaining notes"
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText("Your recordings are being transcribed on this device.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
        return when {
            Build.VERSION.SDK_INT >= 35 ->
                ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_INSTANCE_ID = "instanceId"
        private const val MODEL_WAIT_SECONDS = 30L
        private const val CHANNEL_ID = "cupcake_transcription_queue"
        private const val NOTIFICATION_ID = 4107
    }
}

interface TranscriptionQueueStore {
    suspend fun next(instanceId: String?): TranscriptionJobEntity?
    suspend fun markRunning(instanceId: String?, job: TranscriptionJobEntity)
    suspend fun markRetry(instanceId: String?, job: TranscriptionJobEntity, error: String?)
    suspend fun isPending(instanceId: String?, annotationClientId: String): Boolean
    suspend fun remove(instanceId: String?, annotationClientId: String)
    suspend fun pendingCount(instanceId: String?): Int

    companion object {
        fun from(queue: TranscriptionQueue): TranscriptionQueueStore = object : TranscriptionQueueStore {
            override suspend fun next(instanceId: String?) = queue.next(instanceId)
            override suspend fun markRunning(instanceId: String?, job: TranscriptionJobEntity) = queue.markRunning(instanceId, job)
            override suspend fun markRetry(instanceId: String?, job: TranscriptionJobEntity, error: String?) =
                queue.markRetry(instanceId, job, error)
            override suspend fun isPending(instanceId: String?, annotationClientId: String) =
                queue.hasPendingJob(instanceId, annotationClientId)
            override suspend fun remove(instanceId: String?, annotationClientId: String) {
                queue.remove(instanceId, annotationClientId)
            }
            override suspend fun pendingCount(instanceId: String?) = queue.pendingCount(instanceId)
        }
    }
}

class TranscriptionQueueProcessor(
    private val queue: TranscriptionQueueStore,
    private val transcribe: suspend (TranscriptionJobEntity) -> TranscriptionOutcome,
    private val translate: suspend (String, String) -> String?,
    private val translateRecording: suspend (TranscriptionJobEntity, String) -> String? = { _, _ -> null },
    private val applyTranscript: suspend (String, String, String, String?) -> Boolean,
    private val requestServerTranscription: suspend (String) -> Unit,
    private val onProgress: suspend (Int) -> Unit = {}
) {
    suspend fun drain(instanceId: String?): Boolean {
        while (true) {
            val job = queue.next(instanceId) ?: return false
            if (job.attempts >= MAX_ATTEMPTS) {
                fallBackToServer(instanceId, job)
                continue
            }
            onProgress(queue.pendingCount(instanceId))
            queue.markRunning(instanceId, job)
            if (process(instanceId, job) == Step.WAITING_FOR_MODEL) return true
        }
    }

    private enum class Step { DONE, WAITING_FOR_MODEL }

    private suspend fun process(instanceId: String?, job: TranscriptionJobEntity): Step {
        val outcome = try {
            transcribe(job)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (job.attempts + 1 >= MAX_ATTEMPTS) {
                fallBackToServer(instanceId, job)
            } else {
                queue.markRetry(instanceId, job.copy(attempts = job.attempts + 1), error.message)
            }
            return Step.DONE
        }
        if (!queue.isPending(instanceId, job.annotationClientId)) return Step.DONE
        when (outcome) {
            TranscriptionOutcome.WaitingForModel -> {
                queue.markRetry(instanceId, job, WAITING_FOR_MODEL)
                return Step.WAITING_FOR_MODEL
            }
            is TranscriptionOutcome.DeferredToServer -> fallBackToServer(instanceId, job)
            is TranscriptionOutcome.OnDevice -> {
                val translation = if (job.translateToEnglish && !outcome.languageCode.startsWith("en")) {
                    translate(outcome.plainText, outcome.languageCode)
                        ?.let { WebVTTFormatter.formatSingleCue(it, job.clipDurationSeconds) }
                        ?: translateRecording(job, outcome.languageCode)
                } else {
                    null
                }
                if (!queue.isPending(instanceId, job.annotationClientId)) return Step.DONE
                applyTranscript(job.annotationClientId, outcome.webVtt, outcome.languageCode, translation)
                queue.remove(instanceId, job.annotationClientId)
            }
        }
        return Step.DONE
    }

    private suspend fun fallBackToServer(instanceId: String?, job: TranscriptionJobEntity) {
        queue.remove(instanceId, job.annotationClientId)
        requestServerTranscription(job.annotationClientId)
    }

    companion object {
        const val MAX_ATTEMPTS = 2
        const val WAITING_FOR_MODEL = "Waiting for the model to download"
    }
}
