package info.proteo.cupcakelims.instrument.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ManageAccounts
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.MaintenanceLogDto
import info.proteo.cupcakelims.metadata.ui.AddMetadataFieldDialog
import info.proteo.cupcakelims.metadata.ui.EditMetadataValueDialog
import info.proteo.cupcakelims.metadata.ui.MetadataFieldsSection
import info.proteo.cupcakelims.storage.data.CupcakeNDEFCodec
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.ui.BindNFCTagDialog
import info.proteo.cupcakelims.storage.ui.QRLabelExportDialog
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentDetailScreen(
    serverId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    viewModel: InstrumentDetailViewModel = hiltViewModel<InstrumentDetailViewModel, InstrumentDetailViewModel.Factory>(
        key = serverId.toString(),
        creationCallback = { factory -> factory.create(serverId) }
    )
) {
    val management = hiltViewModel<InstrumentManagementViewModel, InstrumentManagementViewModel.Factory>(
        key = "instrument-management-$serverId",
        creationCallback = { factory -> factory.create(serverId) }
    )
    var showAccessDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val instrument by viewModel.instrument.collectAsState()
    val bookings by viewModel.bookings.collectAsState()
    var showQrLabelDialog by remember { mutableStateOf(false) }
    var showNfcWriteDialog by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
    val isoParseFormat = remember {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }

    TutorialScreenEffect("instrumentDetail:$serverId")

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(instrument?.name ?: "Instrument") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (instrument?.missingSince != null) return@TopAppBar
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Instrument Link", viewModel.shareUrl()))
                        scope.launch { snackbarHostState.showSnackbar("Share link copied to clipboard") }
                    }) {
                        Icon(Icons.Outlined.Link, contentDescription = "Copy share link")
                    }
                    IconButton(onClick = { showQrLabelDialog = true }) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = "Export QR label")
                    }
                    if (viewModel.nfcController.isNfcAvailable) {
                        IconButton(onClick = { showNfcWriteDialog = true }) {
                            Icon(Icons.Outlined.Nfc, contentDescription = "Write NFC tag")
                        }
                    }
                    IconButton(onClick = management::openFiles, modifier = Modifier.testTag("instrumentFilesButton")) {
                        Icon(Icons.Outlined.Folder, contentDescription = "Files")
                    }
                    if (management.canManageAccess) {
                        IconButton(onClick = { showAccessDialog = true }, modifier = Modifier.testTag("instrumentAccessButton")) {
                            Icon(Icons.Outlined.ManageAccounts, contentDescription = "Manage access")
                        }
                    }
                    IconButton(onClick = { onEdit(viewModel.serverId) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit")
                    }
                }
            )
        }
    ) { padding ->
        val current = instrument ?: return@Scaffold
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
            if (current.missingSince != null) {
                MissingResourceBadge(
                    kind = "Instrument",
                    name = current.name,
                    modifier = Modifier.padding(bottom = 12.dp).testTag("instrumentMissing"),
                    lookup = viewModel::lookupDeletion
                )
            }
            current.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(
                if (current.enabled) "Enabled" else "Disabled",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                if (current.acceptsBookings) "Accepts Bookings" else "Does not accept bookings",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            if (current.maintenanceOverdue) {
                Text(
                    "Maintenance overdue",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Bookings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            if (bookings.isEmpty()) {
                Text("No existing bookings.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            bookings.forEach { booking ->
                BookingRow(booking, dateFormat)
                HorizontalDivider()
            }
            Button(
                onClick = viewModel::openBookingDialog,
                enabled = viewModel.canBook(current),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("Book")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Maintenance", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            viewModel.maintenanceListErrorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (!viewModel.isLoadingMaintenanceLogs && viewModel.maintenanceLogs.isEmpty()) {
                Text("No maintenance logs.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            viewModel.maintenanceLogs.forEach { log ->
                MaintenanceLogRow(
                    log,
                    dateFormat,
                    isoParseFormat,
                    onComplete = { viewModel.completeLog(log.id) },
                    onAttachments = { management.openAttachments(log.id) }
                )
                HorizontalDivider()
            }
            Button(
                onClick = viewModel::openLogDialog,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("Log Maintenance")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SupportInformationSection(management)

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
                onColumnsChanged = viewModel::refreshMetadata
            )
        }
        }
    }

    SupportInformationDialog(management)
    ContactDialog(management)
    MaintenanceAttachmentsDialog(
        management,
        title = viewModel.maintenanceLogs.firstOrNull { it.id == management.openLogId }
            ?.let { log -> log.maintenanceDescription?.takeIf { it.isNotBlank() } ?: "Maintenance" } ?: "Maintenance"
    )
    InstrumentFilesDialog(management, instrumentName = instrument?.name ?: "Instrument")
    if (showAccessDialog) {
        InstrumentAccessDialog(management, onDismiss = { showAccessDialog = false })
    }

    if (showQrLabelDialog) {
        val name = instrument?.name ?: "Instrument"
        QRLabelExportDialog(
            documentTitle = "QR Label: $name",
            filenameBase = "instrument_${viewModel.serverId}_$name",
            specsBuilder = { mode ->
                listOf(
                    CupcakeQRLabelSpec.forInstrument(
                        name = name,
                        serverId = viewModel.serverId,
                        description = instrument?.description,
                        serverBaseUrl = viewModel.serverBaseUrl(),
                        mode = mode
                    )
                )
            },
            onDismiss = { showQrLabelDialog = false }
        )
    }

    if (showNfcWriteDialog) {
        val name = instrument?.name ?: "Instrument"
        BindNFCTagDialog(
            entityDescription = name,
            nfcController = viewModel.nfcController,
            uriBuilder = { mode ->
                CupcakeNDEFCodec.uriForInstrument(
                    serverId = viewModel.serverId,
                    serverBaseUrl = viewModel.serverBaseUrl(),
                    mode = mode
                )
            },
            onDismiss = { showNfcWriteDialog = false }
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

    if (viewModel.showBookingDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissBookingDialog,
            title = { Text("Book Instrument") },
            text = {
                Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                    DateTimePickerButton(
                        label = "Start Time",
                        valueMillis = viewModel.bookingStartTime,
                        onValueChange = viewModel::onBookingStartTimeChange
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("In Progress (no end time yet)", modifier = Modifier.padding(top = 12.dp))
                        Switch(checked = viewModel.bookingIsInProgress, onCheckedChange = viewModel::onBookingIsInProgressChange)
                    }
                    if (!viewModel.bookingIsInProgress) {
                        DateTimePickerButton(
                            label = "End Time",
                            valueMillis = viewModel.bookingEndTime,
                            onValueChange = viewModel::onBookingEndTimeChange
                        )
                    }
                    OutlinedTextField(
                        value = viewModel.bookingDescription,
                        onValueChange = viewModel::onBookingDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("Maintenance", modifier = Modifier.padding(top = 12.dp))
                        Switch(checked = viewModel.bookingMaintenance, onCheckedChange = viewModel::onBookingMaintenanceChange)
                    }
                    viewModel.bookingErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveBooking,
                    enabled = viewModel.canSaveBooking && !viewModel.isSavingBooking
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissBookingDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showLogDialog) {
        var typeMenuExpanded by remember { mutableStateOf(false) }
        var statusMenuExpanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = viewModel::dismissLogDialog,
            title = { Text("Log Maintenance") },
            text = {
                Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                    DateTimePickerButton(
                        label = "Date",
                        valueMillis = viewModel.logDate,
                        onValueChange = viewModel::onLogDateChange
                    )
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Text("Type", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { typeMenuExpanded = true }) {
                            Text(viewModel.logType.replaceFirstChar { it.uppercase() })
                        }
                        DropdownMenu(expanded = typeMenuExpanded, onDismissRequest = { typeMenuExpanded = false }) {
                            MAINTENANCE_TYPE_OPTIONS.forEach { type ->
                                DropdownMenuItem(
                                    text = { Text(type.replaceFirstChar { it.uppercase() }) },
                                    onClick = { viewModel.onLogTypeChange(type); typeMenuExpanded = false }
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Text("Status", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { statusMenuExpanded = true }) {
                            Text(viewModel.logStatus.replace('_', ' ').replaceFirstChar { it.uppercase() })
                        }
                        DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                            MAINTENANCE_STATUS_OPTIONS.forEach { status ->
                                DropdownMenuItem(
                                    text = { Text(status.replace('_', ' ').replaceFirstChar { it.uppercase() }) },
                                    onClick = { viewModel.onLogStatusChange(status); statusMenuExpanded = false }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = viewModel.logDescription,
                        onValueChange = viewModel::onLogDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    OutlinedTextField(
                        value = viewModel.logNotes,
                        onValueChange = viewModel::onLogNotesChange,
                        label = { Text("Notes") },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    viewModel.logErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveMaintenanceLog,
                    enabled = !viewModel.isSavingLog
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLogDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BookingRow(booking: BookingEntity, dateFormat: SimpleDateFormat) {
    val timeRange = if (booking.timeEnded != null) {
        "${dateFormat.format(booking.timeStarted)} – ${dateFormat.format(booking.timeEnded)}"
    } else {
        "${dateFormat.format(booking.timeStarted)} – In Progress"
    }
    val tags = buildString {
        if (booking.maintenance) append(" · Maintenance")
        append(if (booking.approved) " · Approved" else " · Pending")
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(booking.description)
        Text("$timeRange$tags", color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
private fun MaintenanceLogRow(
    log: MaintenanceLogDto,
    dateFormat: SimpleDateFormat,
    isoParseFormat: SimpleDateFormat,
    onComplete: () -> Unit,
    onAttachments: () -> Unit
) {
    val title = log.maintenanceDescription?.takeIf { it.isNotBlank() } ?: log.maintenanceType.replaceFirstChar { it.uppercase() }
    val dateLabel = log.maintenanceDate?.let {
        try {
            dateFormat.format(isoParseFormat.parse(it)!!)
        } catch (e: Exception) {
            it
        }
    } ?: "No date"
    val statusLabel = log.status.replace('_', ' ').replaceFirstChar { it.uppercase() }

    val logActions = buildList {
        add(CustomAccessibilityAction("Notes and files") { onAttachments(); true })
        if (log.status != "completed") {
            add(CustomAccessibilityAction("Complete") { onComplete(); true })
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                if (logActions.isNotEmpty()) {
                    customActions = logActions
                }
            }
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title)
            Text("$dateLabel · $statusLabel", color = MaterialTheme.colorScheme.secondary)
        }
        TextButton(onClick = onAttachments, modifier = Modifier.testTag("maintenanceLogFiles_${log.id}")) { Text("Notes & Files") }
        if (log.status != "completed") {
            TextButton(onClick = onComplete) { Text("Complete") }
        }
    }
}
