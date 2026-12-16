package info.proteo.cupcakelims.job.ui

import info.proteo.cupcakelims.ui.restored.isEditableInContext
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import androidx.compose.ui.platform.testTag
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import info.proteo.cupcakelims.project.ui.ProjectClientPicker
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.ui.AddMetadataFieldDialog
import info.proteo.cupcakelims.metadata.ui.AddOrEditSamplePoolDialog
import info.proteo.cupcakelims.metadata.ui.EditMetadataValueDialog
import info.proteo.cupcakelims.metadata.ui.MetadataFieldsSection
import info.proteo.cupcakelims.metadata.ui.SamplePoolsSection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    viewModel: JobDetailViewModel = hiltViewModel<JobDetailViewModel, JobDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val job by viewModel.job.collectAsState()
    val assignableLabGroups by viewModel.assignableLabGroups.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(job?.jobName?.takeIf { it.isNotBlank() } ?: "Job") },
                navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    } },
                actions = {
                    if (job?.metadataTableId != null) {
                        var exportMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { exportMenuOpen = true }, enabled = !viewModel.isExporting) {
                                Icon(Icons.Outlined.Download, contentDescription = "Export")
                            }
                            DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Export as Excel") },
                                    enabled = !viewModel.isExporting,
                                    onClick = { exportMenuOpen = false; viewModel.exportAsExcel() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as SDRF") },
                                    enabled = !viewModel.isExporting,
                                    onClick = { exportMenuOpen = false; viewModel.exportAsSdrf() }
                                )
                            }
                        }
                    }
                    val canCancel = job?.let { it.serverId != null && it.status !in listOf("completed", "cancelled") } == true &&
                        isEditableInContext(job?.serverId)
                    if (job != null) {
                        var overflowOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { overflowOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Cancel Job", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Cancel,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    enabled = canCancel,
                                    onClick = { overflowOpen = false; viewModel.openCancelDialog() }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        val current = job ?: return@Scaffold
        val jobEditable = isEditableInContext(current.serverId)
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (current.serverId != null) {
                RestoredReadOnlyNotice(kind = "job", modifier = Modifier.padding(bottom = 8.dp))
            }
            Text("Type: ${current.jobType.replaceFirstChar { it.uppercase() }}", modifier = Modifier.padding(bottom = 4.dp))
            Text(
                "Status: ${current.status.replace('_', ' ').replaceFirstChar { it.uppercase() }}",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val projects = viewModel.availableProjects.collectAsState().value
            ProjectClientPicker(
                projects = if (current.serverId == null) projects else projects.filter { it.serverId != null },
                selectedClientId = current.projectClientId
                    ?: current.projectId?.let { id -> projects.firstOrNull { it.serverId == id }?.clientId },
                onSelect = viewModel::assignProject
            )
            val projectMissing by viewModel.isProjectMissing.collectAsState()
            if (projectMissing) {
                MissingResourceBadge(
                    kind = "Project",
                    detail = "This job's project is no longer available to you. It may have been deleted, or you may no longer have access to it. Choose another project above to relink the job.",
                    modifier = Modifier.padding(bottom = 8.dp).testTag("jobMissingProject")
                )
            }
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
                    modifier = Modifier.padding(top = 8.dp)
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
                    onClick = viewModel::openLabGroupPicker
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
                        enabled = jobEditable
                    ) {
                        Text("Assign Staff")
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    if (current.metadataTableId == null) {
                        Text("Metadata Table", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        Button(
                            onClick = viewModel::openCreateTableDialog
                        ) {
                            Text("Create Metadata Table")
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Text(
                                "${current.metadataTableName ?: "Metadata Table"}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (viewModel.canEditMetadata && jobEditable) {
                                IconButton(
                                    onClick = viewModel::openRemoveSamplesDialog,
                                    modifier = Modifier.semantics { contentDescription = "removeSamplesButton" }
                                ) {
                                    Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove samples")
                                }
                                IconButton(
                                    onClick = viewModel::openShareDialog,
                                    modifier = Modifier.semantics { contentDescription = "shareMetadataTableButton" }
                                ) {
                                    Icon(Icons.Outlined.Link, contentDescription = "Share table")
                                }
                            }
                        }
                        MetadataFieldsSection(
                            metadataTableId = current.metadataTableId,
                            columns = viewModel.metadataColumns,
                            canEdit = viewModel.canEditMetadata && jobEditable,
                            isLoading = viewModel.isLoadingMetadata,
                            errorMessage = viewModel.metadataErrorMessage,
                            onAddField = viewModel::openAddFieldDialog,
                            onEditField = viewModel::openEditFieldDialog,
                            onDeleteField = viewModel::deleteMetadataField,
                            onColumnsChanged = viewModel::refreshMetadata,
                            canEditStaffOnly = current.canEditStaffOnlyColumns
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        SamplePoolsSection(
                            sampleCount = viewModel.metadataTableSampleCount,
                            pools = viewModel.samplePools,
                            canEdit = viewModel.canEditMetadata && jobEditable,
                            isLoading = viewModel.isLoadingSamplePools,
                            errorMessage = viewModel.samplePoolsErrorMessage,
                            onAddPool = viewModel::openAddPoolDialog,
                            onEditPool = viewModel::openEditPoolDialog,
                            onDeletePool = viewModel::deletePool
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                }
            }

            val canSubmit = current.serverId != null && current.status == "draft"

            Button(
                onClick = viewModel::submitJob,
                enabled = canSubmit && !viewModel.isSubmitting && jobEditable,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Text("Submit")
            }
        }
        }
    }

    viewModel.exportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExportMessage,
            title = { Text("Export") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissExportMessage) { Text("OK") }
            }
        )
    }

    if (viewModel.showRemoveSamplesDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveSamplesDialog,
            title = { Text("Remove Samples") },
            text = {
                Column {
                    Text(
                        "Enter sample numbers or ranges to remove, e.g. 1-3, 5.",
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = viewModel.removeSamplesText,
                        onValueChange = viewModel::onRemoveSamplesTextChange,
                        label = { Text("Sample Indices") },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "removeSamplesIndicesField" }
                    )
                    viewModel.removeSamplesErrorMessage?.let { message ->
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::removeSamples,
                    enabled = !viewModel.isRemovingSamples
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRemoveSamplesDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.removeSamplesResultMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveSamplesResult,
            title = { Text("Samples Removed") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissRemoveSamplesResult) { Text("OK") }
            }
        )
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
            onSelectColumnTemplate = viewModel::selectColumnTemplate,
            groupedColumnTemplates = viewModel.groupedColumnTemplates,
            isOfflineTemplateResults = viewModel.isOfflineTemplateResults,
            onSelectColumnTemplateGroup = viewModel::selectColumnTemplateGroup,
            valueSuggestions = viewModel.newFieldSuggestions,
            isLoadingValueSuggestions = viewModel.isLoadingNewFieldSuggestions,
            onSelectValueSuggestion = viewModel::selectNewFieldSuggestion
        )
    }

    viewModel.schemaPickerGroup?.let { group ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSchemaPicker,
            title = { Text("Choose a schema") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        group.columnName,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    group.schemas.forEach { schema ->
                        ListItem(
                            headlineContent = { Text(schema) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.chooseSchemaForGroup(schema) }
                                .semantics { contentDescription = "addColumnSchemaOption_${'$'}schema" }
                        )
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissSchemaPicker) { Text("Cancel") }
            }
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
            onDismiss = viewModel::dismissEditFieldDialog,
            suggestions = viewModel.editFieldSuggestions,
            isLoadingSuggestions = viewModel.isLoadingEditFieldSuggestions,
            showMatchTypePicker = viewModel.editFieldHasOntology,
            matchType = viewModel.editFieldMatchType,
            onMatchTypeChange = viewModel::onEditFieldMatchTypeChange,
            projectSessionValues = viewModel.editFieldProjectHistory.sessionAnnotationValues,
            projectHistoryValues = viewModel.editFieldProjectHistory.values.filterNot {
                it in viewModel.editFieldProjectHistory.sessionAnnotationValues
            },
            onSelectSuggestion = viewModel::selectEditFieldSuggestion
        )
    }

    if (viewModel.showPoolDialog) {
        AddOrEditSamplePoolDialog(
            sampleCount = viewModel.metadataTableSampleCount,
            isEditing = viewModel.editingPool != null,
            poolName = viewModel.poolName,
            onPoolNameChange = viewModel::onPoolNameChange,
            poolDescription = viewModel.poolDescription,
            onPoolDescriptionChange = viewModel::onPoolDescriptionChange,
            isReference = viewModel.poolIsReference,
            onIsReferenceChange = viewModel::onPoolIsReferenceChange,
            pooledOnlySamplesText = viewModel.pooledOnlySamplesText,
            onPooledOnlySamplesTextChange = viewModel::onPooledOnlySamplesTextChange,
            pooledAndIndependentSamplesText = viewModel.pooledAndIndependentSamplesText,
            onPooledAndIndependentSamplesTextChange = viewModel::onPooledAndIndependentSamplesTextChange,
            isSaving = viewModel.isSavingPool,
            canSave = viewModel.canSavePool,
            errorMessage = viewModel.poolDialogErrorMessage,
            onSave = viewModel::savePool,
            onDismiss = viewModel::dismissPoolDialog
        )
    }

    if (viewModel.isShowingShareDialog) {
        val clipboardManager = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = viewModel::dismissShareDialog,
            title = { Text("Share Table") },
            text = {
                Column {
                    when {
                        viewModel.isLoadingShareToken -> CircularProgressIndicator()
                        viewModel.shareToken != null -> {
                            Text(
                                viewModel.shareLink ?: viewModel.shareToken.orEmpty(),
                                modifier = Modifier
                                    .clickable { clipboardManager.setText(AnnotatedString(viewModel.shareLink ?: viewModel.shareToken.orEmpty())) }
                                    .semantics { contentDescription = "copyShareLinkButton" }
                            )
                            Text(
                                "Anyone with this link can view this table without signing in. They can't edit it. Tap the link to copy it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        else -> Text("Generate a read-only link anyone can open to view this table, without needing an account.")
                    }
                    viewModel.shareTokenErrorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                if (viewModel.shareToken != null) {
                    TextButton(
                        onClick = viewModel::revokeShareToken,
                        enabled = !viewModel.isRevokingShareToken
                    ) { Text("Revoke Link", color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(
                        onClick = viewModel::generateShareToken,
                        enabled = !viewModel.isGeneratingShareToken && !viewModel.isLoadingShareToken
                    ) { Text("Generate Link") }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissShareDialog) { Text("Done") }
            }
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
