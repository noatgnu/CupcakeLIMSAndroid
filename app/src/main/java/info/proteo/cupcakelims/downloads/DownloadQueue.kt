package info.proteo.cupcakelims.downloads

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class DownloadWorkSnapshot(
    val key: String,
    val state: WorkInfo.State,
    val receivedBytes: Long,
    val totalBytes: Long,
    val error: String?,
    val waitingForSlot: Boolean = false
)

@Singleton
class DownloadQueue @Inject constructor(@ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val slots = Semaphore(MAX_CONCURRENT)
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    fun enqueue(request: DownloadRequest) {
        val stored = request(request.key)
        val merged = if (stored != null) request.copy(wifiOnly = stored.wifiOnly, paused = false) else request
        save(merged)
        schedule(merged, ExistingWorkPolicy.KEEP)
    }

    fun retry(key: String) {
        val request = request(key)?.copy(paused = false) ?: return
        save(request)
        schedule(request, ExistingWorkPolicy.REPLACE)
    }

    fun pause(key: String) {
        val request = request(key)?.copy(paused = true) ?: return
        save(request)
        workManager.cancelUniqueWork(workName(key))
    }

    fun resume(key: String) = retry(key)

    fun setWifiOnly(key: String, wifiOnly: Boolean) {
        val request = request(key)?.copy(wifiOnly = wifiOnly) ?: return
        save(request)
        if (!request.paused) schedule(request, ExistingWorkPolicy.REPLACE)
    }

    fun cancel(key: String) {
        workManager.cancelUniqueWork(workName(key))
        partialFile(key).delete()
        forget(key)
    }

    fun observe(): Flow<List<DeviceDownload>> =
        flow {
            var manager: WorkManager? = null
            while (manager == null) {
                manager = try {
                    WorkManager.getInstance(context)
                } catch (notReady: IllegalStateException) {
                    delay(WORK_MANAGER_RETRY_MS)
                    null
                }
            }
            emitAll(manager.getWorkInfosByTagFlow(TAG))
        }.map { infos ->
            mergeDownloads(infos.mapNotNull(::snapshotOf), ::request, pausedRequests()).map { download ->
                if (download.state == DeviceDownloadState.PAUSED) {
                    download.copy(receivedBytes = partialFile(download.key).length())
                } else {
                    download
                }
            }
        }

    private fun pausedRequests(): List<DownloadRequest> =
        preferences.all.keys.mapNotNull { request(it) }.filter { it.paused }

    suspend fun activeKeys(): Set<String> =
        observe().first().filter { it.isActive }.map { it.key }.toSet()

    fun request(key: String): DownloadRequest? =
        preferences.getString(key, null)?.let { runCatching { json.decodeFromString<DownloadRequest>(it) }.getOrNull() }

    fun forget(key: String) {
        preferences.edit().remove(key).apply()
    }

    fun partialFile(key: String): File =
        File(File(context.filesDir, PARTIAL_DIR), key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".part")

    suspend fun <T> withSlot(block: suspend () -> T): T = slots.withPermit { block() }

    private fun save(request: DownloadRequest) {
        preferences.edit().putString(request.key, json.encodeToString(DownloadRequest.serializer(), request)).apply()
    }

    private fun schedule(request: DownloadRequest, policy: ExistingWorkPolicy) {
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD to request.key))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (request.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(KEY_TAG_PREFIX + request.key)
            .build()
        workManager.enqueueUniqueWork(workName(request.key), policy, work)
    }

    private fun snapshotOf(info: WorkInfo): DownloadWorkSnapshot? {
        val key = info.tags.firstOrNull { it.startsWith(KEY_TAG_PREFIX) }?.removePrefix(KEY_TAG_PREFIX) ?: return null
        return DownloadWorkSnapshot(
            key = key,
            state = info.state,
            receivedBytes = info.progress.getLong(DownloadWorker.PROGRESS_RECEIVED, 0),
            totalBytes = info.progress.getLong(DownloadWorker.PROGRESS_TOTAL, 0),
            error = info.outputData.getString(DownloadWorker.OUTPUT_ERROR),
            waitingForSlot = info.progress.getBoolean(DownloadWorker.PROGRESS_WAITING, false)
        )
    }

    companion object {
        const val TAG = "device-download"
        const val MAX_CONCURRENT = 2
        private const val KEY_TAG_PREFIX = "device-download-key:"
        private const val PREFERENCES = "device_downloads"
        private const val PARTIAL_DIR = "downloads"
        private const val WORK_MANAGER_RETRY_MS = 100L

        fun workName(key: String) = "device-download-$key"

        fun mergeDownloads(
            snapshots: List<DownloadWorkSnapshot>,
            requestFor: (String) -> DownloadRequest?,
            paused: List<DownloadRequest> = emptyList()
        ): List<DeviceDownload> {
            val fromWork = snapshots.groupBy { it.key }.mapNotNull { (key, items) ->
                val latest = items.firstOrNull { !it.state.isFinished } ?: items.last()
                val request = requestFor(key) ?: return@mapNotNull null
                if (request.paused && latest.state.isFinished) {
                    return@mapNotNull DeviceDownload(request, DeviceDownloadState.PAUSED, latest.receivedBytes, latest.totalBytes.takeIf { it > 0 } ?: request.expectedBytes, null)
                }
                val state = when (latest.state) {
                    WorkInfo.State.RUNNING ->
                        if (latest.waitingForSlot) DeviceDownloadState.QUEUED else DeviceDownloadState.RUNNING
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DeviceDownloadState.QUEUED
                    WorkInfo.State.FAILED -> DeviceDownloadState.FAILED
                    WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> return@mapNotNull null
                }
                DeviceDownload(
                    request = request,
                    state = state,
                    receivedBytes = latest.receivedBytes,
                    totalBytes = latest.totalBytes.takeIf { it > 0 } ?: request.expectedBytes,
                    error = latest.error
                )
            }
            val missingPaused = paused.filter { request -> fromWork.none { it.key == request.key } }
                .map { DeviceDownload(it, DeviceDownloadState.PAUSED, 0, it.expectedBytes, null) }
            return (fromWork + missingPaused).sortedBy { it.request.label }
        }
    }
}
