package info.proteo.cupcakelims.storage.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.ui.AddMetadataFieldDialog
import info.proteo.cupcakelims.metadata.ui.EditMetadataValueDialog
import info.proteo.cupcakelims.metadata.ui.MetadataFieldsSection
import info.proteo.cupcakelims.storage.data.CupcakeNDEFCodec
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import kotlinx.coroutines.launch

private fun accessSummaryText(reagent: StoredReagentEntity): String {
    if (!reagent.shareable) return "Private"
    if (reagent.accessAll) return "Everyone"
    val groups = CupcakeScanPayloadParser.parseIdCsv(reagent.accessLabGroupsCsv)
    val users = CupcakeScanPayloadParser.parseIdCsv(reagent.accessUsersCsv)
    val parts = buildList {
        if (groups.isNotEmpty()) add("${groups.size} lab group(s)")
        if (users.isNotEmpty()) add("${users.size} user(s)")
    }
    return if (parts.isEmpty()) "Shareable (Owner only)" else parts.joinToString(", ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoredReagentDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    viewModel: StoredReagentDetailViewModel = hiltViewModel<StoredReagentDetailViewModel, StoredReagentDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val reagent by viewModel.reagent.collectAsState()
    val actions by viewModel.actions.collectAsState()
    val allLocations by viewModel.allLocations.collectAsState()
    val labGroups by viewModel.labGroups.collectAsState()
    var showQrLabelDialog by remember { mutableStateOf(false) }
    var showNfcWriteDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    TutorialScreenEffect("storedReagentDetail:${clientId.lowercase()}")

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(reagent?.reagentName ?: "Reagent", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (reagent?.missingSince != null) return@TopAppBar
                    if (reagent != null && isEditableInContext(reagent?.serverId)) {
                        IconButton(onClick = viewModel::openEditDialog) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit reagent")
                        }
                        IconButton(onClick = viewModel::openAccessDialog) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Manage access")
                        }
                    }
                    if (reagent != null) {
                        if (reagent?.serverId != null) {
                            Box {
                                IconButton(onClick = { showMoreMenu = true }) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                                }
                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    viewModel.shareUrl?.let { link ->
                                        DropdownMenuItem(
                                            text = { Text("Copy Share Link") },
                                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(ClipData.newPlainText("Reagent Link", link))
                                                scope.launch { snackbarHostState.showSnackbar("Share link copied to clipboard") }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Print / Export QR Label") },
                                        leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            showQrLabelDialog = true
                                        }
                                    )
                                    if (viewModel.nfcController.isNfcAvailable) {
                                        DropdownMenuItem(
                                            text = { Text("Write NFC Tag") },
                                            leadingIcon = { Icon(Icons.Outlined.Nfc, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                showNfcWriteDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        val current = reagent ?: return@Scaffold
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
                    RestoredReadOnlyNotice(kind = "stored reagent", modifier = Modifier.padding(bottom = 12.dp))
                }
                if (current.missingSince != null) {
                    MissingResourceBadge(
                        kind = "Stored reagent",
                        name = current.reagentName,
                        modifier = Modifier.padding(bottom = 12.dp).testTag("storedReagentMissing"),
                        lookup = viewModel::lookupDeletion
                    )
                }
                current.pngBase64?.takeIf { it.isNotBlank() }?.let { encoded ->
                    Base64ImagePreview(
                        pngBase64 = encoded,
                        contentDescription = current.reagentName,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                viewModel.locationBreadcrumb?.takeIf { it.isNotBlank() }?.let { path ->
                    Text(
                        "Location: $path",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Text("Quantity: ${current.quantity} ${current.reagentUnit}", modifier = Modifier.padding(bottom = 4.dp))
                Text(
                    "Current Quantity: ${current.currentQuantity ?: current.quantity} ${current.reagentUnit}",
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                current.molecularWeight?.let { mw ->
                    Text("Molecular Weight: $mw g/mol", modifier = Modifier.padding(bottom = 4.dp))
                }
                current.barcode?.takeIf { it.isNotBlank() }?.let { code ->
                    Text(
                        "Barcode: $code",
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                current.expirationDate?.takeIf { it.isNotBlank() }?.let {
                    Text("Expires: $it", modifier = Modifier.padding(bottom = 4.dp))
                }
                current.lowStockThreshold?.let { threshold ->
                    Text("Low Stock Threshold: $threshold ${current.reagentUnit}", modifier = Modifier.padding(bottom = 4.dp))
                }
                Text(
                    "Access: ${accessSummaryText(current)}",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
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
                if (current.missingSince == null) {
                    Button(
                        onClick = viewModel::openActionDialog,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .tutorialAnchor("reagent.recordAction")
                    ) {
                        Text("Record Action")
                    }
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
                    onDeleteField = viewModel::deleteMetadataField,
                    onColumnsChanged = { current.serverId?.let(viewModel::refreshMetadata) }
                )

                if (current.serverId != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text("Documents", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                    if (viewModel.documents.isEmpty()) {
                        Text("No documents yet.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
                    } else {
                        viewModel.documents.forEach { doc ->
                            ListItem(
                                headlineContent = { Text(doc.annotationText ?: "Document #${doc.id}") },
                                supportingContent = { doc.folderName?.let { Text(it) } },
                                trailingContent = {
                                    if (isEditableInContext(doc.id)) {
                                        IconButton(onClick = { viewModel.deleteDocument(doc.id) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete document")
                                        }
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text("Notifications", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Low Stock Alerts")
                        Switch(
                            enabled = isEditableInContext(current.serverId),
                            checked = viewModel.subscription?.notifyOnLowStock ?: false,
                            onCheckedChange = { checked ->
                                viewModel.updateSubscription(checked, viewModel.subscription?.notifyOnExpiry ?: false)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Expiry Alerts")
                        Switch(
                            enabled = isEditableInContext(current.serverId),
                            checked = viewModel.subscription?.notifyOnExpiry ?: false,
                            onCheckedChange = { checked ->
                                viewModel.updateSubscription(viewModel.subscription?.notifyOnLowStock ?: false, checked)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showQrLabelDialog) {
        reagent?.let { current ->
            val serverId = current.serverId
            if (serverId != null) {
                val qtySummary = "${current.currentQuantity ?: current.quantity} ${current.reagentUnit}".trim()
                QRLabelExportDialog(
                    documentTitle = "QR Label: ${current.reagentName}",
                    filenameBase = "reagent_${serverId}_${current.reagentName}",
                    specsBuilder = { mode ->
                        listOf(
                            CupcakeQRLabelSpec.forStoredReagent(
                                name = current.reagentName,
                                serverId = serverId,
                                storageObjectServerId = current.storageLocationServerId,
                                storageLocationName = viewModel.locationBreadcrumb,
                                barcode = current.barcode,
                                quantitySummary = qtySummary,
                                serverBaseUrl = viewModel.serverBaseUrl,
                                mode = mode
                            )
                        )
                    },
                    onDismiss = { showQrLabelDialog = false }
                )
            }
        }
    }

    if (showNfcWriteDialog) {
        reagent?.let { current ->
            val serverId = current.serverId
            if (serverId != null) {
                BindNFCTagDialog(
                    entityDescription = current.reagentName,
                    nfcController = viewModel.nfcController,
                    uriBuilder = { mode ->
                        CupcakeNDEFCodec.uriForStoredReagent(
                            serverId = serverId,
                            storageObjectServerId = current.storageLocationServerId,
                            serverBaseUrl = viewModel.serverBaseUrl,
                            mode = mode
                        )
                    },
                    onDismiss = { showNfcWriteDialog = false }
                )
            }
        }
    }

    if (viewModel.showEditDialog) {
        reagent?.let { current ->
            EditStoredReagentDialog(
                reagent = current,
                allLocations = allLocations,
                isSaving = viewModel.isSavingEdit,
                errorMessage = viewModel.editErrorMessage,
                onSave = viewModel::saveEdits,
                onDelete = { viewModel.deleteReagent(onBack) },
                onDismiss = viewModel::dismissEditDialog
            )
        }
    }

    if (viewModel.showAccessDialog) {
        reagent?.let { current ->
            StoredReagentAccessDialog(
                reagent = current,
                labGroups = labGroups,
                searchedUsers = viewModel.searchedUsers,
                isSaving = viewModel.isSavingEdit,
                onSearchUsers = viewModel::searchUsers,
                onSave = viewModel::saveAccess,
                onDismiss = viewModel::dismissAccessDialog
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
                    viewModel.schemaPickerSchemas.forEach { schema ->
                        ListItem(
                            headlineContent = { Text(schema) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.chooseSchemaForGroup(schema) }
                                .testTag("addColumnSchemaOption_$schema")
                        )
                        HorizontalDivider()
                    }
                    if (viewModel.schemaPickerSchemas.size < group.schemas.size) {
                        TextButton(
                            onClick = viewModel::showAllSchemas,
                            modifier = Modifier.testTag("addColumnAnotherSchemaButton")
                        ) { Text("Another schema") }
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
            onSelectSuggestion = viewModel::selectEditFieldSuggestion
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
