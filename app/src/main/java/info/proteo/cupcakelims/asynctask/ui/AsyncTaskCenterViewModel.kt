package info.proteo.cupcakelims.asynctask.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.asynctask.data.AsyncTaskDto
import info.proteo.cupcakelims.asynctask.data.AsyncTaskRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AsyncTaskEvent
import info.proteo.cupcakelims.core.network.NotificationSocket
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.downloads.DeviceDownload
import info.proteo.cupcakelims.downloads.DownloadQueue
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class AsyncTaskCenterViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val instanceRepository: InstanceRepository,
    private val asyncTaskRepository: AsyncTaskRepository,
    private val notificationSocket: NotificationSocket,
    private val downloadQueue: DownloadQueue
) : ViewModel() {

    val deviceDownloads: StateFlow<List<DeviceDownload>> = downloadQueue.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun pauseDownload(download: DeviceDownload) = downloadQueue.pause(download.key)

    fun resumeDownload(download: DeviceDownload) = downloadQueue.resume(download.key)

    fun retryDownload(download: DeviceDownload) = downloadQueue.retry(download.key)

    fun cancelDownload(download: DeviceDownload) = downloadQueue.cancel(download.key)

    fun setDownloadWifiOnly(download: DeviceDownload, wifiOnly: Boolean) =
        downloadQueue.setWifiOnly(download.key, wifiOnly)

    var tasks by mutableStateOf<List<AsyncTaskDto>>(emptyList())
        private set
    var totalCount by mutableStateOf(0)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var statusFilter by mutableStateOf("All")
        private set
    var downloadingTaskId by mutableStateOf<String?>(null)
        private set
    var downloadedFile by mutableStateOf<File?>(null)
        private set

    val visibleTasks: List<AsyncTaskDto>
        get() = if (statusFilter == "All") tasks else tasks.filter { it.status == statusFilter }

    init {
        reload()
        observeLiveUpdates()
    }

    private suspend fun currentInstanceId(): String? =
        instanceRepository.activeContext.first().instanceIdOrNull()

    fun onStatusFilterChange(value: String) {
        statusFilter = value
    }

    fun dismissError() {
        errorMessage = null
    }

    fun dismissDownloadedFile() {
        downloadedFile = null
    }

    fun reload() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val result = asyncTaskRepository.listTasks(currentInstanceId())
            isLoading = false
            result.fold(
                onSuccess = { page ->
                    tasks = page.tasks
                    totalCount = page.count
                },
                onFailure = { error ->
                    tasks = emptyList()
                    totalCount = 0
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    private fun observeLiveUpdates() {
        viewModelScope.launch {
            val instanceId = currentInstanceId() ?: return@launch
            notificationSocket.asyncTaskEvents(instanceId).collect { event -> applyEvent(event) }
        }
    }

    internal fun applyEvent(event: AsyncTaskEvent) {
        tasks = applyAsyncTaskEvent(tasks, event)
    }

    fun cancelOrDelete(task: AsyncTaskDto) {
        viewModelScope.launch {
            val result = asyncTaskRepository.cancelOrDelete(currentInstanceId(), task.id)
            result.fold(
                onSuccess = { reload() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun cleanupCompleted() {
        viewModelScope.launch {
            val result = asyncTaskRepository.cleanupCompleted(currentInstanceId())
            result.fold(
                onSuccess = { reload() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun download(task: AsyncTaskDto) {
        if (downloadingTaskId != null) return
        viewModelScope.launch {
            downloadingTaskId = task.id
            val targetDir = File(appContext.cacheDir, "task-results")
            val result = asyncTaskRepository.downloadResult(currentInstanceId(), task.id, targetDir)
            downloadingTaskId = null
            result.fold(
                onSuccess = { file -> downloadedFile = file },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

}
