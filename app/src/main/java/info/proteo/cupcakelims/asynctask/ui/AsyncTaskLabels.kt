package info.proteo.cupcakelims.asynctask.ui

import info.proteo.cupcakelims.asynctask.data.AsyncTaskDto
import info.proteo.cupcakelims.core.network.AsyncTaskEvent

internal val ASYNC_TASK_STATUS_FILTERS = listOf("All", "QUEUED", "STARTED", "SUCCESS", "FAILURE", "CANCELLED")

internal fun taskTypeLabel(task: AsyncTaskDto): String {
    val display = task.taskTypeDisplay?.trim()
    if (!display.isNullOrEmpty()) return display
    return task.taskType.split('_')
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }
        .ifEmpty { "Task" }
}

internal fun isValidationTask(task: AsyncTaskDto): Boolean = task.taskType == "VALIDATE_TABLE"

internal fun statusLabel(task: AsyncTaskDto): String {
    val display = task.statusDisplay?.trim()
    if (!display.isNullOrEmpty()) return display
    return task.status.lowercase().replaceFirstChar { it.uppercase() }
}

internal fun progressFraction(task: AsyncTaskDto): Float =
    (task.progressPercentage / 100.0).coerceIn(0.0, 1.0).toFloat()

internal fun durationLabel(seconds: Double?): String? {
    if (seconds == null || seconds < 0) return null
    if (seconds < 1) return "under 1s"
    val total = seconds.toLong()
    val minutes = total / 60
    val remaining = total % 60
    return if (minutes > 0) "${minutes}m ${remaining}s" else "${remaining}s"
}

internal fun mergeAsyncTaskEvent(existing: AsyncTaskDto, event: AsyncTaskEvent): AsyncTaskDto {
    val taskType = event.taskType ?: existing.taskType
    return existing.copy(
        taskType = taskType,
        taskTypeDisplay = existing.taskTypeDisplay.takeIf { taskType == existing.taskType },
        status = event.status,
        statusDisplay = existing.statusDisplay.takeIf { event.status == existing.status },
        progressPercentage = event.progressPercentage ?: existing.progressPercentage,
        progressDescription = event.progressDescription ?: existing.progressDescription,
        errorMessage = event.errorMessage ?: existing.errorMessage
    )
}

internal fun applyAsyncTaskEvent(tasks: List<AsyncTaskDto>, event: AsyncTaskEvent): List<AsyncTaskDto> {
    val index = tasks.indexOfFirst { it.id == event.taskId }
    if (index < 0) return tasks
    return tasks.toMutableList().also { it[index] = mergeAsyncTaskEvent(it[index], event) }
}
