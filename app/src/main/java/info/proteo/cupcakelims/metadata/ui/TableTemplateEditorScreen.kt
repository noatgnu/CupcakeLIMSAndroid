package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnSettingsDraft
import info.proteo.cupcakelims.metadata.data.NewTemplateColumnDraft

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TableTemplateEditorScreen(
    templateId: Long,
    onBack: () -> Unit,
    viewModel: TableTemplateEditorViewModel = hiltViewModel<TableTemplateEditorViewModel, TableTemplateEditorViewModel.Factory>(
        key = "table-template-$templateId",
        creationCallback = { factory -> factory.create(templateId) }
    )
) {
    val labGroups by viewModel.labGroups.collectAsState()
    val template = viewModel.template
    val details = viewModel.details
    var showReorderBySchema by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(template?.name ?: "Template") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (template?.canEdit != false) {
                        IconButton(
                            onClick = { showReorderBySchema = true },
                            modifier = Modifier.testTag("reorderTemplateBySchemaButton")
                        ) {
                            Icon(Icons.Outlined.Reorder, contentDescription = "Reorder by schema")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (viewModel.isLoading || template == null || details == null) {
                if (viewModel.isLoading) CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                return@Box
            }
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().testTag("tableTemplateEditorList"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Details", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = details.name,
                            onValueChange = { value -> viewModel.updateDetails { it.copy(name = value) } },
                            label = { Text("Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("tableTemplateNameField")
                        )
                        OutlinedTextField(
                            value = details.description,
                            onValueChange = { value -> viewModel.updateDetails { it.copy(description = value) } },
                            label = { Text("Description") },
                            modifier = Modifier.fillMaxWidth().testTag("tableTemplateDescriptionField")
                        )
                        Text("Visibility", style = MaterialTheme.typography.titleSmall)
                        TemplateVisibilityPicker(
                            visibility = details.visibility,
                            labGroupId = details.labGroupId,
                            labGroups = labGroups,
                            tagPrefix = "tableTemplate",
                            onVisibilityChange = { value -> viewModel.updateDetails { it.copy(visibility = value) } },
                            onLabGroupChange = { value -> viewModel.updateDetails { it.copy(labGroupId = value) } }
                        )
                        Button(
                            onClick = viewModel::saveDetails,
                            enabled = viewModel.hasUnsavedDetails && details.canSave && !viewModel.isBusy,
                            modifier = Modifier.testTag("saveTableTemplateButton")
                        ) { Text("Save Details") }
                    }
                }
                if (template.schemaNames.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            HorizontalDivider()
                            Text("Created From", style = MaterialTheme.typography.titleSmall)
                            template.schemaNames.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            OutlinedButton(
                                onClick = viewModel::syncFromSchemas,
                                enabled = !viewModel.isBusy,
                                modifier = Modifier.testTag("syncTemplateFromSchemasButton")
                            ) { Text("Sync from Schemas") }
                        }
                    }
                }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Columns (${viewModel.columns.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::toggleSelecting, modifier = Modifier.testTag("templateColumnSelectModeButton")) {
                                Text(if (viewModel.isSelecting) "Done" else "Select")
                            }
                        }
                        if (viewModel.isSelecting && viewModel.selectedColumnIds.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { viewModel.bulkSetStaffOnly(true) },
                                    enabled = !viewModel.isBusy,
                                    modifier = Modifier.testTag("templateColumnBulkStaffOnlyButton")
                                ) { Text("Staff Only") }
                                OutlinedButton(
                                    onClick = { viewModel.bulkSetStaffOnly(false) },
                                    enabled = !viewModel.isBusy,
                                    modifier = Modifier.testTag("templateColumnBulkClearStaffOnlyButton")
                                ) { Text("Clear Staff Only") }
                                OutlinedButton(
                                    onClick = viewModel::bulkDelete,
                                    enabled = !viewModel.isBusy,
                                    modifier = Modifier.testTag("templateColumnBulkDeleteButton")
                                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                        if (viewModel.columns.size > 5) {
                            OutlinedTextField(
                                value = viewModel.columnSearch,
                                onValueChange = viewModel::onColumnSearchChange,
                                label = { Text("Search columns") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("templateColumnSearchField")
                            )
                        }
                        when {
                            viewModel.columns.isEmpty() -> Text("No columns yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            viewModel.visibleColumns.isEmpty() -> Text(
                                "No columns match \"${viewModel.columnSearch}\".",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(viewModel.visibleColumns, key = { it.id }) { column ->
                    val index = viewModel.columns.indexOfFirst { it.id == column.id }
                    TemplateColumnRow(
                        column = column,
                        isSelecting = viewModel.isSelecting,
                        isSelected = column.id in viewModel.selectedColumnIds,
                        canMoveUp = index > 0 && viewModel.columnSearch.isBlank(),
                        canMoveDown = index < viewModel.columns.lastIndex && viewModel.columnSearch.isBlank(),
                        enabled = !viewModel.isBusy,
                        onClick = { if (viewModel.isSelecting) viewModel.toggleSelected(column) else viewModel.openColumnSettings(column) },
                        onMove = { delta -> viewModel.moveColumn(column, delta) },
                        onDuplicate = { viewModel.duplicateColumn(column) },
                        onDelete = { viewModel.removeColumn(column) }
                    )
                }
                item {
                    TextButton(
                        onClick = viewModel::openNewColumn,
                        modifier = Modifier.padding(horizontal = 8.dp).testTag("addTemplateColumnButton")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add Column")
                    }
                    Spacer(Modifier.size(24.dp))
                }
            }
        }
    }

    viewModel.newColumn?.let { draft ->
        AddTemplateColumnDialog(
            draft = draft,
            isSaving = viewModel.isBusy,
            onChange = viewModel::updateNewColumn,
            onAdd = viewModel::addColumn,
            onDismiss = viewModel::dismissNewColumn
        )
    }
    viewModel.columnSettings?.let { draft ->
        MetadataColumnSettingsDialog(
            draft = draft,
            isSaving = viewModel.isBusy,
            errorMessage = null,
            onChange = viewModel::updateColumnSettings,
            onSave = viewModel::saveColumnSettings,
            onDismiss = viewModel::dismissColumnSettings
        )
    }
    viewModel.notice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissNotice,
            title = { Text("Sync Result") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissNotice) { Text("OK") } }
        )
    }
    if (showReorderBySchema) {
        ReorderBySchemaDialog(
            target = ReorderTarget.Template(viewModel.templateId),
            onReordered = viewModel::refreshColumns,
            onDismiss = { showReorderBySchema = false }
        )
    }

    TemplateErrorDialog(viewModel.errorTitle, viewModel.errorMessage, viewModel::dismissError)
}

@Composable
private fun TemplateColumnRow(
    column: MetadataColumnDto,
    isSelecting: Boolean,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onMove: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val title = column.displayName ?: column.name
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("templateColumnRow_${column.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelecting) {
            Icon(
                if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title)
                if (column.staffOnly) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Outlined.Shield, contentDescription = "Staff only", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
                }
            }
            Text(column.type, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!isSelecting) {
            IconButton(onClick = { onMove(-1) }, enabled = enabled && canMoveUp) {
                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move $title up")
            }
            IconButton(onClick = { onMove(1) }, enabled = enabled && canMoveDown) {
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Move $title down")
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = enabled, modifier = Modifier.testTag("templateColumnActions_${column.name}")) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Actions for $title")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                        onClick = { menuOpen = false; onClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                        onClick = { menuOpen = false; onDuplicate() },
                        modifier = Modifier.testTag("duplicateTemplateColumnMenuButton_${column.name}")
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                        modifier = Modifier.testTag("deleteTemplateColumnMenuButton_${column.name}")
                    )
                }
            }
        }
    }
}

@Composable
private fun AddTemplateColumnDialog(
    draft: NewTemplateColumnDraft,
    isSaving: Boolean,
    onChange: ((NewTemplateColumnDraft) -> NewTemplateColumnDraft) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Column") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { value -> onChange { it.copy(name = value) } },
                    label = { Text("Name (SDRF)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("addTemplateColumnNameField")
                )
                TemplateChoiceMenu(
                    label = "Type",
                    selected = draft.type,
                    options = MetadataColumnSettingsDraft.COLUMN_TYPES.map { it to it },
                    tag = "addTemplateColumnTypeMenu",
                    onSelect = { type -> onChange { it.copy(type = type) } }
                )
                OutlinedTextField(
                    value = draft.ontologyType,
                    onValueChange = { value -> onChange { it.copy(ontologyType = value) } },
                    label = { Text("Ontology Type") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.defaultValue,
                    onValueChange = { value -> onChange { it.copy(defaultValue = value) } },
                    label = { Text("Default Value") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TemplateSwitchRow("Auto-Reorder Using Linked Schemas", draft.autoReorder, "addTemplateColumnAutoReorderToggle") { value ->
                    onChange { it.copy(autoReorder = value) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAdd, enabled = draft.canAdd && !isSaving, modifier = Modifier.testTag("confirmAddTemplateColumnButton")) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
