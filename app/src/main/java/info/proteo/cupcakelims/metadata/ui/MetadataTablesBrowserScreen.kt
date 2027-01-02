package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableListItemDto
import info.proteo.cupcakelims.ui.search.ListSearchField

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetadataTablesBrowserScreen(
    onBack: () -> Unit,
    onOpenTable: (Long) -> Unit,
    onOpenTableTemplates: () -> Unit = {},
    onOpenColumnTemplates: () -> Unit = {},
    viewModel: MetadataTablesBrowserViewModel = hiltViewModel()
) {
    val labGroups by viewModel.labGroups.collectAsState()
    val isStaff by viewModel.isStaff.collectAsState()
    val filters = viewModel.filters
    var showColumnSearch by rememberSaveable { mutableStateOf(false) }
    var labGroupMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Metadata Tables") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::startCreateFromTemplate, modifier = Modifier.testTag("newTableFromTemplateButton")) {
                        Icon(Icons.Outlined.Add, contentDescription = "New table from template")
                    }
                    var templatesMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { templatesMenuOpen = true }, modifier = Modifier.testTag("metadataTemplatesMenuButton")) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Templates")
                        }
                        DropdownMenu(expanded = templatesMenuOpen, onDismissRequest = { templatesMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Table Templates") },
                                onClick = { templatesMenuOpen = false; onOpenTableTemplates() },
                                modifier = Modifier.testTag("tableTemplatesMenuItem")
                            )
                            DropdownMenuItem(
                                text = { Text("Column Templates") },
                                onClick = { templatesMenuOpen = false; onOpenColumnTemplates() },
                                modifier = Modifier.testTag("columnTemplatesMenuItem")
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                item {
                    ListSearchField(
                        value = filters.search,
                        onValueChange = viewModel::onSearchChange,
                        placeholder = "Search tables",
                        testTag = "metadataTablesBrowserSearchField"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Box {
                            TextButton(onClick = { labGroupMenuOpen = true }, modifier = Modifier.testTag("metadataTablesLabGroupFilter")) {
                                Text("Lab Group: ${labGroupName(labGroups, filters.labGroupId) ?: "Any"}")
                            }
                            DropdownMenu(expanded = labGroupMenuOpen, onDismissRequest = { labGroupMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Any") },
                                    onClick = { labGroupMenuOpen = false; viewModel.applyFilters { it.copy(labGroupId = null) } }
                                )
                                labGroups.forEach { group ->
                                    DropdownMenuItem(
                                        text = { Text(group.name) },
                                        onClick = { labGroupMenuOpen = false; viewModel.applyFilters { it.copy(labGroupId = group.serverId) } }
                                    )
                                }
                            }
                        }
                        FilterChip(
                            selected = filters.showShared,
                            onClick = { viewModel.applyFilters { it.copy(showShared = !it.showShared) } },
                            label = { Text("Shared With Me") },
                            modifier = Modifier.testTag("metadataTablesShowSharedToggle")
                        )
                        if (isStaff) {
                            FilterChip(
                                selected = filters.adminView,
                                onClick = { viewModel.applyFilters { it.copy(adminView = !it.adminView) } },
                                label = { Text("Admin View (All Tables)") },
                                modifier = Modifier.testTag("metadataTablesAdminViewToggle")
                            )
                        }
                        FilterChip(
                            selected = showColumnSearch,
                            onClick = { showColumnSearch = !showColumnSearch },
                            label = { Text("Search by Column Content") },
                            modifier = Modifier.testTag("metadataTablesColumnContentToggle")
                        )
                    }
                    if (showColumnSearch) {
                        ColumnContentSearch(viewModel)
                    }
                    HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
                }
                when {
                    viewModel.tables.isEmpty() && viewModel.isLoading -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    viewModel.tables.isEmpty() -> item {
                        Text(
                            "No metadata tables found.",
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    else -> {
                        item {
                            Text(
                                "Tables (${viewModel.totalCount})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(viewModel.tables, key = { it.id }) { table ->
                            TableRow(
                                table = table,
                                onOpen = { onOpenTable(table.id) },
                                onEdit = { viewModel.startEditing(table) },
                                onDelete = { viewModel.requestDelete(table) }
                            )
                            HorizontalDivider()
                        }
                        if (viewModel.totalCount > viewModel.pageSize) {
                            item { Pagination(viewModel) }
                        }
                    }
                }
            }
        }
    }

    viewModel.editDraft?.let { draft ->
        EditTableDialog(draft = draft, labGroups = labGroups, viewModel = viewModel)
    }

    viewModel.createDraft?.let { draft ->
        CreateTableFromTemplateDialog(draft = draft, labGroups = labGroups, viewModel = viewModel)
    }

    LaunchedEffect(viewModel.createdTableId) {
        viewModel.createdTableId?.let { id ->
            viewModel.consumeCreatedTable()
            onOpenTable(id)
        }
    }

    viewModel.sampleCountConfirmation?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSampleCountConfirmation,
            title = { Text("Reduce Sample Count?") },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.saveEdit(confirmed = true) },
                    modifier = Modifier.testTag("confirmSampleCountReductionButton")
                ) { Text("Reduce Anyway", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissSampleCountConfirmation) { Text("Cancel") } }
        )
    }

    viewModel.pendingDeletion?.let { table ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text("Delete Metadata Table?") },
            text = { Text("\"${table.name.orEmpty()}\" and all of its columns and values will be deleted from the server.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete, modifier = Modifier.testTag("confirmDeleteMetadataTableButton")) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissDelete) { Text("Cancel") } }
        )
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text(viewModel.errorTitle) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("OK") } }
        )
    }
}

private fun labGroupName(labGroups: List<LabGroupEntity>, id: Long?): String? =
    id?.let { labGroupId -> labGroups.firstOrNull { it.serverId == labGroupId }?.name ?: "#$labGroupId" }

@Composable
private fun ColumnContentSearch(viewModel: MetadataTablesBrowserViewModel) {
    val filters = viewModel.filters
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = filters.columnName,
            onValueChange = { value -> viewModel.updateFilters { it.copy(columnName = value) } },
            label = { Text("Column Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("metadataTablesColumnNameField")
        )
        OutlinedTextField(
            value = filters.columnValue,
            onValueChange = { value -> viewModel.updateFilters { it.copy(columnValue = value) } },
            label = { Text("Column Value") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("metadataTablesColumnValueField")
        )
        OutlinedTextField(
            value = filters.columnType,
            onValueChange = { value -> viewModel.updateFilters { it.copy(columnType = value) } },
            label = { Text("Column Type") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("metadataTablesColumnTypeField")
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = filters.exactColumnMatch,
                onCheckedChange = { checked -> viewModel.updateFilters { it.copy(exactColumnMatch = checked) } }
            )
            Text("Exact Match", modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { viewModel.applyFilters() },
                modifier = Modifier.testTag("metadataTablesColumnContentSearchButton")
            ) { Text("Search") }
        }
    }
}

@Composable
private fun TableRow(
    table: MetadataTableListItemDto,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val name = table.name?.takeIf { it.isNotBlank() } ?: "Untitled table"
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, modifier = Modifier.weight(1f, fill = false))
                if (table.isLocked) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Locked", modifier = Modifier.size(14.dp))
                }
                if (table.isPublished) {
                    Icon(
                        Icons.Outlined.Verified,
                        contentDescription = "Published",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        },
        supportingContent = {
            Text(
                listOfNotNull(
                    if (table.columnCount == 1) "1 column" else "${table.columnCount} columns",
                    table.sampleRange?.takeIf { it.isNotBlank() },
                    table.ownerUsername
                ).joinToString(" · ")
            )
        },
        trailingContent = if (table.canEdit || table.isDeletable) {
            {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("metadataTableActions_$name")) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More options for $name")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (table.canEdit) {
                            DropdownMenuItem(
                                text = { Text("Edit…") },
                                onClick = { menuOpen = false; onEdit() },
                                modifier = Modifier.testTag("editMetadataTableMenuButton_$name")
                            )
                        }
                        if (table.isDeletable) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; onDelete() },
                                modifier = Modifier.testTag("deleteMetadataTableMenuButton_$name")
                            )
                        }
                    }
                }
            }
        } else {
            null
        },
        modifier = Modifier.clickable(onClick = onOpen).testTag("metadataTableRow_$name")
    )
}

@Composable
private fun Pagination(viewModel: MetadataTablesBrowserViewModel) {
    val first = minOf(viewModel.offset + 1, viewModel.totalCount)
    val last = minOf(viewModel.offset + viewModel.tables.size, viewModel.totalCount)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = viewModel::previousPage,
            enabled = viewModel.offset > 0,
            modifier = Modifier.testTag("metadataTablesPreviousPageButton")
        ) { Text("Previous") }
        Text(
            "$first–$last of ${viewModel.totalCount}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center
        )
        TextButton(
            onClick = viewModel::nextPage,
            enabled = viewModel.offset + viewModel.pageSize < viewModel.totalCount,
            modifier = Modifier.testTag("metadataTablesNextPageButton")
        ) { Text("Next") }
    }
}

@Composable
private fun EditTableDialog(
    draft: MetadataTableEditDraft,
    labGroups: List<LabGroupEntity>,
    viewModel: MetadataTablesBrowserViewModel
) {
    var labGroupMenuOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = viewModel::cancelEditing,
        title = { Text("Edit Metadata Table") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { value -> viewModel.updateDraft { it.copy(name = value) } },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("metadataTableEditNameField")
                )
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { value -> viewModel.updateDraft { it.copy(description = value) } },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                OutlinedTextField(
                    value = draft.sampleCount,
                    onValueChange = { value -> viewModel.updateDraft { it.copy(sampleCount = value.filter(Char::isDigit)) } },
                    label = { Text("Sample Count") },
                    singleLine = true,
                    isError = draft.sampleCountValue == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("metadataTableEditSampleCountField")
                )
                Box(modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { labGroupMenuOpen = true }) {
                        Text("Lab Group: ${labGroupName(labGroups, draft.labGroupId) ?: "None"}")
                    }
                    DropdownMenu(expanded = labGroupMenuOpen, onDismissRequest = { labGroupMenuOpen = false }) {
                        labGroups.forEach { group ->
                            DropdownMenuItem(
                                text = { Text(group.name) },
                                onClick = { labGroupMenuOpen = false; viewModel.updateDraft { it.copy(labGroupId = group.serverId) } }
                            )
                        }
                    }
                }
                SwitchRow("Published", draft.isPublished, "metadataTableEditPublishedToggle") { checked ->
                    viewModel.updateDraft { it.copy(isPublished = checked) }
                }
                SwitchRow("Locked", draft.isLocked, "metadataTableEditLockedToggle") { checked ->
                    viewModel.updateDraft { it.copy(isLocked = checked) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { viewModel.saveEdit() },
                enabled = draft.canSave && !viewModel.isSavingEdit,
                modifier = Modifier.testTag("saveMetadataTableEditButton")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = viewModel::cancelEditing) { Text("Cancel") } }
    )
}

@Composable
private fun CreateTableFromTemplateDialog(
    draft: CreateTableFromTemplateDraft,
    labGroups: List<LabGroupEntity>,
    viewModel: MetadataTablesBrowserViewModel
) {
    var templateMenuOpen by remember { mutableStateOf(false) }
    var labGroupMenuOpen by remember { mutableStateOf(false) }
    val templateName = viewModel.availableTemplates.firstOrNull { it.id == draft.templateId }?.name
    AlertDialog(
        onDismissRequest = viewModel::cancelCreateFromTemplate,
        title = { Text("New Table from Template") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Box {
                    OutlinedButton(
                        onClick = { templateMenuOpen = true },
                        modifier = Modifier.fillMaxWidth().testTag("createTableTemplatePicker")
                    ) { Text("Template: ${templateName ?: "Choose…"}") }
                    DropdownMenu(expanded = templateMenuOpen, onDismissRequest = { templateMenuOpen = false }) {
                        viewModel.availableTemplates.forEach { template ->
                            DropdownMenuItem(
                                text = { Text(template.name) },
                                onClick = { templateMenuOpen = false; viewModel.updateCreateDraft { it.copy(templateId = template.id) } },
                                modifier = Modifier.testTag("createTableTemplateOption_${template.id}")
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { value -> viewModel.updateCreateDraft { it.copy(name = value) } },
                    label = { Text("Table Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("createTableNameField")
                )
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { value -> viewModel.updateCreateDraft { it.copy(description = value) } },
                    label = { Text("Description (optional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("createTableDescriptionField")
                )
                OutlinedTextField(
                    value = draft.sampleCount,
                    onValueChange = { value -> viewModel.updateCreateDraft { it.copy(sampleCount = value.filter(Char::isDigit)) } },
                    label = { Text("Number of Samples") },
                    singleLine = true,
                    isError = draft.sampleCountValue == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("createTableSampleCountField")
                )
                Box(modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { labGroupMenuOpen = true }, modifier = Modifier.testTag("createTableLabGroupPicker")) {
                        Text("Lab Group: ${labGroupName(labGroups, draft.labGroupId) ?: "None"}")
                    }
                    DropdownMenu(expanded = labGroupMenuOpen, onDismissRequest = { labGroupMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("None") },
                            onClick = { labGroupMenuOpen = false; viewModel.updateCreateDraft { it.copy(labGroupId = null) } }
                        )
                        labGroups.forEach { group ->
                            DropdownMenuItem(
                                text = { Text(group.name) },
                                onClick = { labGroupMenuOpen = false; viewModel.updateCreateDraft { it.copy(labGroupId = group.serverId) } }
                            )
                        }
                    }
                }
                Text(
                    "The new table starts with the template's columns.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::createFromTemplate,
                enabled = draft.canCreate && !viewModel.isCreatingTable,
                modifier = Modifier.testTag("confirmCreateTableButton")
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = viewModel::cancelCreateFromTemplate) { Text("Cancel") } }
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}
