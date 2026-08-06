package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.session.data.StepAnnotationEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: SessionDetailViewModel = hiltViewModel()
) {
    val session by viewModel.session.collectAsState()
    val protocolsWithSections by viewModel.protocolsWithSections.collectAsState()
    val stepAnnotations by viewModel.stepAnnotations.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(session?.name?.takeIf { it.isNotBlank() } ?: "Session") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    TextButton(onClick = viewModel::toggleHideScratched) {
                        Text(if (viewModel.hideScratched) "Show Scratched" else "Hide Scratched")
                    }
                    TextButton(onClick = onEdit) { Text("Edit") }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    "Status: ${session?.status ?: "draft"}",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
                HorizontalDivider()
            }
            if (protocolsWithSections.isEmpty()) {
                item {
                    Text(
                        "No protocols attached.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            protocolsWithSections.forEach { protocolWithSections ->
                item {
                    Text(
                        protocolWithSections.protocol.protocolTitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                items(protocolWithSections.sections.sortedBy { it.section.order }, key = { it.section.clientId }) { sectionWithSteps ->
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            sectionWithSteps.section.sectionDescription?.takeIf { it.isNotBlank() } ?: "Untitled Section",
                            style = MaterialTheme.typography.titleSmall
                        )
                        sectionWithSteps.steps.sortedBy { it.order }.forEach { step ->
                            val duration = step.stepDuration?.let { " (${it / 60} min)" } ?: ""
                            Text(
                                "• ${step.stepDescription}$duration",
                                modifier = Modifier.padding(top = 4.dp, start = 8.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            val annotations = stepAnnotations[step.clientId].orEmpty()
                                .let { if (viewModel.hideScratched) it.filterNot { a -> a.scratched } else it }
                            annotations.forEach { annotation ->
                                StepAnnotationRow(
                                    annotation,
                                    onToggleScratch = { viewModel.toggleScratched(annotation) },
                                    onDelete = { viewModel.requestDeleteAnnotation(annotation) }
                                )
                            }
                            TextButton(onClick = { viewModel.openAddNoteDialog(step.clientId) }) {
                                Text("Add Note")
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
            item {
                viewModel.errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
                OutlinedButton(
                    onClick = viewModel::openDeleteDialog,
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text("Delete Session", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (viewModel.showDeleteDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDialog,
            title = { Text("Delete Session?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deleteSession(onDeleted) },
                    enabled = !viewModel.isDeleting
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.noteDialogStepClientId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAddNoteDialog,
            title = { Text("Add Note") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.noteText,
                        onValueChange = viewModel::onNoteTextChange,
                        label = { Text("Note") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.noteErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveNote,
                    enabled = viewModel.noteText.isNotBlank() && !viewModel.isSavingNote
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddNoteDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.annotationPendingDelete?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteAnnotation,
            title = { Text("Delete Note?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDeleteAnnotation) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteAnnotation) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StepAnnotationRow(annotation: StepAnnotationEntity, onToggleScratch: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp).alpha(if (annotation.scratched) 0.5f else 1f)
    ) {
        Text(
            annotation.annotationText,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(top = 8.dp)
        )
        TextButton(onClick = onToggleScratch) { Text(if (annotation.scratched) "Unscratch" else "Scratch") }
        TextButton(onClick = onDelete) { Text("Delete") }
    }
}
