package info.proteo.cupcakelims.storage.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import info.proteo.cupcakelims.metadata.ui.AddMetadataFieldDialog
import info.proteo.cupcakelims.metadata.ui.EditMetadataValueDialog
import info.proteo.cupcakelims.metadata.ui.MetadataFieldsSection
import info.proteo.cupcakelims.storage.data.ReagentActionEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoredReagentDetailScreen(
    onBack: () -> Unit,
    viewModel: StoredReagentDetailViewModel = hiltViewModel()
) {
    val reagent by viewModel.reagent.collectAsState()
    val actions by viewModel.actions.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(reagent?.reagentName ?: "Reagent") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        val current = reagent ?: return@Scaffold
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Quantity: ${current.quantity} ${current.reagentUnit}", modifier = Modifier.padding(bottom = 4.dp))
            Text(
                "Current Quantity: ${current.currentQuantity ?: current.quantity} ${current.reagentUnit}",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            current.barcode?.takeIf { it.isNotBlank() }?.let {
                Text("Barcode: $it", modifier = Modifier.padding(bottom = 4.dp))
            }
            current.expirationDate?.takeIf { it.isNotBlank() }?.let {
                Text("Expires: $it", modifier = Modifier.padding(bottom = 4.dp))
            }
            current.notes?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            if (actions.isEmpty()) {
                Text("No actions recorded.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            actions.forEach { action ->
                ReagentActionRow(action, current.reagentUnit)
                HorizontalDivider()
            }
            Button(
                onClick = viewModel::openActionDialog,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
            ) {
                Text("Record Action")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            MetadataFieldsSection(
                metadataTableId = current.metadataTableId,
                columns = viewModel.metadataColumns,
                canEdit = viewModel.canEditMetadata,
                isLoading = viewModel.isLoadingMetadata,
                errorMessage = viewModel.metadataErrorMessage,
                onAddField = viewModel::openAddFieldDialog,
                onEditField = viewModel::openEditFieldDialog,
                onDeleteField = viewModel::deleteMetadataField
            )
        }
    }

    if (viewModel.showAddFieldDialog) {
        AddMetadataFieldDialog(
            name = viewModel.newFieldName,
            onNameChange = viewModel::onNewFieldNameChange,
            type = viewModel.newFieldType,
            onTypeChange = viewModel::onNewFieldTypeChange,
            value = viewModel.newFieldValue,
            onValueChange = viewModel::onNewFieldValueChange,
            isSaving = viewModel.isSavingField,
            errorMessage = viewModel.fieldDialogErrorMessage,
            onSave = viewModel::saveNewField,
            onDismiss = viewModel::dismissAddFieldDialog
        )
    }

    viewModel.editingColumn?.let { column ->
        EditMetadataValueDialog(
            column = column,
            value = viewModel.editFieldValue,
            onValueChange = viewModel::onEditFieldValueChange,
            isSaving = viewModel.isSavingField,
            errorMessage = viewModel.fieldDialogErrorMessage,
            onSave = viewModel::saveEditedFieldValue,
            onDismiss = viewModel::dismissEditFieldDialog
        )
    }

    if (viewModel.showActionDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissActionDialog,
            title = { Text("Record Action") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        TextButton(onClick = { viewModel.onActionTypeChange("add") }) {
                            Text(
                                "Add",
                                color = if (viewModel.actionType == "add") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.onActionTypeChange("reserve") }) {
                            Text(
                                "Reserve",
                                color = if (viewModel.actionType == "reserve") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedTextField(
                        value = viewModel.actionQuantity,
                        onValueChange = viewModel::onActionQuantityChange,
                        label = { Text("Quantity") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = viewModel.actionNotes,
                        onValueChange = viewModel::onActionNotesChange,
                        label = { Text("Notes") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.actionErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::recordAction,
                    enabled = viewModel.canSaveAction && !viewModel.isSavingAction
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissActionDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ReagentActionRow(action: ReagentActionEntity, unit: String) {
    val label = if (action.actionType == "add") "Add ${action.quantity} $unit" else "Reserve ${action.quantity} $unit"
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label)
        action.notes?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
