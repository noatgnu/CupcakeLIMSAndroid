package info.proteo.cupcakelims.job.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.ui.AddMetadataFieldDialog
import info.proteo.cupcakelims.metadata.ui.EditMetadataValueDialog
import info.proteo.cupcakelims.metadata.ui.MetadataFieldsSection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(
    onBack: () -> Unit,
    viewModel: JobDetailViewModel = hiltViewModel()
) {
    val job by viewModel.job.collectAsState()
    val assignableLabGroups by viewModel.assignableLabGroups.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(job?.jobName?.takeIf { it.isNotBlank() } ?: "Job") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        val current = job ?: return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text("Type: ${current.jobType.replaceFirstChar { it.uppercase() }}", modifier = Modifier.padding(bottom = 4.dp))
            Text(
                "Status: ${current.status.replace('_', ' ').replaceFirstChar { it.uppercase() }}",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            if (current.serverId == null) {
                Text(
                    "Pending sync",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }

            if (current.serverId != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("Funding", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                OutlinedTextField(
                    value = viewModel.funder,
                    onValueChange = viewModel::onFunderChange,
                    label = { Text("Funder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                OutlinedTextField(
                    value = viewModel.costCenter,
                    onValueChange = viewModel::onCostCenterChange,
                    label = { Text("Cost Center") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                viewModel.fundingErrorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
                OutlinedButton(
                    onClick = viewModel::saveFunderCostCenter,
                    enabled = viewModel.hasFundingChanges && !viewModel.isSavingFunding,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Save Details")
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Text("Lab Group", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                Text(current.labGroupName ?: "None assigned", modifier = Modifier.padding(bottom = 8.dp))
                viewModel.labGroupErrorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedButton(
                    onClick = viewModel::openLabGroupPicker,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Change")
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                if (current.labGroupId != null) {
                    Text("Staff", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                    Text(
                        current.staffUsernames.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "No staff assigned",
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    viewModel.staffErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    OutlinedButton(
                        onClick = viewModel::openStaffPicker,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Assign Staff")
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    if (current.metadataTableId == null) {
                        Text("Metadata Table", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        Button(
                            onClick = viewModel::openCreateTableDialog,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Create Metadata Table")
                        }
                    } else {
                        Text(
                            "${current.metadataTableName ?: "Metadata Table"}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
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
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                }
            }

            val canSubmit = current.serverId != null && current.status == "draft"
            val canCancel = current.serverId != null && current.status !in listOf("completed", "cancelled")

            Button(
                onClick = viewModel::submitJob,
                enabled = canSubmit && !viewModel.isSubmitting,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Text("Submit")
            }
            OutlinedButton(
                onClick = viewModel::openCancelDialog,
                enabled = canCancel,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Text("Cancel Job", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (viewModel.showCancelDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCancelDialog,
            title = { Text("Cancel Job?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = viewModel::cancelJob,
                    enabled = !viewModel.isCancelling
                ) { Text("Cancel Job") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCancelDialog) { Text("Keep Job") }
            }
        )
    }

    if (viewModel.showLabGroupPicker) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLabGroupPicker,
            title = { Text("Assign Lab Group") },
            text = {
                Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    if (assignableLabGroups.isEmpty()) {
                        Text("No lab groups available.", color = MaterialTheme.colorScheme.secondary)
                    }
                    assignableLabGroups.forEach { group ->
                        LabGroupPickerRow(group, onClick = { viewModel.assignLabGroup(group.serverId) })
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissLabGroupPicker) { Text("Close") }
            }
        )
    }

    if (viewModel.showStaffPicker) {
        AlertDialog(
            onDismissRequest = viewModel::dismissStaffPicker,
            title = { Text("Assign Staff") },
            text = {
                Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    if (!viewModel.isLoadingStaffPicker && viewModel.staffPickerMembers.isEmpty()) {
                        Text("No lab group members.", color = MaterialTheme.colorScheme.secondary)
                    }
                    viewModel.staffPickerMembers.forEach { member ->
                        Row {
                            Checkbox(
                                checked = member.username in viewModel.selectedStaffUsernames,
                                onCheckedChange = { viewModel.toggleStaffMember(member.username) }
                            )
                            Text(member.username, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    viewModel.staffErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveStaff,
                    enabled = !viewModel.isSavingStaff
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissStaffPicker) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showCreateTableDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCreateTableDialog,
            title = { Text("Create Metadata Table") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.newTableSampleCount,
                        onValueChange = viewModel::onNewTableSampleCountChange,
                        label = { Text("Sample Count") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))

                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        RadioButton(
                            selected = viewModel.selectedTableTemplateId == null,
                            onClick = { viewModel.selectTableTemplate(null) }
                        )
                        Column(modifier = Modifier.padding(top = 12.dp).weight(1f)) {
                            Text("Start Blank")
                            if (viewModel.selectedTableTemplateId == null) {
                                OutlinedTextField(
                                    value = viewModel.newTableName,
                                    onValueChange = viewModel::onNewTableNameChange,
                                    label = { Text("Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider()

                    OutlinedTextField(
                        value = viewModel.tableTemplateSearch,
                        onValueChange = viewModel::onTableTemplateSearchChange,
                        label = { Text("Search templates") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    )
                    if (viewModel.isLoadingTableTemplates) {
                        CircularProgressIndicator(modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Column(modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        if (!viewModel.isLoadingTableTemplates && viewModel.tableTemplates.isEmpty()) {
                            Text("No existing templates found.", color = MaterialTheme.colorScheme.secondary)
                        }
                        viewModel.tableTemplates.forEach { template ->
                            TableTemplateRow(
                                template = template,
                                selected = template.id == viewModel.selectedTableTemplateId,
                                onClick = { viewModel.selectTableTemplate(template.id) }
                            )
                            HorizontalDivider()
                        }
                    }

                    viewModel.createTableErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                val sampleCountValid = viewModel.newTableSampleCount.toIntOrNull()?.let { it >= 1 } == true
                val nameValid = viewModel.selectedTableTemplateId != null || viewModel.newTableName.isNotBlank()
                TextButton(
                    onClick = viewModel::createMetadataTable,
                    enabled = sampleCountValid && nameValid && !viewModel.isCreatingTable
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCreateTableDialog) { Text("Cancel") }
            }
        )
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
            onDismiss = viewModel::dismissAddFieldDialog,
            mode = viewModel.addFieldMode,
            onModeChange = viewModel::onAddFieldModeChange,
            columnTemplates = viewModel.columnTemplates,
            isLoadingColumnTemplates = viewModel.isLoadingColumnTemplates,
            columnTemplateSearch = viewModel.columnTemplateSearch,
            onColumnTemplateSearchChange = viewModel::onColumnTemplateSearchChange,
            selectedColumnTemplateId = viewModel.selectedColumnTemplateId,
            onSelectColumnTemplate = viewModel::selectColumnTemplate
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
}

@Composable
private fun LabGroupPickerRow(group: LabGroupEntity, onClick: () -> Unit) {
    Text(
        group.name,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    )
}

@Composable
private fun TableTemplateRow(template: MetadataTableTemplateDto, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(top = 12.dp)) {
            Text(template.name)
            Text(
                "${template.columnCount} columns" + (template.schemaNames.takeIf { it.isNotEmpty() }?.let { " · ${it.joinToString(", ")}" } ?: ""),
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
