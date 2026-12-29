package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.NewTableTemplateDraft
import info.proteo.cupcakelims.ontology.data.SdrfSchema
import info.proteo.cupcakelims.ui.search.ListSearchField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableTemplatesScreen(
    onBack: () -> Unit,
    onOpenTemplate: (Long) -> Unit,
    viewModel: TableTemplatesViewModel = hiltViewModel()
) {
    val labGroups by viewModel.labGroups.collectAsState()

    LaunchedEffect(Unit) { viewModel.reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Table Templates") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = viewModel::openNewTemplate, modifier = Modifier.testTag("newTableTemplateButton")) {
                        Icon(Icons.Outlined.Add, contentDescription = "New template")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                item {
                    ListSearchField(
                        value = viewModel.search,
                        onValueChange = viewModel::onSearchChange,
                        placeholder = "Search templates",
                        testTag = "tableTemplateSearchField"
                    )
                }
                val visible = viewModel.visibleTemplates
                when {
                    viewModel.isLoading && viewModel.templates.isEmpty() -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    viewModel.templates.isEmpty() -> item {
                        Text("No metadata table templates you can manage yet.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    visible.isEmpty() -> item {
                        Text("No templates match \"${viewModel.search}\".", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        item {
                            Text(
                                "My Templates (${visible.size})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(visible, key = { it.id }) { template ->
                            TableTemplateRow(
                                template = template,
                                onOpen = { onOpenTemplate(template.id) },
                                onDuplicate = { viewModel.duplicate(template) },
                                onDelete = { viewModel.requestDelete(template) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    viewModel.newDraft?.let { draft ->
        NewTableTemplateDialog(
            draft = draft,
            labGroups = labGroups,
            schemas = viewModel.schemas,
            isCreating = viewModel.isCreating,
            onChange = viewModel::updateNewTemplate,
            onCreate = { viewModel.createTemplate(onOpenTemplate) },
            onDismiss = viewModel::dismissNewTemplate
        )
    }
    viewModel.pendingDeletion?.let { template ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Delete \"${template.name}\"?") },
            text = { Text("The template and its columns are removed from the server. Tables already made from it keep their columns.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete, modifier = Modifier.testTag("confirmDeleteTableTemplateButton")) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text("Cancel") } }
        )
    }
    TemplateErrorDialog(viewModel.errorTitle, viewModel.errorMessage, viewModel::dismissError)
}

@Composable
private fun TableTemplateRow(template: MetadataTableTemplateDto, onOpen: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, top = 10.dp, bottom = 10.dp).testTag("tableTemplateRow_${template.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(template.name, style = MaterialTheme.typography.bodyLarge)
            val columnsText = if (template.columnCount == 1) "1 column" else "${template.columnCount} columns"
            Text(
                listOf(columnsText, template.schemaNames.joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("tableTemplateActions_${template.name}")) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Actions for ${template.name}")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    onClick = { menuOpen = false; onDuplicate() },
                    modifier = Modifier.testTag("duplicateTableTemplateMenuButton_${template.name}")
                )
                if (template.canDelete) {
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                        modifier = Modifier.testTag("deleteTableTemplateMenuButton_${template.name}")
                    )
                }
            }
        }
    }
}

@Composable
private fun NewTableTemplateDialog(
    draft: NewTableTemplateDraft,
    labGroups: List<LabGroupEntity>,
    schemas: List<SdrfSchema>,
    isCreating: Boolean,
    onChange: ((NewTableTemplateDraft) -> NewTableTemplateDraft) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Template") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf(false to "Blank", true to "From Schema").forEachIndexed { index, (fromSchemas, label) ->
                        SegmentedButton(
                            selected = draft.fromSchemas == fromSchemas,
                            onClick = { onChange { it.copy(fromSchemas = fromSchemas) } },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                            modifier = Modifier.testTag("templateStartingPoint_${if (fromSchemas) "schema" else "blank"}")
                        ) { Text(label) }
                    }
                }
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { value -> onChange { it.copy(name = value) } },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("newTemplateNameField")
                )
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { value -> onChange { it.copy(description = value) } },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth().testTag("newTemplateDescriptionField")
                )
                TemplateChoiceMenu(
                    label = "Lab Group",
                    selected = labGroups.firstOrNull { it.serverId == draft.labGroupId }?.name ?: "None (private)",
                    options = listOf<Pair<String, Long?>>("None (private)" to null) + labGroups.map { it.name to it.serverId },
                    tag = "newTemplateLabGroupMenu",
                    onSelect = { id -> onChange { it.copy(labGroupId = id) } }
                )
                if (draft.fromSchemas) {
                    if (schemas.isEmpty()) {
                        Text(
                            "No schemas on this device yet. Import \"SDRF Schemas\" in Offline Ontology Data first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        OutlinedTextField(
                            value = draft.schemaSearch,
                            onValueChange = { value -> onChange { it.copy(schemaSearch = value) } },
                            label = { Text("Search schemas") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("schemaSearchField")
                        )
                        draft.visibleSchemas(schemas).forEach { schema ->
                            val selected = schema.name in draft.selectedSchemas
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable {
                                        onChange { it.copy(selectedSchemas = if (selected) it.selectedSchemas - schema.name else it.selectedSchemas + schema.name) }
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("templateSchemaRow_${schema.name}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(schema.label)
                                    schema.description?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (selected) Icon(Icons.Outlined.Check, contentDescription = "Selected")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCreate, enabled = draft.canCreate && !isCreating, modifier = Modifier.testTag("createTemplateButton")) {
                Text(if (isCreating) "Creating…" else "Create")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
