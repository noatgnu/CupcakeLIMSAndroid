package info.proteo.cupcakelims.job.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocument
import info.proteo.cupcakelims.metadata.data.MetadataTableSummary
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.project.ui.ProjectClientPicker
import info.proteo.cupcakelims.session.ui.BookInstrumentAnnotationDialog
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    onOpenMetadataEditor: (String) -> Unit = {},
    onOpenPendingLocalSdrfEditor: (String) -> Unit = {},
    viewModel: JobDetailViewModel = hiltViewModel<JobDetailViewModel, JobDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val job by viewModel.job.collectAsState()
    val assignableLabGroups by viewModel.assignableLabGroups.collectAsState()
    val metadataSummary by viewModel.metadataSummary.collectAsState()
    val pendingLocalSdrf by viewModel.pendingLocalSdrf.collectAsState()
    TutorialScreenEffect("jobDetail:${clientId.lowercase()}")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(job?.jobName?.takeIf { it.isNotBlank() } ?: "Job") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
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
                val missingProjectName by viewModel.missingProjectName.collectAsState()
                if (projectMissing) {
                    MissingResourceBadge(
                        kind = "Project",
                        name = missingProjectName,
                        detail = "This job's project is no longer available to you. It may have been deleted, or you may no longer have access to it. Choose another project above to relink the job.",
                        modifier = Modifier.padding(bottom = 8.dp).testTag("jobMissingProject")
                    )
                }
                val jobInstrument by viewModel.jobInstrument.collectAsState()
                jobInstrument?.let { instrument ->
                    if (instrument.missingSince != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                            Text("Instrument: ", modifier = Modifier.padding(end = 4.dp))
                            MissingResourceBadge(
                                kind = "Instrument",
                                name = instrument.name,
                                lookup = { viewModel.lookupInstrumentDeletion(instrument.serverId) },
                                modifier = Modifier.testTag("jobInstrumentMissing")
                            )
                        }
                    } else {
                        Text("Instrument: ${instrument.name}", modifier = Modifier.padding(bottom = 4.dp).testTag("jobInstrumentRow"))
                    }
                }
                if (current.serverId != null) {
                    OutlinedButton(
                        onClick = viewModel::openJobDetails,
                        modifier = Modifier.padding(bottom = 8.dp).testTag("editJobDetailsButton")
                    ) {
                        Text("Edit Job Details")
                    }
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

                        if (current.metadataTableId == null && pendingLocalSdrf == null) {
                            Text("Metadata Table", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                            Button(
                                onClick = viewModel::openCreateTableDialog
                            ) {
                                Text("Create Metadata Table")
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }
                }

                val pendingDoc = pendingLocalSdrf
                if (pendingDoc != null) {
                    PendingLocalSdrfSummaryCard(
                        document = pendingDoc,
                        onOpenEditor = { onOpenPendingLocalSdrfEditor(pendingDoc.id) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                } else if (current.metadataTableId != null) {
                    val summary = metadataSummary ?: MetadataTableSummary(
                        tableName = current.metadataTableName?.takeIf { it.isNotBlank() } ?: "Metadata Table",
                        sampleCount = 0,
                        columnCount = 0,
                        emptyRequiredCells = 0,
                        staffOnlyCount = 0
                    )
                    MetadataTableSummaryCard(
                        summary = summary,
                        onOpenEditor = { onOpenMetadataEditor(current.clientId) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                }

                val canSubmit = current.serverId != null && current.status == "draft"

                Button(
                    onClick = viewModel::submitJob,
                    enabled = canSubmit && !viewModel.isSubmitting && jobEditable,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Submit")
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                val bookingRows by viewModel.bookingRows.collectAsState()
                Text("Bookings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
                bookingRows.forEach { row ->
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("jobBookingRow_${row.booking.serverId}")) {
                        val instrument = row.instrument
                        when {
                            row.usage == null -> Text(row.booking.annotationText.ifBlank { "Booking" })
                            instrument?.missingSince != null -> MissingResourceBadge(
                                kind = "Instrument",
                                name = instrument.name,
                                lookup = { viewModel.lookupInstrumentDeletion(instrument.serverId) },
                                modifier = Modifier.testTag("jobBookingInstrumentMissing")
                            )
                            else -> Text(instrument?.name ?: row.booking.annotationText.ifBlank { "Booking" })
                        }
                        row.usage?.let { usage ->
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(usage.timeStarted)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                val canBookInstrument = current.serverId != null && current.metadataTableId != null &&
                    assignableLabGroups.any { it.serverId == current.labGroupId }
                OutlinedButton(
                    onClick = viewModel::openBookingDialog,
                    enabled = canBookInstrument && jobEditable,
                    modifier = Modifier.testTag("bookInstrumentForJobButton")
                ) {
                    Text("Book Instrument")
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                JobNotesSection(jobClientId = current.clientId)
            }
        }
    }

    if (viewModel.showBookingDialog) {
        val bookableInstruments by viewModel.bookableInstruments.collectAsState()
        BookInstrumentAnnotationDialog(
            instruments = bookableInstruments,
            onSave = { instrumentServerId, instrumentName, timeStarted, timeEnded, description ->
                viewModel.saveBooking(instrumentServerId, instrumentName, timeStarted, timeEnded, description)
            },
            onDismiss = viewModel::dismissBookingDialog
        )
    }
    viewModel.bookingErrorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::clearBookingError,
            title = { Text("Couldn't book instrument") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::clearBookingError) { Text("OK") } }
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

    JobDetailsDialog(viewModel)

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
}

@Composable
private fun MetadataTableSummaryCard(
    summary: MetadataTableSummary,
    onOpenEditor: () -> Unit
) {
    Text("Metadata Table", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("metadataSummaryCard")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                summary.tableName,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.testTag("metadataSummaryTableName")
            )
            SummaryMetricRow("Samples", "${summary.sampleCount}", "metadataSummarySamples")
            SummaryMetricRow("Columns", "${summary.columnCount}", "metadataSummaryColumns")
            SummaryMetricRow(
                label = "Required empty cells",
                value = "${summary.emptyRequiredCells}",
                tag = "metadataSummaryRequiredEmpty",
                highlight = summary.emptyRequiredCells > 0
            )
            SummaryMetricRow("Staff-only columns", "${summary.staffOnlyCount}", "metadataSummaryStaffOnly")
            Button(
                onClick = onOpenEditor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("openMetadataEditorButton")
            ) {
                Text("Open Editor")
            }
        }
    }
}

@Composable
private fun PendingLocalSdrfSummaryCard(
    document: LocalSdrfDocument,
    onOpenEditor: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("pendingLocalSdrfSummaryCard")) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Metadata Table", style = MaterialTheme.typography.titleMedium)
            SummaryMetricRow("Name", document.name, "metadataSummaryTableName")
            SummaryMetricRow("Status", "Waiting to attach", "pendingLocalSdrfStatusLabel", highlight = true)
            SummaryMetricRow("Samples", document.sampleCount.toString(), "metadataSummarySamples")
            SummaryMetricRow("Columns", document.columns.size.toString(), "metadataSummaryColumns")
            SummaryMetricRow(
                "Required Empty Cells",
                document.requiredEmptyCellCount.toString(),
                "metadataSummaryRequiredEmpty",
                highlight = document.requiredEmptyCellCount > 0
            )
            Button(
                onClick = onOpenEditor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("openPendingLocalSdrfEditorButton")
            ) {
                Text("Open Pending SDRF Editor")
            }
        }
    }
}

@Composable
private fun SummaryMetricRow(
    label: String,
    value: String,
    tag: String,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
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
