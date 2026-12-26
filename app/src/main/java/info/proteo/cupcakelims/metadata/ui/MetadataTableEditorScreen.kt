package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetadataTableEditorScreen(
    jobClientId: String,
    onBack: () -> Unit,
    viewModel: MetadataTableEditorViewModel = hiltViewModel<MetadataTableEditorViewModel, MetadataTableEditorViewModel.Factory>(
        key = "metadata_editor_$jobClientId",
        creationCallback = { factory -> factory.create(jobClientId) }
    )
) {
    val job by viewModel.job.collectAsState()
    TutorialScreenEffect("metadataTableEditor:${jobClientId.lowercase()}")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(job?.metadataTableName?.takeIf { it.isNotBlank() } ?: "Metadata Table")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val current = job
                    val jobEditable = isEditableInContext(current?.serverId)
                    if (current?.metadataTableId != null) {
                        if (viewModel.canEditMetadata && jobEditable) {
                            IconButton(
                                onClick = viewModel::openRemoveSamplesDialog,
                                modifier = Modifier.testTag("removeSamplesButton")
                            ) {
                                Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove samples")
                            }
                            IconButton(
                                onClick = viewModel::openShareDialog,
                                modifier = Modifier.testTag("shareMetadataTableButton")
                            ) {
                                Icon(Icons.Outlined.Link, contentDescription = "Share table")
                            }
                        }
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
                }
            )
        }
    ) { padding ->
        val current = job ?: return@Scaffold
        val jobEditable = isEditableInContext(current.serverId)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (current.serverId != null) {
                RestoredReadOnlyNotice(kind = "job", modifier = Modifier.padding(bottom = 8.dp))
            }
            if (current.metadataTableId == null) {
                Text(
                    "This job does not have a metadata table yet.",
                    color = MaterialTheme.colorScheme.secondary
                )
            } else {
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
                        modifier = Modifier.fillMaxWidth().testTag("removeSamplesIndicesField")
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
                                .testTag("addColumnSchemaOption_$schema")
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
                                    .clickable(onClickLabel = "Copy share link") {
                                        clipboardManager.setText(AnnotatedString(viewModel.shareLink ?: viewModel.shareToken.orEmpty()))
                                    }
                                    .testTag("copyShareLinkButton")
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
