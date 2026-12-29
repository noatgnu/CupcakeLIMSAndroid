package info.proteo.cupcakelims.asynctask.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.asynctask.data.AsyncTaskDto
import info.proteo.cupcakelims.downloads.DeviceDownload
import info.proteo.cupcakelims.metadata.ui.TableValidationDialog
import info.proteo.cupcakelims.downloads.DeviceDownloadState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AsyncTaskCenterScreen(
    onBack: () -> Unit,
    viewModel: AsyncTaskCenterViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var filterExpanded by remember { mutableStateOf(false) }
    var reportTaskId by remember { mutableStateOf<String?>(null) }
    val visible = viewModel.visibleTasks
    val deviceDownloads by viewModel.deviceDownloads.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Async Tasks (${viewModel.totalCount})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { filterExpanded = true }) {
                            Icon(Icons.Outlined.FilterList, contentDescription = "Filter by status")
                        }
                        DropdownMenu(
                            expanded = filterExpanded,
                            onDismissRequest = { filterExpanded = false }
                        ) {
                            ASYNC_TASK_STATUS_FILTERS.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        viewModel.onStatusFilterChange(option)
                                        filterExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = viewModel::cleanupCompleted) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear completed tasks")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (viewModel.statusFilter != "All") {
                Text(
                    "Showing ${viewModel.statusFilter}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            if (visible.isEmpty() && deviceDownloads.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (viewModel.isLoading) {
                        CircularProgressIndicator()
                    } else {
                        Text(
                            "No tasks found.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (deviceDownloads.isNotEmpty()) {
                        item(key = "deviceDownloadsHeader") { SectionHeader("On this device") }
                        items(deviceDownloads, key = { "download_${it.key}" }) { download ->
                            DeviceDownloadRow(
                                download = download,
                                onPause = { viewModel.pauseDownload(download) },
                                onResume = { viewModel.resumeDownload(download) },
                                onRetry = { viewModel.retryDownload(download) },
                                onCancel = { viewModel.cancelDownload(download) },
                                onWifiOnlyChange = { viewModel.setDownloadWifiOnly(download, it) }
                            )
                            HorizontalDivider()
                        }
                        if (visible.isNotEmpty()) {
                            item(key = "serverTasksHeader") { SectionHeader("On the server") }
                        }
                    }
                    items(visible, key = { it.id }) { task ->
                        AsyncTaskRow(
                            task = task,
                            isDownloading = viewModel.downloadingTaskId == task.id,
                            downloadEnabled = viewModel.downloadingTaskId == null,
                            onCancelOrDelete = { viewModel.cancelOrDelete(task) },
                            onDownload = { viewModel.download(task) },
                            onViewReport = { reportTaskId = task.id }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    reportTaskId?.let { taskId ->
        TableValidationDialog(tableId = null, taskId = taskId, onDismiss = { reportTaskId = null })
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Something went wrong") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) { Text("OK") }
            }
        )
    }

    viewModel.downloadedFile?.let { file ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDownloadedFile,
            title = { Text("Download complete") },
            text = { Text(file.name) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "*/*"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, "Share ${'$'}{file.name}"))
                        viewModel.dismissDownloadedFile()
                    }
                ) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDownloadedFile) { Text("Done") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { heading() }
    )
}

@Composable
private fun DeviceDownloadRow(
    download: DeviceDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit
) {
    val status = when (download.state) {
        DeviceDownloadState.RUNNING -> download.fraction?.let { "Downloading, ${(it * 100).toInt()}%" } ?: "Downloading"
        DeviceDownloadState.QUEUED -> if (download.request.wifiOnly) "Waiting for Wi-Fi or a free slot" else "Waiting"
        DeviceDownloadState.PAUSED -> "Paused"
        DeviceDownloadState.FAILED -> "Failed"
    }
    ListItem(
        headlineContent = { Text(download.request.label, style = MaterialTheme.typography.titleSmall) },
        supportingContent = {
            Column {
                Text(status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("deviceDownloadStatus_${download.key}"))
                if (download.state == DeviceDownloadState.RUNNING || download.state == DeviceDownloadState.PAUSED) {
                    val fraction = download.fraction
                    if (fraction != null) {
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    }
                }
                download.error?.takeIf { download.state == DeviceDownloadState.FAILED }?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                if (download.state != DeviceDownloadState.FAILED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Only on Wi-Fi", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = download.request.wifiOnly,
                            onCheckedChange = onWifiOnlyChange,
                            modifier = Modifier.testTag("deviceDownloadWifiOnly_${download.key}")
                        )
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (download.state) {
                    DeviceDownloadState.RUNNING, DeviceDownloadState.QUEUED ->
                        IconButton(onClick = onPause, modifier = Modifier.testTag("pauseDeviceDownload_${download.key}")) {
                            Icon(Icons.Outlined.Pause, contentDescription = "Pause download")
                        }
                    DeviceDownloadState.PAUSED ->
                        IconButton(onClick = onResume, modifier = Modifier.testTag("resumeDeviceDownload_${download.key}")) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume download")
                        }
                    DeviceDownloadState.FAILED ->
                        IconButton(onClick = onRetry, modifier = Modifier.testTag("retryDeviceDownload_${download.key}")) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Retry download")
                        }
                }
                IconButton(onClick = onCancel, modifier = Modifier.testTag("cancelDeviceDownload_${download.key}")) {
                    Icon(Icons.Outlined.Cancel, contentDescription = "Cancel download")
                }
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("deviceDownloadRow_${download.key}")
    )
}

@Composable
private fun AsyncTaskRow(
    task: AsyncTaskDto,
    isDownloading: Boolean,
    downloadEnabled: Boolean,
    onCancelOrDelete: () -> Unit,
    onDownload: () -> Unit,
    onViewReport: () -> Unit
) {
    val isValidation = isValidationTask(task)
    val taskActions = buildList {
        if (isValidation && task.status == "SUCCESS") {
            add(CustomAccessibilityAction("View report") { onViewReport(); true })
        } else if (task.status == "SUCCESS" && !isDownloading && downloadEnabled) {
            add(CustomAccessibilityAction("Download result") { onDownload(); true })
        }
        add(CustomAccessibilityAction(if (task.isTerminal) "Delete task" else "Cancel task") {
            onCancelOrDelete()
            true
        })
    }
    ListItem(
        headlineContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    taskTypeLabel(task),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f, fill = false)
                )
                StatusBadge(task)
            }
        },
        supportingContent = {
            Column {
                task.metadataTableName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                if (!task.isTerminal) {
                    LinearProgressIndicator(
                        progress = { progressFraction(task) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                    task.progressDescription?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (task.status == "FAILURE") {
                    task.errorMessage?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                durationLabel(task.duration)?.let {
                    Text(
                        "Took $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isValidation && task.status == "SUCCESS") {
                    IconButton(onClick = onViewReport, modifier = Modifier.testTag("viewValidationReport_${task.id}")) {
                        Icon(Icons.Outlined.FactCheck, contentDescription = "View report")
                    }
                } else if (task.status == "SUCCESS") {
                    if (isDownloading) {
                        CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                    } else {
                        IconButton(onClick = onDownload, enabled = downloadEnabled) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download result")
                        }
                    }
                }
                IconButton(onClick = onCancelOrDelete) {
                    Icon(
                        if (task.isTerminal) Icons.Outlined.Delete else Icons.Outlined.Cancel,
                        contentDescription = if (task.isTerminal) "Delete task" else "Cancel task"
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .semantics { customActions = taskActions }
            .testTag("asyncTaskRow_${task.id}")
    )
}

@Composable
private fun StatusBadge(task: AsyncTaskDto) {
    val tint = statusColor(task.status)
    Surface(
        color = tint.copy(alpha = 0.15f),
        shape = RoundedCornerShape(50),
        modifier = Modifier.padding(start = 8.dp)
    ) {
        Text(
            statusLabel(task),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun statusColor(status: String): Color = when (status) {
    "SUCCESS" -> MaterialTheme.colorScheme.primary
    "FAILURE" -> MaterialTheme.colorScheme.error
    "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.tertiary
}
