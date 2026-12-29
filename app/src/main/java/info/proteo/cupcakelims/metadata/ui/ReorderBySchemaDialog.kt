package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.asynctask.data.AsyncTaskRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.metadata.data.MetadataToolsRepository
import info.proteo.cupcakelims.metadata.data.ReorderBySchemaResponse
import info.proteo.cupcakelims.metadata.data.ServerSchemaDto
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface ReorderTarget {
    val key: String

    data class Table(val tableId: Long) : ReorderTarget {
        override val key: String get() = "table-$tableId"
    }

    data class Template(val templateId: Long) : ReorderTarget {
        override val key: String get() = "template-$templateId"
    }
}

@HiltViewModel
class ReorderBySchemaViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: MetadataToolsRepository,
    private val asyncTaskRepository: AsyncTaskRepository
) : ViewModel() {
    var schemas by mutableStateOf<List<ServerSchemaDto>>(emptyList())
        private set
    var selected by mutableStateOf<Set<Long>>(emptySet())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isRunning by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    private var loaded = false

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    fun load() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            isLoading = true
            repository.serverSchemas(instanceId()).fold(
                onSuccess = { list ->
                    schemas = list.sortedWith(compareByDescending<ServerSchemaDto> { it.usableAlone }.thenBy { it.displayName ?: it.name })
                    selected = list.filter { it.name == TableValidationViewModel.DEFAULT_SCHEMA }.map { it.id }.toSet()
                },
                onFailure = { errorMessage = message(it) }
            )
            isLoading = false
        }
    }

    fun toggle(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun reorder(target: ReorderTarget, onDone: () -> Unit) {
        if (selected.isEmpty() || isRunning) return
        viewModelScope.launch {
            isRunning = true
            errorMessage = null
            val instanceId = instanceId()
            val ids = selected.sorted()
            val queued: Result<ReorderBySchemaResponse> = when (target) {
                is ReorderTarget.Table -> repository.reorderTableBySchema(instanceId, target.tableId, ids)
                is ReorderTarget.Template -> repository.reorderTemplateBySchema(instanceId, target.templateId, ids)
            }
            val taskId = queued.getOrElse {
                errorMessage = message(it)
                isRunning = false
                return@launch
            }.taskId
            if (taskId != null) {
                while (true) {
                    val task = asyncTaskRepository.task(instanceId, taskId).getOrElse {
                        errorMessage = message(it)
                        isRunning = false
                        return@launch
                    }
                    if (task.isTerminal) {
                        if (task.status != "SUCCESS") {
                            errorMessage = task.errorMessage ?: "Reordering failed on the server."
                            isRunning = false
                            return@launch
                        }
                        break
                    }
                    delay(1000)
                }
            }
            isRunning = false
            onDone()
        }
    }

    private fun message(error: Throwable): String = (error as? ApiError)?.userFacingMessage ?: error.message ?: "Request failed"
}

@Composable
fun ReorderBySchemaDialog(target: ReorderTarget, onReordered: () -> Unit, onDismiss: () -> Unit) {
    val viewModel = hiltViewModel<ReorderBySchemaViewModel>(key = "reorder-${target.key}")
    LaunchedEffect(target) { viewModel.load() }
    AlertDialog(
        onDismissRequest = { if (!viewModel.isRunning) onDismiss() },
        title = { Text("Reorder by Schema") },
        text = {
            Column {
                Text(
                    "Columns move into the order the chosen SDRF schemas define. Columns no schema mentions keep their order at the end.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (viewModel.isLoading || viewModel.isRunning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("reorderBySchemaProgress"))
                }
                viewModel.errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(viewModel.schemas, key = { it.id }) { schema ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Checkbox, enabled = !viewModel.isRunning) { viewModel.toggle(schema.id) }
                                .testTag("reorderSchema_${schema.name}")
                        ) {
                            Checkbox(checked = schema.id in viewModel.selected, onCheckedChange = null)
                            Text(schema.displayName ?: schema.name, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { viewModel.reorder(target) { onReordered(); onDismiss() } },
                enabled = viewModel.selected.isNotEmpty() && !viewModel.isRunning,
                modifier = Modifier.testTag("confirmReorderBySchemaButton")
            ) { Text("Reorder") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !viewModel.isRunning) { Text("Cancel") }
        }
    )
}
