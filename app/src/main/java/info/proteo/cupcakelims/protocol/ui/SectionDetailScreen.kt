package info.proteo.cupcakelims.protocol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionDetailScreen(
    onBack: () -> Unit,
    viewModel: SectionDetailViewModel = hiltViewModel()
) {
    val sectionWithSteps by viewModel.sectionWithSteps.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        sectionWithSteps?.section?.sectionDescription?.takeIf { it.isNotBlank() }
                            ?: "Section"
                    )
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = true)) {
                val steps = sectionWithSteps?.steps.orEmpty().sortedBy { it.order }
                items(steps, key = { it.clientId }) { step ->
                    StepRow(
                        step,
                        isSignedIn,
                        onEdit = { viewModel.openEditStepDialog(step) },
                        onDelete = { viewModel.deleteStep(step.clientId) }
                    )
                    HorizontalDivider()
                }
            }
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Button(
                onClick = viewModel::openAddStepDialog,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("Add Step")
            }
        }
    }

    if (viewModel.showAddStepDialog) {
        val isEditing = viewModel.editingStepClientId != null
        AlertDialog(
            onDismissRequest = viewModel::dismissAddStepDialog,
            title = { Text(if (isEditing) "Edit Step" else "Add Step") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.newStepDescription,
                        onValueChange = viewModel::onNewStepDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = viewModel.newStepMinutes,
                        onValueChange = viewModel::onNewStepMinutesChange,
                        label = { Text("Minutes (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveStep,
                    enabled = viewModel.newStepDescription.isNotBlank() && !viewModel.isSaving
                ) { Text(if (isEditing) "Save" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddStepDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StepRow(step: ProtocolStepEntity, isSignedIn: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val subtitle = buildString {
        append(
            when {
                step.serverId != null -> "Synced"
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        step.stepDuration?.let { append(" · ${it / 60} min") }
    }
    ListItem(
        headlineContent = { Text(step.stepDescription) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Row {
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    )
}
