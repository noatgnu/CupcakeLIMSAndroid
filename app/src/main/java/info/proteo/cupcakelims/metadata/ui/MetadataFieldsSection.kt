package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto

enum class AddFieldMode { MANUAL, TEMPLATE }

@Composable
fun MetadataFieldsSection(
    metadataTableId: Long?,
    columns: List<MetadataColumnDto>,
    canEdit: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onAddField: () -> Unit,
    onEditField: (MetadataColumnDto) -> Unit,
    onDeleteField: (MetadataColumnDto) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Metadata", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))

        if (metadataTableId == null) {
            Text("Metadata isn't available yet.", color = MaterialTheme.colorScheme.secondary)
        } else {
            errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }

            val visibleColumns = columns.filter { !it.hidden }.sortedBy { it.columnPosition }
            if (!isLoading && visibleColumns.isEmpty() && errorMessage == null) {
                Text("No metadata fields.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            visibleColumns.forEach { column ->
                MetadataColumnRow(
                    column,
                    canEdit = canEdit,
                    onClick = { onEditField(column) },
                    onDelete = { onDeleteField(column) }
                )
                HorizontalDivider()
            }

            if (canEdit) {
                Button(
                    onClick = onAddField,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Add Metadata Field")
                }
            }
        }
    }
}

@Composable
private fun MetadataColumnRow(column: MetadataColumnDto, canEdit: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(column.displayName ?: column.name)
            column.value?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = MaterialTheme.colorScheme.secondary)
            }
        }
        if (canEdit) {
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

@Composable
fun AddMetadataFieldDialog(
    name: String,
    onNameChange: (String) -> Unit,
    type: String,
    onTypeChange: (String) -> Unit,
    value: String,
    onValueChange: (String) -> Unit,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    mode: AddFieldMode = AddFieldMode.MANUAL,
    onModeChange: (AddFieldMode) -> Unit = {},
    columnTemplates: List<MetadataColumnTemplateDto> = emptyList(),
    isLoadingColumnTemplates: Boolean = false,
    columnTemplateSearch: String = "",
    onColumnTemplateSearchChange: (String) -> Unit = {},
    selectedColumnTemplateId: Long? = null,
    onSelectColumnTemplate: (Long) -> Unit = {}
) {
    var typeMenuExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Metadata Field") },
        text = {
            Column {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    TextButton(onClick = { onModeChange(AddFieldMode.MANUAL) }) {
                        Text(
                            "Manual",
                            color = if (mode == AddFieldMode.MANUAL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    TextButton(onClick = { onModeChange(AddFieldMode.TEMPLATE) }) {
                        Text(
                            "From Template",
                            color = if (mode == AddFieldMode.TEMPLATE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (mode == AddFieldMode.MANUAL) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = onNameChange,
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    Column(modifier = Modifier.padding(bottom = 8.dp)) {
                        Text("Type", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { typeMenuExpanded = true }) { Text(type) }
                        DropdownMenu(expanded = typeMenuExpanded, onDismissRequest = { typeMenuExpanded = false }) {
                            METADATA_COLUMN_TYPE_OPTIONS.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = { onTypeChange(option); typeMenuExpanded = false }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = value,
                        onValueChange = onValueChange,
                        label = { Text("Value (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = columnTemplateSearch,
                        onValueChange = onColumnTemplateSearchChange,
                        label = { Text("Search column templates") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    if (isLoadingColumnTemplates) {
                        CircularProgressIndicator(modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        if (!isLoadingColumnTemplates && columnTemplates.isEmpty()) {
                            Text("No column templates found.", color = MaterialTheme.colorScheme.secondary)
                        }
                        columnTemplates.forEach { template ->
                            ColumnTemplateRow(
                                template = template,
                                selected = template.id == selectedColumnTemplateId,
                                onClick = { onSelectColumnTemplate(template.id) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
                errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            val enabled = !isSaving && if (mode == AddFieldMode.MANUAL) name.isNotBlank() else selectedColumnTemplateId != null
            TextButton(onClick = onSave, enabled = enabled) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ColumnTemplateRow(template: MetadataColumnTemplateDto, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(top = 12.dp)) {
            Text(template.name)
            Text(
                "${template.columnName} · ${template.columnType}${template.schemaName?.let { " · $it" } ?: ""}",
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
fun EditMetadataValueDialog(
    column: MetadataColumnDto,
    value: String,
    onValueChange: (String) -> Unit,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(column.displayName ?: column.name) },
        text = {
            Column {
                Text(column.type, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = { Text("Value") },
                    enabled = !column.readonly,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !column.readonly && !isSaving) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
