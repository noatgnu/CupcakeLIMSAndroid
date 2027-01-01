package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.data.COLUMN_TEMPLATE_MIN_QUERY_LENGTH
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDto
import info.proteo.cupcakelims.metadata.data.FavouriteScope
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataValueSuggestion
import info.proteo.cupcakelims.metadata.data.StaffOnlyFilter
import info.proteo.cupcakelims.metadata.data.canEditMetadataColumn
import info.proteo.cupcakelims.metadata.data.filterByStaffOnly
import info.proteo.cupcakelims.metadata.data.groupSubtitle
import info.proteo.cupcakelims.metadata.data.valueWrittenWhenPicked
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ui.restored.isEditableInContext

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
    onDeleteField: (MetadataColumnDto) -> Unit,
    onColumnsChanged: () -> Unit = {},
    canEditStaffOnly: Boolean = true,
    findReplaceViewModel: FindReplaceViewModel = hiltViewModel()
) {
    val editable = canEdit && isEditableInContext(metadataTableId)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Metadata", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))

        if (metadataTableId == null) {
            Text("Metadata isn't available yet.", color = MaterialTheme.colorScheme.secondary)
        } else {
            errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }

            val allColumns = columns.filter { !it.hidden }.sortedBy { it.columnPosition }
            var staffOnlyFilter by remember { mutableStateOf(StaffOnlyFilter.ALL) }
            if (allColumns.any { it.staffOnly }) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    StaffOnlyFilter.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = staffOnlyFilter == option,
                            onClick = { staffOnlyFilter = option },
                            shape = SegmentedButtonDefaults.itemShape(index, StaffOnlyFilter.entries.size)
                        ) {
                            Text(
                                when (option) {
                                    StaffOnlyFilter.ALL -> "All"
                                    StaffOnlyFilter.USER -> "User"
                                    StaffOnlyFilter.STAFF -> "Staff"
                                }
                            )
                        }
                    }
                }
            }
            val visibleColumns = filterByStaffOnly(allColumns, staffOnlyFilter)
            if (!isLoading && visibleColumns.isEmpty() && errorMessage == null) {
                Text("No metadata fields.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            visibleColumns.forEach { column ->
                MetadataColumnRow(
                    column,
                    canEdit = canEditMetadataColumn(editable, column.readonly, column.staffOnly, canEditStaffOnly),
                    onClick = { onEditField(column) },
                    onDelete = { onDeleteField(column) },
                    onFindReplace = { findReplaceViewModel.open(column) }
                )
                HorizontalDivider()
            }

            if (editable) {
                Button(
                    onClick = onAddField,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Add Metadata Field")
                }
            }
        }
    }

    val findReplaceResult = findReplaceViewModel.resultMessage
    val findReplaceTarget = findReplaceViewModel.targetColumn
    if (findReplaceResult != null) {
        ReplaceCompleteDialog(
            message = findReplaceResult,
            onDismiss = findReplaceViewModel::dismissResult
        )
    } else if (findReplaceTarget != null) {
        FindReplaceDialog(
            columnLabel = findReplaceTarget.displayName ?: findReplaceTarget.name,
            oldValue = findReplaceViewModel.oldValue,
            newValue = findReplaceViewModel.newValue,
            updatePools = findReplaceViewModel.updatePools,
            canApply = findReplaceViewModel.canApply,
            isApplying = findReplaceViewModel.isApplying,
            errorMessage = findReplaceViewModel.errorMessage,
            onOldValueChange = findReplaceViewModel::onOldValueChange,
            onNewValueChange = findReplaceViewModel::onNewValueChange,
            onUpdatePoolsChange = findReplaceViewModel::onUpdatePoolsChange,
            onDismiss = findReplaceViewModel::dismiss,
            onApply = { findReplaceViewModel.apply(onColumnsChanged) }
        )
    }
}

@Composable
private fun MetadataColumnRow(
    column: MetadataColumnDto,
    canEdit: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onFindReplace: () -> Unit
) {
    val rowActions = buildList {
        if (canEdit) {
            add(CustomAccessibilityAction("Edit value") { onClick(); true })
            add(CustomAccessibilityAction("Find & Replace") { onFindReplace(); true })
            add(CustomAccessibilityAction("Delete") { onDelete(); true })
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (canEdit) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics {
                if (rowActions.isNotEmpty()) {
                    customActions = rowActions
                }
            }
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(column.displayName ?: column.name)
            column.value?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = MaterialTheme.colorScheme.secondary)
            }
            if (column.staffOnly) {
                Text(
                    "Staff only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.testTag("staffOnlyBadge_${column.name}")
                )
            }
        }
        if (canEdit) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.testTag("metadataColumnMenu_${column.name}")
                ) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "Actions for ${column.displayName ?: column.name}"
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Find & Replace") },
                        leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) },
                        onClick = { menuOpen = false; onFindReplace() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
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
    onSelectColumnTemplate: (Long) -> Unit = {},
    groupedColumnTemplates: List<GroupedColumnTemplateDto> = emptyList(),
    isOfflineTemplateResults: Boolean = false,
    onSelectColumnTemplateGroup: (GroupedColumnTemplateDto) -> Unit = {},
    valueSuggestions: List<MetadataValueSuggestion> = emptyList(),
    isLoadingValueSuggestions: Boolean = false,
    onSelectValueSuggestion: (MetadataValueSuggestion) -> Unit = {}
) {
    var typeMenuExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Metadata Field") },
        text = {
            Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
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
                    OntologyValueSuggestionsList(
                        suggestions = valueSuggestions,
                        isLoading = isLoadingValueSuggestions,
                        onSelect = onSelectValueSuggestion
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
                    if (isOfflineTemplateResults) {
                        Text(
                            "Offline results",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        if (!isLoadingColumnTemplates && columnTemplates.isEmpty() && groupedColumnTemplates.isEmpty()) {
                            Text(
                                if (columnTemplateSearch.length < COLUMN_TEMPLATE_MIN_QUERY_LENGTH) {
                                    "Type at least 3 characters to search."
                                } else {
                                    "No column templates found."
                                },
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        groupedColumnTemplates.forEach { group ->
                            ListItem(
                                headlineContent = { Text(group.columnName) },
                                supportingContent = { Text(groupSubtitle(group)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectColumnTemplateGroup(group) }
                                    .testTag("columnTemplateGroup_${group.columnName}")
                            )
                            HorizontalDivider()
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
    onDismiss: () -> Unit,
    suggestions: List<MetadataValueSuggestion> = emptyList(),
    isLoadingSuggestions: Boolean = false,
    showMatchTypePicker: Boolean = false,
    matchType: OntologyMatchType = OntologyMatchType.CONTAINS,
    onMatchTypeChange: (OntologyMatchType) -> Unit = {},
    onSelectSuggestion: (MetadataValueSuggestion) -> Unit = {},
    projectSessionValues: List<String> = emptyList(),
    projectHistoryValues: List<String> = emptyList(),
    editingRangeLabel: String? = null,
    validationWarning: String? = null,
    allowedValues: List<String> = emptyList(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel()
) {
    LaunchedEffect(column.id) { favouritesViewModel.open(column) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(column.displayName ?: column.name) },
        text = {
            Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                Text(column.type, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 4.dp))
                editingRangeLabel?.let { range ->
                    Text(
                        "Editing $range",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = { Text("Value") },
                    enabled = !column.readonly,
                    modifier = Modifier.fillMaxWidth()
                )
                validationWarning?.let { warning ->
                    Text(
                        warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp).testTag("metadataValueValidationWarning")
                    )
                }
                if (allowedValues.isNotEmpty() && !column.readonly) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
                    ) {
                        allowedValues.take(5).forEach { option ->
                            TextButton(onClick = { onValueChange(option) }) {
                                Text(option)
                            }
                        }
                    }
                }
                if (showMatchTypePicker && !column.readonly) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        OntologyMatchType.entries.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = matchType == option,
                                onClick = { onMatchTypeChange(option) },
                                shape = SegmentedButtonDefaults.itemShape(index, OntologyMatchType.entries.size)
                            ) {
                                Text(if (option == OntologyMatchType.CONTAINS) "Contains" else "Starts With")
                            }
                        }
                    }
                }
                OntologyValueSuggestionsList(
                    suggestions = suggestions,
                    isLoading = isLoadingSuggestions,
                    onSelect = onSelectSuggestion
                )
                if (!column.readonly) {
                    if (projectSessionValues.isNotEmpty()) {
                        Text("Project Session Annotations", style = MaterialTheme.typography.titleSmall)
                        projectSessionValues.forEach { suggestion ->
                            TextButton(onClick = { onValueChange(suggestion) }) { Text(suggestion) }
                        }
                    }
                    if (projectHistoryValues.isNotEmpty()) {
                        Text("Project History", style = MaterialTheme.typography.titleSmall)
                        projectHistoryValues.forEach { suggestion ->
                            TextButton(onClick = { onValueChange(suggestion) }) { Text(suggestion) }
                        }
                    }
                    FavouritesSection(
                        viewModel = favouritesViewModel,
                        currentValue = value,
                        onSelectFavourite = onValueChange
                    )
                }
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

@Composable
private fun FavouritesSection(
    viewModel: FavouritesViewModel,
    currentValue: String,
    onSelectFavourite: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
        Text("Favourites", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            FavouriteScope.entries.forEachIndexed { index, scope ->
                SegmentedButton(
                    selected = viewModel.selectedScope == scope,
                    onClick = { viewModel.onScopeChange(scope) },
                    shape = SegmentedButtonDefaults.itemShape(index, FavouriteScope.entries.size),
                    modifier = Modifier.testTag("favouriteScope_${scope.name}")
                ) {
                    Text(
                        when (scope) {
                            FavouriteScope.PERSONAL -> "Personal"
                            FavouriteScope.LAB_GROUP -> "Lab Group"
                            FavouriteScope.GLOBAL -> "Global"
                        }
                    )
                }
            }
        }
        if (viewModel.selectedScope == FavouriteScope.LAB_GROUP && viewModel.labGroups.size > 1) {
            var labGroupMenuOpen by remember { mutableStateOf(false) }
            val selectedLabGroupName = viewModel.labGroups.firstOrNull { it.serverId == viewModel.selectedLabGroupId }?.name
                ?: "Choose a lab group"
            Box(modifier = Modifier.padding(bottom = 8.dp)) {
                TextButton(
                    onClick = { labGroupMenuOpen = true },
                    modifier = Modifier.testTag("favouriteLabGroupPicker")
                ) {
                    Text(selectedLabGroupName)
                }
                DropdownMenu(expanded = labGroupMenuOpen, onDismissRequest = { labGroupMenuOpen = false }) {
                    viewModel.labGroups.forEach { labGroup ->
                        DropdownMenuItem(
                            text = { Text(labGroup.name) },
                            onClick = { labGroupMenuOpen = false; viewModel.onLabGroupChange(labGroup.serverId) }
                        )
                    }
                }
            }
        }
        val favourites = viewModel.favouritesFor(viewModel.selectedScope)
        if (favourites.size > 5) {
            OutlinedTextField(
                value = viewModel.searchText,
                onValueChange = viewModel::onSearchTextChange,
                label = { Text("Filter") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
        }
        val filtered = if (viewModel.searchText.isBlank()) {
            favourites
        } else {
            favourites.filter {
                (it.displayValue ?: it.value ?: "").contains(viewModel.searchText, ignoreCase = true)
            }
        }
        if (favourites.isEmpty()) {
            Text("None yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        } else if (filtered.isEmpty()) {
            Text(
                "No matches for \"${viewModel.searchText}\"",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        } else {
            Column(modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                filtered.forEach { favourite ->
                    FavouriteRow(favourite, onClick = { onSelectFavourite(favourite.valueWrittenWhenPicked()) })
                }
            }
        }
        OutlinedTextField(
            value = viewModel.displayNameOverride,
            onValueChange = viewModel::onDisplayNameChange,
            label = { Text("Display Name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("favouriteDisplayNameField")
        )
        val canAdd = currentValue.isNotBlank() &&
            !viewModel.isSaving &&
            (viewModel.selectedScope != FavouriteScope.LAB_GROUP || viewModel.selectedLabGroupId != null)
        TextButton(
            onClick = { viewModel.addToFavourites(currentValue) {} },
            enabled = canAdd,
            modifier = Modifier.testTag("addFavourite_${viewModel.selectedScope.name}")
        ) {
            Text("Add Current Value")
        }
        viewModel.errorMessage?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FavouriteRow(favourite: FavouriteMetadataOptionDto, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(favourite.displayValue ?: favourite.value ?: "") },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("favouriteRow_${favourite.id}")
    )
}

@Composable
private fun OntologyValueSuggestionsList(
    suggestions: List<MetadataValueSuggestion>,
    isLoading: Boolean,
    onSelect: (MetadataValueSuggestion) -> Unit
) {
    if (isLoading) {
        CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
    }
    if (suggestions.isNotEmpty()) {
        Text(
            "Suggestions",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        Column(modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
            suggestions.forEach { suggestion ->
                val subtitle = listOfNotNull(suggestion.accession, suggestion.description).joinToString(" · ")
                ListItem(
                    headlineContent = { Text(suggestion.displayName) },
                    supportingContent = if (subtitle.isNotEmpty()) {
                        { Text(subtitle, color = MaterialTheme.colorScheme.secondary) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(suggestion) }
                        .testTag("ontologySuggestionRow_${suggestion.displayName}")
                )
                HorizontalDivider()
            }
        }
    }
}
