package info.proteo.cupcakelims.downloads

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
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import info.proteo.cupcakelims.R
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val queue: DownloadQueue,
    private val downloader: RangeDownloader,
    private val installers: DownloadInstallers
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_DOWNLOAD) ?: return Result.failure()
        val request = queue.request(key) ?: return Result.failure()
        val partial = queue.partialFile(key)
        setProgress(workDataOf(PROGRESS_WAITING to true))
        return queue.withSlot {
            runCatching { setForeground(foregroundInfo(request, null)) }
            try {
                var lastReport = 0L
                downloader.fetch(request.url, partial, request.expectedBytes) { received, total ->
                    val now = System.currentTimeMillis()
                    if (now - lastReport >= REPORT_INTERVAL_MS || received == total) {
                        lastReport = now
                        setProgressAsync(workDataOf(PROGRESS_RECEIVED to received, PROGRESS_TOTAL to total))
                        val fraction = if (total > 0) (received * 100 / total).toInt() else null
                        runCatching { notificationManager().notify(notificationId(key), notification(request, fraction)) }
                    }
                }
                RangeDownloader.verify(partial, request.sha256)
                installers.install(request, partial)
                partial.delete()
                queue.forget(key)
                Result.success()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (DownloadRetryPolicy.shouldRetry(runAttemptCount, error)) {
                    Result.retry()
                } else {
                    partial.delete()
                    Result.failure(workDataOf(OUTPUT_ERROR to (error.message ?: error.javaClass.simpleName)))
                }
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val key = inputData.getString(KEY_DOWNLOAD).orEmpty()
        val request = queue.request(key) ?: DownloadRequest(key, DownloadKind.WHISPER_MODEL, "Download", "", "")
        return foregroundInfo(request, null)
    }

    private fun notificationManager(): NotificationManager {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        return manager
    }

    private fun notification(request: DownloadRequest, percent: Int?) =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Downloading ${request.label}")
            .setContentText(percent?.let { "$it%" } ?: "Starting…")
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()

    private fun foregroundInfo(request: DownloadRequest, percent: Int?): ForegroundInfo {
        notificationManager()
        val notification = notification(request, percent)
        val id = notificationId(request.key)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    companion object {
        const val KEY_DOWNLOAD = "downloadKey"
        const val PROGRESS_RECEIVED = "received"
        const val PROGRESS_TOTAL = "total"
        const val PROGRESS_WAITING = "waiting"
        const val OUTPUT_ERROR = "error"
        private const val CHANNEL_ID = "cupcake_downloads"
        private const val REPORT_INTERVAL_MS = 500L

        fun notificationId(key: String) = 5000 + abs(key.hashCode() % 1000)
    }
}
