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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.RemoveCircleOutline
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
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.ColumnTemplateDraft
import info.proteo.cupcakelims.metadata.data.ColumnTemplateShareDto
import info.proteo.cupcakelims.metadata.data.ColumnTemplateSort
import info.proteo.cupcakelims.metadata.data.MetadataColumnSettingsDraft
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.TEMPLATE_SHARE_LEVELS
import info.proteo.cupcakelims.metadata.data.TemplateVisibility
import info.proteo.cupcakelims.ui.search.ListSearchField

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ColumnTemplatesScreen(
    onBack: () -> Unit,
    viewModel: ColumnTemplatesViewModel = hiltViewModel()
) {
    val labGroups by viewModel.labGroups.collectAsState()
    val filters = viewModel.filters

    LaunchedEffect(Unit) { viewModel.reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Column Templates") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = viewModel::openNew, modifier = Modifier.testTag("newColumnTemplateButton")) {
                        Icon(Icons.Outlined.Add, contentDescription = "New column template")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        listOf(false to "My Templates", true to "Grouped").forEachIndexed { index, (grouped, label) ->
                            SegmentedButton(
                                selected = viewModel.groupedMode == grouped,
                                onClick = { viewModel.showGrouped(grouped) },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                modifier = Modifier.testTag(if (grouped) "columnTemplatesGroupedTab" else "columnTemplatesMineTab")
                            ) { Text(label) }
                        }
                    }
                }
                if (!viewModel.groupedMode) {
                    item {
                        ListSearchField(
                            value = filters.search,
                            onValueChange = { value -> viewModel.updateFilters { it.copy(search = value) } },
                            placeholder = "Search by name or column",
                            testTag = "columnTemplateSearchField"
                        )
                        FlowRow(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TemplateChoiceMenu(
                                label = "Lab Group",
                                selected = labGroups.firstOrNull { it.serverId == filters.labGroupId }?.name ?: "Any",
                                options = listOf<Pair<String, Long?>>("Any" to null) + labGroups.map { it.name to it.serverId },
                                tag = "columnTemplateLabGroupFilter",
                                onSelect = { id -> viewModel.updateFilters { it.copy(labGroupId = id) } }
                            )
                            TemplateChoiceMenu(
                                label = "Visibility",
                                selected = filters.visibility?.label ?: "All",
                                options = listOf<Pair<String, TemplateVisibility?>>("All" to null) + TemplateVisibility.entries.map { it.label to it },
                                tag = "columnTemplateVisibilityFilter",
                                onSelect = { value -> viewModel.updateFilters { it.copy(visibility = value) } }
                            )
                            TemplateChoiceMenu(
                                label = "Sort By",
                                selected = filters.sort.label,
                                options = ColumnTemplateSort.entries.map { it.label to it },
                                tag = "columnTemplateSortMenu",
                                onSelect = { value -> viewModel.updateFilters { it.copy(sort = value) } }
                            )
                            IconButton(onClick = { viewModel.updateFilters { it.copy(ascending = !it.ascending) } }) {
                                Icon(
                                    if (filters.ascending) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                                    contentDescription = if (filters.ascending) "Sort ascending" else "Sort descending"
                                )
                            }
                        }
                    }
                    val visible = viewModel.visibleTemplates
                    when {
                        viewModel.isLoading && viewModel.templates.isEmpty() -> item {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                        viewModel.templates.isEmpty() -> item { EmptyText("No column templates yet.") }
                        visible.isEmpty() -> item { EmptyText("No templates match these filters.") }
                        else -> {
                            item {
                                Text(
                                    "My Templates (${visible.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            items(visible, key = { it.id }) { template ->
                                ColumnTemplateRow(template, viewModel)
                                HorizontalDivider()
                            }
                        }
                    }
                } else {
                    item {
                        OutlinedTextField(
                            value = viewModel.groupSearch,
                            onValueChange = viewModel::onGroupSearchChange,
                            label = { Text("Column name (3+ characters)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("columnTemplateGroupSearchField")
                        )
                    }
                    if (viewModel.groupedResults.isEmpty()) {
                        item {
                            EmptyText(
                                if (viewModel.groupSearch.trim().length >= 3) "No matching columns found."
                                else "Type at least 3 characters to search across every schema."
                            )
                        }
                    }
                    viewModel.groupedResults.forEach { group ->
                        item(key = "group-${group.columnName}") {
                            val expanded = viewModel.expandedGroup == group.columnName
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleGroup(group) }.padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("columnTemplateGroup_${group.columnName}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(group.sampleTemplate?.name ?: group.columnName)
                                    Text(
                                        "${group.columnName} · ${group.schemaCount} schema${if (group.schemaCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                            }
                        }
                        if (viewModel.expandedGroup == group.columnName) {
                            if (viewModel.isLoadingVariants) {
                                item(key = "loading-${group.columnName}") { CircularProgressIndicator(modifier = Modifier.padding(start = 28.dp, top = 8.dp)) }
                            } else {
                                items(viewModel.expandedVariants, key = { "variant-${it.id}" }) { variant ->
                                    Box(modifier = Modifier.padding(start = 12.dp)) { ColumnTemplateRow(variant, viewModel) }
                                }
                            }
                        }
                        item(key = "divider-${group.columnName}") { HorizontalDivider() }
                    }
                }
            }
        }
    }

    viewModel.editDraft?.let { draft ->
        ColumnTemplateEditDialog(
            draft = draft,
            labGroups = labGroups,
            isSaving = viewModel.isSaving,
            onChange = viewModel::updateDraft,
            onSave = viewModel::saveDraft,
            onDismiss = viewModel::dismissDraft
        )
    }
    viewModel.pendingDeletion?.let { template ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Delete \"${template.name}\"?") },
            text = { Text("The column template is removed from the server for everyone it is shared with.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete, modifier = Modifier.testTag("confirmDeleteColumnTemplateButton")) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text("Cancel") } }
        )
    }
    viewModel.sharingTemplate?.let { template ->
        ColumnTemplateShareDialog(
            templateName = template.name,
            shares = viewModel.shares,
            isLoading = viewModel.isLoadingShares,
            userSearch = viewModel.userSearch,
            userResults = viewModel.userResults,
            onUserSearchChange = viewModel::onUserSearchChange,
            onShare = viewModel::share,
            onUnshare = viewModel::unshare,
            onDismiss = viewModel::dismissSharing
        )
    }
    TemplateErrorDialog(viewModel.errorTitle, viewModel.errorMessage, viewModel::dismissError)
}

@Composable
private fun EmptyText(text: String) {
    Text(text, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ColumnTemplateRow(template: MetadataColumnTemplateDto, viewModel: ColumnTemplatesViewModel) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = template.canEdit) { viewModel.openEdit(template) }
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp).testTag("columnTemplateRow_${template.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(template.name)
            Text(
                listOfNotNull(template.columnName, template.visibility, template.schemaName).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("columnTemplateActions_${template.name}")) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Actions for ${template.name}")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    onClick = { menuOpen = false; viewModel.duplicate(template) },
                    modifier = Modifier.testTag("duplicateColumnTemplateMenuButton_${template.name}")
                )
                if (template.canEdit) {
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                        onClick = { menuOpen = false; viewModel.openSharing(template) },
                        modifier = Modifier.testTag("shareColumnTemplateMenuButton_${template.name}")
                    )
                }
                if (template.canDelete) {
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; viewModel.requestDelete(template) },
                        modifier = Modifier.testTag("deleteColumnTemplateMenuButton_${template.name}")
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnTemplateEditDialog(
    draft: ColumnTemplateDraft,
    labGroups: List<LabGroupEntity>,
    isSaving: Boolean,
    onChange: ((ColumnTemplateDraft) -> ColumnTemplateDraft) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == null) "New Template" else "Edit Template") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Details", style = MaterialTheme.typography.titleSmall)
                DraftField("Name", draft.name, "columnTemplateNameField") { value -> onChange { it.copy(name = value) } }
                DraftField("Description", draft.description, "columnTemplateDescriptionField") { value -> onChange { it.copy(description = value) } }
                DraftField("Category", draft.category, "columnTemplateCategoryField") { value -> onChange { it.copy(category = value) } }
                DraftField("Tags (comma-separated)", draft.tags, "columnTemplateTagsField") { value -> onChange { it.copy(tags = value) } }
                Text("Column", style = MaterialTheme.typography.titleSmall)
                DraftField("Column Name (SDRF)", draft.columnName, "columnTemplateColumnNameField") { value -> onChange { it.copy(columnName = value) } }
                TemplateChoiceMenu(
                    label = "Type",
                    selected = draft.columnType,
                    options = (MetadataColumnSettingsDraft.COLUMN_TYPES + draft.columnType).distinct().map { it to it },
                    tag = "columnTemplateTypeMenu",
                    onSelect = { type -> onChange { it.copy(columnType = type) } }
                )
                DraftField("Default Position", draft.defaultPosition, "columnTemplateDefaultPositionField") { value ->
                    onChange { it.copy(defaultPosition = value.filter(Char::isDigit)) }
                }
                DraftField("Ontology Type", draft.ontologyType, "columnTemplateOntologyTypeField") { value -> onChange { it.copy(ontologyType = value) } }
                DraftField("Default Value", draft.defaultValue, "columnTemplateDefaultValueField") { value -> onChange { it.copy(defaultValue = value) } }
                Text("Options", style = MaterialTheme.typography.titleSmall)
                TemplateSwitchRow("Enable Typeahead", draft.enableTypeahead, "columnTemplateTypeaheadToggle") { value -> onChange { it.copy(enableTypeahead = value) } }
                TemplateSwitchRow("Not Available by Default", draft.notAvailable, "columnTemplateNotAvailableToggle") { value -> onChange { it.copy(notAvailable = value) } }
                TemplateSwitchRow("Excel Dropdown Validation", draft.excelValidation, "columnTemplateExcelValidationToggle") { value ->
                    onChange { it.copy(excelValidation = value) }
                }
                Text("Visibility", style = MaterialTheme.typography.titleSmall)
                TemplateVisibilityPicker(
                    visibility = draft.visibility,
                    labGroupId = draft.labGroupId,
                    labGroups = labGroups,
                    tagPrefix = "columnTemplate",
                    onVisibilityChange = { value -> onChange { it.copy(visibility = value) } },
                    onLabGroupChange = { value -> onChange { it.copy(labGroupId = value) } }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = draft.canSave && !isSaving, modifier = Modifier.testTag("saveColumnTemplateButton")) {
                Text(if (isSaving) "Saving…" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DraftField(label: String, value: String, tag: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(tag)
    )
}

@Composable
private fun ColumnTemplateShareDialog(
    templateName: String,
    shares: List<ColumnTemplateShareDto>,
    isLoading: Boolean,
    userSearch: String,
    userResults: List<UserDto>,
    onUserSearchChange: (String) -> Unit,
    onShare: (Long, String) -> Unit,
    onUnshare: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share \"$templateName\"") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Shared With", style = MaterialTheme.typography.titleSmall)
                if (shares.isEmpty()) {
                    Text(if (isLoading) "Loading…" else "Not shared with anyone yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shares.forEach { share ->
                    var levelMenuOpen by remember(share.id) { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("columnTemplateShare_${share.userUsername}")) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(share.userUsername)
                            Text(
                                TEMPLATE_SHARE_LEVELS.firstOrNull { it.first == share.permissionLevel }?.second ?: share.permissionLevel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(onClick = { levelMenuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Change permission for ${share.userUsername}")
                            }
                            DropdownMenu(expanded = levelMenuOpen, onDismissRequest = { levelMenuOpen = false }) {
                                TEMPLATE_SHARE_LEVELS.forEach { (value, label) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = { levelMenuOpen = false; onShare(share.user, value) })
                                }
                            }
                        }
                        IconButton(onClick = { onUnshare(share.user) }) {
                            Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Remove share for ${share.userUsername}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text("Add Person", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = userSearch,
                    onValueChange = onUserSearchChange,
                    label = { Text("Search users…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("columnTemplateShareUserSearchField")
                )
                userResults.forEach { user ->
                    Column(modifier = Modifier.fillMaxWidth().testTag("columnTemplateShareCandidate_${user.username}")) {
                        Text(user.username)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TEMPLATE_SHARE_LEVELS.forEach { (value, label) ->
                                TextButton(
                                    onClick = { onShare(user.id, value) },
                                    modifier = Modifier.testTag("shareColumnTemplateWith_${user.username}_$value")
                                ) { Text(label) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("columnTemplateShareDoneButton")) { Text("Done") } }
    )
}
