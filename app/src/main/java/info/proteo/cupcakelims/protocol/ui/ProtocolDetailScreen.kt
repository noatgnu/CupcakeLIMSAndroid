package info.proteo.cupcakelims.protocol.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.transcription.data.DictationTermParent
import info.proteo.cupcakelims.transcription.ui.DictationTermsSection
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import info.proteo.cupcakelims.wear.shared.CupcakeDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    onOpenSection: (String) -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    onManageAccess: (Long) -> Unit,
    onSessionStarted: (String) -> Unit,
    viewModel: ProtocolDetailViewModel = hiltViewModel<ProtocolDetailViewModel, ProtocolDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val context = LocalContext.current
    val protocolWithSections by viewModel.protocolWithSections.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    val protocolMissing = protocolWithSections?.protocol?.missingSince != null

    TutorialScreenEffect("protocolDetail:${clientId.lowercase()}")
    var showDictationTerms by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(protocolWithSections?.protocol?.protocolTitle ?: "Protocol") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!protocolMissing) {
                        IconButton(
                            onClick = viewModel::openAddSectionDialog,
                            modifier = Modifier.tutorialAnchor("protocol.addSection")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add section")
                        }
                    }
                    val protocolLocked = protocolMissing || !isEditableInContext(protocolWithSections?.protocol?.serverId)
                    if (!protocolLocked) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit protocol")
                        }
                    }
                    var overflowOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Dictation terms") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null)
                                },
                                onClick = { overflowOpen = false; showDictationTerms = true },
                                modifier = Modifier.testTag("protocolDictationTermsButton")
                            )
                            if (protocolWithSections?.protocol?.serverId != null) {
                                DropdownMenuItem(
                                    text = { Text("Export as HTML") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Share, contentDescription = null)
                                    },
                                    enabled = !viewModel.isExporting,
                                    onClick = {
                                        overflowOpen = false
                                        viewModel.exportHtml { url ->
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, protocolWithSections?.protocol?.protocolTitle ?: "Protocol")
                                                putExtra(Intent.EXTRA_TEXT, url)
                                            }
                                            context.startActivity(Intent.createChooser(send, "Export protocol"))
                                        }
                                    },
                                    modifier = Modifier.testTag("exportProtocolHtmlButton")
                                )
                            }
                            val protocolServerId = protocolWithSections?.protocol?.serverId
                            if (protocolServerId != null && !protocolLocked) {
                                DropdownMenuItem(
                                    text = { Text("Rate protocol") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.StarBorder, contentDescription = null)
                                    },
                                    onClick = { overflowOpen = false; viewModel.openRatingDialog() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage access") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.People, contentDescription = null)
                                    },
                                    onClick = { overflowOpen = false; onManageAccess(protocolServerId) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export to protocols.io…") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Link, contentDescription = null)
                                    },
                                    onClick = { overflowOpen = false; viewModel.openProtocolsIOExportDialog() }
                                )
                            }
                            if (!protocolLocked) DropdownMenuItem(
                                text = { Text("Delete protocol", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = { overflowOpen = false; viewModel.openDeleteProtocolDialog() }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            protocolWithSections?.protocol?.takeIf { protocolMissing }?.let { missing ->
                MissingResourceBadge(
                    kind = "Protocol",
                    name = missing.protocolTitle,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).testTag("protocolMissing"),
                    lookup = viewModel::lookupDeletion
                )
            }
            protocolWithSections?.protocol?.protocolDescription?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(16.dp))
            }
            Button(
                onClick = viewModel::openStartSessionDialog,
                enabled = protocolWithSections != null && !protocolMissing,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("protocol.startSession")
                    .tutorialAnchor("protocol.startSession", setTestTag = false)
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                Text("Start Session", modifier = Modifier.padding(start = 8.dp))
            }
            if (protocolWithSections?.protocol?.serverId != null) {
                RestoredReadOnlyNotice(kind = "protocol", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = true)) {
                val sections = protocolWithSections?.sections.orEmpty().sortedBy { it.order }
                items(sections, key = { it.clientId }) { section ->
                    SectionRow(
                        section,
                        isSignedIn,
                        protocolMissing,
                        onClick = { onOpenSection(section.clientId) },
                        onEdit = { viewModel.openEditSectionDialog(section) },
                        onDelete = { viewModel.deleteSection(section.clientId) }
                    )
                    HorizontalDivider()
                }
            }
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }

    if (viewModel.showRatingDialog) {
        RateProtocolDialog(
            complexityRating = viewModel.complexityRating,
            durationRating = viewModel.durationRating,
            isSaving = viewModel.isSavingRating,
            errorMessage = viewModel.ratingErrorMessage,
            onComplexityChange = viewModel::onComplexityRatingChange,
            onDurationChange = viewModel::onDurationRatingChange,
            onDismiss = viewModel::dismissRatingDialog,
            onSave = viewModel::saveRating
        )
    }

    if (viewModel.showStartSessionDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissStartSessionDialog,
            title = { Text("Start Session") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.startSessionName,
                        onValueChange = viewModel::onStartSessionNameChange,
                        label = { Text("Session name") },
                        singleLine = true,
                        enabled = !viewModel.isStartingSession,
                        modifier = Modifier.fillMaxWidth().testTag("protocol.startSession.name")
                    )
                    viewModel.startSessionError?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.startSession(onSessionStarted) },
                    enabled = viewModel.startSessionName.isNotBlank() && !viewModel.isStartingSession,
                    modifier = Modifier.testTag("protocol.startSession.confirm")
                ) { Text("Start") }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissStartSessionDialog,
                    enabled = !viewModel.isStartingSession
                ) { Text("Cancel") }
            }
        )
    }

    if (showDictationTerms) {
        val protocol = protocolWithSections?.protocol
        AlertDialog(
            onDismissRequest = { showDictationTerms = false },
            title = { Text("Dictation Terms") },
            text = {
                if (protocol != null) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        DictationTermsSection(
                            parent = DictationTermParent.Protocol(protocol.clientId, protocol.serverId),
                            title = "Protocol terms",
                            footer = "Names to recognise when dictating notes in sessions that use this protocol. Everyone who can see the protocol shares these.",
                            canAdd = isEditableInContext(protocol.serverId)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDictationTerms = false }) { Text("Done") } }
        )
    }

    if (viewModel.showDeleteProtocolDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteProtocolDialog,
            title = { Text("Delete Protocol?") },
            text = { Text("This deletes all of its sections and steps too. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deleteProtocol(onDeleted) },
                    enabled = !viewModel.isDeletingProtocol
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteProtocolDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showAddSectionDialog) {
        val isEditing = viewModel.editingSectionClientId != null
        AlertDialog(
            onDismissRequest = viewModel::dismissAddSectionDialog,
            title = { Text(if (isEditing) "Edit Section" else "Add Section") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.newSectionDescription,
                        onValueChange = viewModel::onNewSectionDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveSection,
                    enabled = viewModel.newSectionDescription.isNotBlank() && !viewModel.isSaving
                ) { Text(if (isEditing) "Save" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddSectionDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showProtocolsIOExportDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissProtocolsIOExportDialog,
            title = { Text("Export to protocols.io") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.protocolsIOExportTarget,
                        onValueChange = viewModel::onProtocolsIOExportTargetChange,
                        label = { Text("Address, URI or GUID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = viewModel.protocolsIOExportScalingFactor,
                        onValueChange = viewModel::onProtocolsIOExportScalingFactorChange,
                        label = { Text("Scaling factor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "The existing protocols.io protocol to write this protocol's steps into.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    viewModel.protocolsIOExportMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    viewModel.protocolsIOExportError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (viewModel.protocolsIOPastExports.isNotEmpty()) {
                        Text("Previous exports", style = MaterialTheme.typography.labelLarge)
                        viewModel.protocolsIOPastExports.forEach { export ->
                            Text(export.protocolsIoUrl, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::exportToProtocolsIO,
                    enabled = viewModel.protocolsIOExportTarget.isNotBlank() && !viewModel.isExportingToProtocolsIO
                ) { Text("Export") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissProtocolsIOExportDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionRow(
    section: ProtocolSectionEntity,
    isSignedIn: Boolean,
    protocolMissing: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val subtitle = buildString {
        append(
            when {
                section.serverId != null -> "Synced"
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        section.sectionDuration?.let { append(" · ${CupcakeDuration.compact(it)}") }
    }
    val sectionEditable = !protocolMissing && isEditableInContext(section.serverId)
    val rowActions = buildList {
        if (sectionEditable) {
            add(CustomAccessibilityAction("Edit section") { onEdit(); true })
            add(CustomAccessibilityAction("Delete section") { onDelete(); true })
        }
    }
    ListItem(
        headlineContent = { Text(section.sectionDescription?.takeIf { it.isNotBlank() } ?: "Untitled Section") },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Section actions")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit section") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        enabled = sectionEditable,
                        onClick = { menuOpen = false; onEdit() }
                    )
                    if (sectionEditable) DropdownMenuItem(
                        text = { Text("Delete section", color = MaterialTheme.colorScheme.error) },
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
        },
        modifier = Modifier
            .fillMaxWidth()
            .tutorialAnchor("protocol.section.${section.clientId.lowercase()}")
            .clickable(onClick = onClick)
            .semantics {
                if (rowActions.isNotEmpty()) {
                    customActions = rowActions
                }
            }
    )
}
