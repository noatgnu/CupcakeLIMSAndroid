package info.proteo.cupcakelims.settings.ui

import info.proteo.cupcakelims.data.sync.OutboxOutcome
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import info.proteo.cupcakelims.data.backup.NotebookReconciliation
import androidx.compose.ui.platform.testTag
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.backup.NotebookBackupExport
import info.proteo.cupcakelims.data.backup.ReconciliationApplySummary
import info.proteo.cupcakelims.data.backup.ReconciliationPlanSummary
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.ServerIdentityMatch
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSettingsScreen(
    onBack: () -> Unit,
    onSwitchToRestored: () -> Unit,
    onLeaveRestored: () -> Unit,
    viewModel: BackupSettingsViewModel = hiltViewModel()
) {
    val activeContext by viewModel.activeContext.collectAsState()
    val knownInstances by viewModel.knownInstances.collectAsState()
    val restoredNotebooks by viewModel.restoredNotebooks.collectAsState()
    val lastVerifiedMillis by viewModel.lastVerifiedBackupMillis.collectAsState()
    val activeRestoredDetails by viewModel.activeRestoredDetails.collectAsState()
    val syncedAttachmentCount by viewModel.syncedServerAttachmentCount.collectAsState()
    val canDownloadSyncedAttachments by viewModel.canDownloadSyncedAttachments.collectAsState()
    val exportState by viewModel.exportState.collectAsState()
    val restoreState by viewModel.restoreState.collectAsState()
    val reconciliationPlan by viewModel.reconciliationPlan.collectAsState()
    val reconciliationResult by viewModel.reconciliationResult.collectAsState()
    val reconciliationError by viewModel.reconciliationError.collectAsState()
    val accountApproval by viewModel.accountApproval.collectAsState()
    val parentCheck by viewModel.parentCheck.collectAsState()
    val relinkOptions by viewModel.relinkOptions.collectAsState()
    val relinks by viewModel.relinks.collectAsState()
    val isReconciling by viewModel.isReconciling.collectAsState()

    var showExportDialog by remember { mutableStateOf(false) }
    TutorialScreenEffect("backupSettings")
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showReconcileDialog by remember { mutableStateOf(false) }
    var notebookPendingDelete by remember { mutableStateOf<RestoredNotebookSummary?>(null) }
    var excludedExpanded by remember { mutableStateOf(false) }
    var pausedExpanded by remember { mutableStateOf(false) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(NotebookBackupExport.BACKUP_MIME_TYPE)
    ) { uri ->
        viewModel.onExportDestinationSelected(uri)
    }

    val openRecoveryZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.recoverFromRecoveryZipUri(uri, onSwitchToRestored)
        }
    }

    LaunchedEffect(exportState) {
        val ready = exportState as? BackupExportUiState.ReadyToSave ?: return@LaunchedEffect
        try {
            saveDocumentLauncher.launch(ready.suggestedFileName)
        } catch (_: ActivityNotFoundException) {
            viewModel.onExportDestinationSelected(null)
        }
    }

    val activeTitle = when (val ctx = activeContext) {
        is ActiveContext.Instance -> ctx.instance.label
        is ActiveContext.Restored -> ctx.notebook.label
        is ActiveContext.Tutorial -> "Tutorial Notebook"
        ActiveContext.Standalone -> "Offline Notebook"
        ActiveContext.None -> "No Active Notebook"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup & Restore") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (activeRestoredDetails != null) {
                val details = activeRestoredDetails!!
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null)
                            Text("Active Restored Offline Notebook", style = MaterialTheme.typography.titleMedium)
                        }
                        Text("Name: ${details.label}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Restored: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(details.restoredAtEpochMillis))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Source: ${details.sourcePlatform.replaceFirstChar { it.uppercase() }} ${details.sourceAppVersion}" +
                                if (details.sourceSchemaVersion.isNotBlank()) " (schema ${details.sourceSchemaVersion})" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        details.sourceBaseUrl?.let {
                            Text("Source server: $it", style = MaterialTheme.typography.bodySmall)
                        }
                        details.sourceUsername?.let {
                            Text("Source account: $it", style = MaterialTheme.typography.bodySmall)
                        }

                        if (details.excludedAttachmentIds.isNotEmpty()) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Excluded server attachments (${details.excludedAttachmentIds.size})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                IconButton(onClick = { excludedExpanded = !excludedExpanded }) {
                                    Icon(
                                        if (excludedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = "Toggle excluded attachments"
                                    )
                                }
                            }
                            if (excludedExpanded) {
                                Text(
                                    "These attachments existed only on the source server when the backup was created.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                details.excludedAttachmentIds.forEach { id ->
                                    Text(id, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (details.pausedOperations.isNotEmpty()) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Paused unsynced changes (${details.pausedOperations.size})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                IconButton(onClick = { pausedExpanded = !pausedExpanded }) {
                                    Icon(
                                        if (pausedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = "Toggle paused operations"
                                    )
                                }
                            }
                            if (pausedExpanded) {
                                Text(
                                    "Restored notebooks stay strictly offline. These queued changes from the source device are paused and never sent automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                details.pausedOperations.forEach { op ->
                                    Text(
                                        "${op.operation} (${op.targetKind}: ${op.relatedId}, ${op.sourceState})",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }

                        if (knownInstances.isNotEmpty()) {
                            Button(
                                onClick = {
                                    viewModel.resetReconciliation()
                                    showReconcileDialog = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Reconnect & Reconcile with Server")
                            }
                        }

                        OutlinedButton(
                            onClick = { viewModel.leaveRestoredNotebook(onLeaveRestored) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Leave Restored Notebook")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Encrypted Backup Export",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text("Active notebook: $activeTitle", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Last verified backup: " + (lastVerifiedMillis?.let {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
                        } ?: "None recorded"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Backups are encrypted with a passphrase you choose and never stored by Cupcake. Save the .cupcakebackup file off this device (for example to cloud storage or an external drive) so it survives app uninstall or device loss.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            viewModel.resetExportState()
                            viewModel.refreshSyncedAttachmentCandidates()
                            showExportDialog = true
                        },
                        enabled = activeContext != ActiveContext.None,
                        modifier = Modifier.fillMaxWidth().tutorialAnchor("backup.export")
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Export Encrypted Backup")
                    }
                    if (activeContext is ActiveContext.Tutorial) {
                        Text(
                            "Export is simulated in the tutorial notebook, so no file is saved. Reconciliation is disabled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Restore Encrypted Backup",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        "Restore a .cupcakebackup file as a separate offline notebook on this device without modifying existing notebooks or sending anything to a server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.resetRestoreState()
                            showRestoreDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Restore from .cupcakebackup File")
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.resetRestoreState()
                            openRecoveryZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        },
                        enabled = restoreState !is BackupRestoreUiState.Restoring,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Recover from Recovery ZIP")
                    }
                    if (!showRestoreDialog && restoreState is BackupRestoreUiState.Restoring) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Recovering notebook from ZIP…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (!showRestoreDialog && restoreState is BackupRestoreUiState.Failed) {
                        Text(
                            (restoreState as BackupRestoreUiState.Failed).message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }

            if (restoredNotebooks.isNotEmpty()) {
                Text(
                    "Saved Restored Notebooks",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                restoredNotebooks.forEach { notebook ->
                    val isActive = (activeContext as? ActiveContext.Restored)?.notebook?.id == notebook.id
                    val notebookActions = buildList {
                        if (!isActive) {
                            add(CustomAccessibilityAction("Open") {
                                viewModel.openRestoredNotebook(notebook, onSwitchToRestored)
                                true
                            })
                        }
                        add(CustomAccessibilityAction("Delete restored copy") {
                            notebookPendingDelete = notebook
                            true
                        })
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        ListItem(
                            modifier = Modifier.semantics { customActions = notebookActions },
                            headlineContent = {
                                Text(if (isActive) "${notebook.label} (Active)" else notebook.label)
                            },
                            supportingContent = {
                                Text(
                                    buildString {
                                        append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(notebook.restoredAtEpochMillis)))
                                        notebook.sourceBaseUrl?.let { append(" | $it") }
                                        if (notebook.pausedOperationCount > 0) {
                                            append(" | ${notebook.pausedOperationCount} paused")
                                        }
                                    }
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isActive) {
                                        TextButton(onClick = {
                                            viewModel.openRestoredNotebook(notebook, onSwitchToRestored)
                                        }) {
                                            Text("Open")
                                        }
                                    }
                                    IconButton(onClick = { notebookPendingDelete = notebook }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete restored copy")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        ExportBackupDialog(
            state = exportState,
            syncedAttachmentCount = syncedAttachmentCount,
            canDownloadSyncedAttachments = canDownloadSyncedAttachments,
            onStartExport = viewModel::startExport,
            onDismiss = {
                viewModel.cancelExport()
                showExportDialog = false
            }
        )
    }

    if (showRestoreDialog) {
        RestoreBackupDialog(
            state = restoreState,
            displayNameForUri = viewModel::displayNameForUri,
            onStartRestore = viewModel::restoreFromUri,
            onOpenRestored = { summary ->
                showRestoreDialog = false
                viewModel.openRestoredNotebook(summary, onSwitchToRestored)
            },
            onDismiss = {
                viewModel.resetRestoreState()
                showRestoreDialog = false
            }
        )
    }

    if (showReconcileDialog) {
        ReconcileRestoredNotebookDialog(
            instances = knownInstances,
            plan = reconciliationPlan,
            result = reconciliationResult,
            errorMessage = reconciliationError,
            isWorking = isReconciling,
            accountApproval = accountApproval,
            parentCheck = parentCheck,
            relinkOptions = relinkOptions,
            relinks = relinks,
            blockedParents = viewModel.blockedParents,
            onChooseRelink = viewModel::chooseRelink,
            onClearRelink = viewModel::clearRelink,
            onSelectTarget = viewModel::evaluateReconciliation,
            onRecheckParents = viewModel::recheckParents,
            onRequestApproval = viewModel::requestAccountApproval,
            onCheckApproval = viewModel::checkAccountApproval,
            onRequestApprovalAgain = viewModel::requestAccountApprovalAgain,
            onApply = viewModel::applyReconciliation,
            replaySend = viewModel.replaySend.collectAsState().value,
            onSendNow = viewModel::sendReplayedChanges,
            onRetryReplayed = viewModel::retryReplayedChange,
            onDiscardReplayed = viewModel::discardReplayedChange,
            onMoveBackReplayed = viewModel::moveBackReplayedChange,
            restoredLabel = (activeContext as? ActiveContext.Restored)?.notebook?.label ?: "the restored copy",
            onSwitchAndSync = { target ->
                showReconcileDialog = false
                viewModel.switchToReconciledInstance(target, onSwitchToRestored)
            },
            onDismiss = {
                viewModel.resetReconciliation()
                showReconcileDialog = false
            }
        )
    }

    notebookPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { notebookPendingDelete = null },
            title = { Text("Delete ${pending.label}?") },
            text = {
                Text("This deletes the restored offline copy and its local attachments from this device. Your original .cupcakebackup file is untouched.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeRestoredNotebook(pending)
                    notebookPendingDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { notebookPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ExportBackupDialog(
    state: BackupExportUiState,
    syncedAttachmentCount: Int,
    canDownloadSyncedAttachments: Boolean,
    onStartExport: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var includeSyncedAttachments by remember { mutableStateOf(true) }

    val busy = state is BackupExportUiState.InProgress || state is BackupExportUiState.ReadyToSave
    val canStart = !busy && passphrase.length >= 8 && passphrase == confirmPassphrase

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Export Encrypted Backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    is BackupExportUiState.Completed -> {
                        TutorialScreenEffect("backupExported")
                        Text(state.message)
                    }
                    else -> {
                        Text(
                            "Cupcake never stores this passphrase. If you forget it, this backup cannot be recovered.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Passphrase (min 8 chars)") },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                    Icon(
                                        if (showPassphrase) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Toggle passphrase visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("exportPassphraseField")
                        )
                        OutlinedTextField(
                            value = confirmPassphrase,
                            onValueChange = { confirmPassphrase = it },
                            label = { Text("Confirm passphrase") },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            isError = confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase,
                            modifier = Modifier.fillMaxWidth().testTag("exportConfirmPassphraseField")
                        )
                        if (syncedAttachmentCount > 0) {
                            if (canDownloadSyncedAttachments) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Checkbox(
                                        checked = includeSyncedAttachments,
                                        onCheckedChange = { includeSyncedAttachments = it },
                                        enabled = !busy
                                    )
                                    Text(
                                        "Download $syncedAttachmentCount synced server attachment(s) before encrypting",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            } else {
                                Text(
                                    "$syncedAttachmentCount server-only attachment(s) cannot be downloaded while offline and will be listed as excluded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (state is BackupExportUiState.InProgress) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(state.stageLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (state is BackupExportUiState.Failed) {
                            Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (state is BackupExportUiState.Completed) {
                Button(onClick = onDismiss, modifier = Modifier.testTag("exportBackupDoneButton")) { Text("Done") }
            } else {
                Button(
                    onClick = {
                        val secret = passphrase
                        passphrase = ""
                        confirmPassphrase = ""
                        onStartExport(secret, includeSyncedAttachments && canDownloadSyncedAttachments)
                    },
                    enabled = canStart,
                    modifier = Modifier.testTag("beginExportBackupButton")
                ) {
                    Text("Create & Verify")
                }
            }
        },
        dismissButton = {
            if (state !is BackupExportUiState.Completed) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun RestoreBackupDialog(
    state: BackupRestoreUiState,
    displayNameForUri: (Uri) -> String,
    onStartRestore: (Uri, String, String?) -> Unit,
    onOpenRestored: (RestoredNotebookSummary) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf<String?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var customLabel by remember { mutableStateOf("") }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedName = displayNameForUri(uri)
        }
    }

    val busy = state is BackupRestoreUiState.Restoring

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Restore Encrypted Backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    is BackupRestoreUiState.Restored -> {
                        Text("Restored ${state.summary.label} offline.")
                        Text(
                            "Sessions: ${state.sessionsCount} | Protocols: ${state.protocolsCount} | Annotations: ${state.annotationsCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (state.summary.excludedAttachmentCount > 0) {
                            Text(
                                "${state.summary.excludedAttachmentCount} server-only attachments were not included.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.summary.pausedOperationCount > 0) {
                            Text(
                                "${state.summary.pausedOperationCount} pending changes remain paused and offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        OutlinedButton(
                            onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(selectedName ?: "Choose .cupcakebackup File")
                        }
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Backup passphrase") },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                    Icon(
                                        if (showPassphrase) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Toggle passphrase visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customLabel,
                            onValueChange = { customLabel = it },
                            label = { Text("Notebook name (optional)") },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Restored notebooks open offline as a separate local copy. Existing notebooks stay untouched.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (busy) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Decrypting and validating backup…", style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (state is BackupRestoreUiState.Failed) {
                            Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is BackupRestoreUiState.Restored -> {
                    Button(onClick = { onOpenRestored(state.summary) }) {
                        Text("Open Restored Notebook")
                    }
                }
                else -> {
                    Button(
                        onClick = {
                            val uri = selectedUri ?: return@Button
                            val secret = passphrase
                            passphrase = ""
                            onStartRestore(uri, secret, customLabel)
                        },
                        enabled = !busy && selectedUri != null && passphrase.isNotEmpty()
                    ) {
                        Text("Restore")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(if (state is BackupRestoreUiState.Restored) "Close" else "Cancel")
            }
        }
    )
}

@Composable
private fun ReconcileRestoredNotebookDialog(
    instances: List<KnownInstance>,
    plan: ReconciliationPlanSummary?,
    result: ReconciliationApplySummary?,
    errorMessage: String?,
    isWorking: Boolean,
    accountApproval: AccountApprovalUiState,
    parentCheck: ParentCheckUiState,
    relinkOptions: Map<String, List<NotebookReconciliation.RelinkOption>>,
    relinks: Map<String, NotebookReconciliation.Relink>,
    blockedParents: Map<String, NotebookReconciliation.ServerParent>,
    onChooseRelink: (KnownInstance, String, NotebookReconciliation.RelinkOption) -> Unit,
    onClearRelink: (KnownInstance, String) -> Unit,
    onSelectTarget: (KnownInstance) -> Unit,
    onRecheckParents: (KnownInstance) -> Unit,
    onRequestApproval: (KnownInstance, String) -> Unit,
    onCheckApproval: (KnownInstance) -> Unit,
    onRequestApprovalAgain: (KnownInstance) -> Unit,
    onApply: (KnownInstance, Set<String>, Set<String>) -> Unit,
    replaySend: ReplaySendUiState,
    onSendNow: (KnownInstance) -> Unit,
    onRetryReplayed: (KnownInstance, String) -> Unit,
    onDiscardReplayed: (KnownInstance, String) -> Unit,
    onMoveBackReplayed: (KnownInstance, String) -> Unit,
    restoredLabel: String,
    onSwitchAndSync: (KnownInstance) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTarget by remember(instances) { mutableStateOf(instances.firstOrNull()) }
    var approvedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var discardedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(selectedTarget) {
        selectedTarget?.let(onSelectTarget)
    }

    LaunchedEffect(plan) {
        if (plan != null) {
            discardedIds = emptySet()
            approvedIds = when (plan.serverMatch) {
                ServerIdentityMatch.ExactMatch,
                ServerIdentityMatch.StandaloneSource,
                is ServerIdentityMatch.SameServerDifferentAccount ->
                    plan.candidates.filter { it.isEligibleForReplay }.map { it.id }.toSet()
                is ServerIdentityMatch.DifferentServer -> emptySet()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Reconnect & Reconcile") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (result != null && selectedTarget != null) {
                    Text("Reconciliation applied to ${selectedTarget!!.label}.")
                    Text(
                        "Records copied: ${result.copiedRecordCount} | Left in restored copy: ${result.skippedRecordCount} | Attachments copied: ${result.copiedAttachmentCount} | Queued: ${result.enqueuedOperationCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (result.discardedOperationCount > 0) {
                        Text("Discarded: ${result.discardedOperationCount}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.recreatedSessionCount > 0) {
                        Text("Sessions recreated from backup: ${result.recreatedSessionCount}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.relinkedOperationCount > 0) {
                        Text("Moved to another record: ${result.relinkedOperationCount}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "Remaining paused in restored copy: ${result.remainingPausedCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (result.enqueuedOperationIds.isNotEmpty()) {
                        ReplaySendBlock(
                            targetLabel = selectedTarget!!.label,
                            state = replaySend,
                            onSendNow = { onSendNow(selectedTarget!!) },
                            onRetry = { id -> onRetryReplayed(selectedTarget!!, id) },
                            onDiscard = { id -> onDiscardReplayed(selectedTarget!!, id) },
                            onMoveBack = { id -> onMoveBackReplayed(selectedTarget!!, id) },
                            restoredLabel = restoredLabel
                        )
                    }
                } else {
                    if (instances.size > 1) {
                        Text("Target Server", style = MaterialTheme.typography.labelLarge)
                        instances.forEach { instance ->
                            OutlinedButton(
                                onClick = { selectedTarget = instance },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (selectedTarget?.id == instance.id) "${instance.label} (Selected)" else instance.label
                                )
                            }
                        }
                    } else if (selectedTarget != null) {
                        Text("Target: ${selectedTarget!!.label} (${selectedTarget!!.baseUrl})", style = MaterialTheme.typography.bodyMedium)
                    }

                    if (plan != null) {
                        val matchText = when (val m = plan.serverMatch) {
                            ServerIdentityMatch.ExactMatch -> "Verified: matches source server and account."
                            is ServerIdentityMatch.SameServerDifferentAccount ->
                                "Warning: same server, different account (${m.sourceUser.ifEmpty { "unknown account" }} vs ${m.targetUser.ifEmpty { "unknown account" }}). Changes from this backup need a staff member's approval before they can be sent."
                            ServerIdentityMatch.StandaloneSource ->
                                "Backup came from an offline standalone notebook."
                            is ServerIdentityMatch.DifferentServer ->
                                "Warning: different server (${m.source} vs ${m.target}). Server-bound edits and deletes are blocked."
                        }
                        Text(matchText, style = MaterialTheme.typography.bodySmall)
                        val target = selectedTarget
                        if (target != null) {
                            ParentCheckRow(parentCheck, isWorking) { onRecheckParents(target) }
                        }
                        if (plan.serverMatch is ServerIdentityMatch.SameServerDifferentAccount && target != null) {
                            AccountApprovalBlock(
                                state = accountApproval,
                                needingCount = NotebookReconciliation.operationsNeedingAccountApproval(plan).size,
                                uncoveredCount = NotebookReconciliation.approvalCoverage(
                                    plan,
                                    (accountApproval as? AccountApprovalUiState.Request)?.request?.operationIds.orEmpty()
                                ).uncovered.size,
                                isWorking = isWorking,
                                onRequest = { reason -> onRequestApproval(target, reason) },
                                onCheck = { onCheckApproval(target) },
                                onRequestAgain = { onRequestApprovalAgain(target) }
                            )
                        }
                        Text(
                            "New local records to copy: ${plan.newLocalRecordCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (plan.candidates.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Paused Operations (${plan.candidates.size})", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Each change is sent with its original request ID, so an up-to-date server ignores one that already arrived from the original device. Older servers cannot tell, so on those only queue changes you know were never synced, or they will be created twice.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            plan.candidates.forEach { candidate ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (candidate.isEligibleForReplay) {
                                            Checkbox(
                                                checked = candidate.id in approvedIds,
                                                onCheckedChange = { checked ->
                                                    if (checked) {
                                                        approvedIds = approvedIds + candidate.id
                                                        discardedIds = discardedIds - candidate.id
                                                    } else {
                                                        approvedIds = approvedIds - candidate.id
                                                    }
                                                },
                                                enabled = !isWorking
                                            )
                                        }
                                        Text(candidate.operation, style = MaterialTheme.typography.labelMedium)
                                    }
                                    Text(
                                        candidate.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val target = selectedTarget
                                    if (target != null) {
                                        RelinkControl(
                                            relink = relinks[candidate.id],
                                            blockedParent = blockedParents[candidate.id],
                                            options = relinkOptions[candidate.id],
                                            isWorking = isWorking,
                                            onChoose = { option -> onChooseRelink(target, candidate.id, option) },
                                            onClear = { onClearRelink(target, candidate.id) }
                                        )
                                    }
                                    if (candidate.recreation == null) {
                                        TextButton(
                                            onClick = {
                                                if (candidate.id in discardedIds) {
                                                    discardedIds = discardedIds - candidate.id
                                                } else {
                                                    discardedIds = discardedIds + candidate.id
                                                    approvedIds = approvedIds - candidate.id
                                                }
                                            },
                                            enabled = !isWorking
                                        ) {
                                            Text(
                                                if (candidate.id in discardedIds) "Marked for Discard" else "Discard Paused Change",
                                                color = if (candidate.id in discardedIds) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isWorking) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Reconciling…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (errorMessage != null) {
                        Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (result != null && selectedTarget != null) {
                Button(onClick = { onSwitchAndSync(selectedTarget!!) }) {
                    Text("Switch & Sync")
                }
            } else {
                val target = selectedTarget
                val hasWork = approvedIds.isNotEmpty() || discardedIds.isNotEmpty() || (plan?.newLocalRecordCount ?: 0) > 0
                Button(
                    onClick = {
                        if (target != null) {
                            onApply(target, approvedIds, discardedIds)
                        }
                    },
                    enabled = !isWorking && target != null && plan != null && hasWork
                ) {
                    Text("Apply Selected")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isWorking) {
                Text(if (result != null) "Close" else "Cancel")
            }
        }
    )
}

@Composable
private fun AccountApprovalBlock(
    state: AccountApprovalUiState,
    needingCount: Int,
    uncoveredCount: Int,
    isWorking: Boolean,
    onRequest: (String) -> Unit,
    onCheck: () -> Unit,
    onRequestAgain: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.testTag("accountApprovalBlock")
    ) {
        Text("Staff Approval", style = MaterialTheme.typography.titleSmall)
        when (state) {
            AccountApprovalUiState.Idle, AccountApprovalUiState.Checking -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Checking this server's backup policy…", style = MaterialTheme.typography.bodySmall)
            }
            AccountApprovalUiState.BlockedByServer -> Text(
                "This server does not allow changes from another account's backup. You can still view and export the restored copy.",
                style = MaterialTheme.typography.bodySmall
            )
            is AccountApprovalUiState.Unavailable -> {
                Text(state.message, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onCheck, enabled = !isWorking) { Text("Check Again") }
            }
            AccountApprovalUiState.NotRequested -> if (needingCount == 0) {
                Text("No changes in this backup can be sent, so there is nothing to approve.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "A staff member must approve sending $needingCount change${if (needingCount == 1) "" else "s"} from this backup.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (optional)") },
                    modifier = Modifier.fillMaxWidth().testTag("replayApprovalReasonField")
                )
                Button(
                    onClick = { onRequest(reason) },
                    enabled = !isWorking,
                    modifier = Modifier.testTag("requestReplayApprovalButton")
                ) { Text("Request Approval") }
            }
            is AccountApprovalUiState.Request -> {
                val request = state.request
                when (request.status) {
                    "pending" -> {
                        Text("Waiting for a staff member to approve request #${request.id}.", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onCheck, enabled = !isWorking, modifier = Modifier.testTag("checkReplayApprovalButton")) {
                            Text("Check Again")
                        }
                    }
                    "approved" -> Text(
                        "Approved${request.decidedByUsername?.let { " by $it" }.orEmpty()}. ${request.operationIds.size} change${if (request.operationIds.size == 1) "" else "s"} can be sent once.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    else -> {
                        Text(
                            when (request.status) {
                                "denied" -> "Request #${request.id} was denied."
                                "expired" -> "The approval for request #${request.id} expired."
                                else -> "The approval for request #${request.id} was already used."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onRequestAgain, enabled = !isWorking) { Text("Request Again") }
                    }
                }
                if (request.decisionNote.isNotBlank()) {
                    Text(request.decisionNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if ((request.status == "pending" || request.status == "approved") && uncoveredCount > 0) {
                    Text(
                        "$uncoveredCount more change${if (uncoveredCount == 1) " needs" else "s need"} approval that this request does not cover, such as a session chosen for recreation after it was sent.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        onClick = { onRequest(reason) },
                        enabled = !isWorking,
                        modifier = Modifier.testTag("requestReplayApprovalForAllButton")
                    ) { Text("Request Approval for All Changes") }
                }
            }
        }
    }
}

@Composable
private fun ParentCheckRow(state: ParentCheckUiState, isWorking: Boolean, onRetry: () -> Unit) {
    when (state) {
        ParentCheckUiState.Idle -> Unit
        ParentCheckUiState.Checking -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Checking that the records these changes belong to still exist…", style = MaterialTheme.typography.bodySmall)
        }
        is ParentCheckUiState.Done -> if (state.blockedCount == 0) {
            Text(
                "Every record these changes belong to is still available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                "${state.blockedCount} change${if (state.blockedCount == 1) " belongs" else "s belong"} to records that were deleted or are no longer available to you. They are blocked below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("reconcileParentsBlocked")
            )
        }
        is ParentCheckUiState.Failed -> Column {
            Text(state.message, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry, enabled = !isWorking) { Text("Check Again") }
        }
    }
}

private fun parentKindName(type: String): String = when (type) {
    "stored_reagent" -> "stored reagent"
    "time_keeper" -> "timer"
    "step_reagent" -> "step reagent"
    else -> type
}

@Composable
private fun RelinkControl(
    relink: NotebookReconciliation.Relink?,
    blockedParent: NotebookReconciliation.ServerParent?,
    options: List<NotebookReconciliation.RelinkOption>?,
    isWorking: Boolean,
    onChoose: (NotebookReconciliation.RelinkOption) -> Unit,
    onClear: () -> Unit
) {
    if (relink != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Was: ${parentKindName(relink.replacedParent.type)} ${relink.replacedParent.id}. Now: ${relink.label}.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClear, enabled = !isWorking) { Text("Keep Original") }
        }
        return
    }
    if (blockedParent == null || options == null) return
    val kind = parentKindName(blockedParent.type)
    if (options.isEmpty()) {
        Text(
            "No other $kind you can add to is in this notebook. Discard this change, or open the target server once to download more.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, enabled = !isWorking, modifier = Modifier.testTag("relinkMenu")) {
            Text("Choose Another ${kind.replaceFirstChar { it.uppercase() }}…")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                    expanded = false
                    onChoose(option)
                })
            }
        }
    }
}

@Composable
private fun ReplaySendBlock(
    targetLabel: String,
    state: ReplaySendUiState,
    onSendNow: () -> Unit,
    onRetry: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onMoveBack: (String) -> Unit,
    restoredLabel: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Send to $targetLabel", style = MaterialTheme.typography.labelLarge)
        Text(
            "Sends the queued changes now and shows what the server accepted. Anything not sent stays queued in $targetLabel.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        when (state) {
            ReplaySendUiState.Idle -> OutlinedButton(
                onClick = onSendNow,
                modifier = Modifier.fillMaxWidth().testTag("sendReplayedChangesButton")
            ) { Text("Send Now") }
            ReplaySendUiState.Sending -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Sending…", style = MaterialTheme.typography.bodySmall)
            }
            is ReplaySendUiState.Failed -> {
                Text(state.message, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = onSendNow,
                    modifier = Modifier.fillMaxWidth().testTag("sendReplayedChangesButton")
                ) { Text("Try Again") }
            }
            is ReplaySendUiState.Done -> {
                Text(
                    "Sent: ${state.rows.count { it.outcome == OutboxOutcome.Sent }}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("replayedSentCount")
                )
                state.rows.filter { it.outcome != OutboxOutcome.Sent }.forEach { row ->
                    Column(modifier = Modifier.fillMaxWidth().testTag("replayedChangeRow_${row.id}")) {
                        when (val outcome = row.outcome) {
                            is OutboxOutcome.Rejected -> {
                                Text("Refused: ${row.label}", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    row.detail ?: outcome.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { onRetry(row.id) },
                                        modifier = Modifier.testTag("retryReplayedChange_${row.id}")
                                    ) { Text("Retry") }
                                    if (row.canMoveBack) {
                                        TextButton(
                                            onClick = { onMoveBack(row.id) },
                                            modifier = Modifier.testTag("moveBackReplayedChange_${row.id}")
                                        ) { Text("Move Back") }
                                    }
                                    TextButton(
                                        onClick = { onDiscard(row.id) },
                                        modifier = Modifier.testTag("discardReplayedChange_${row.id}")
                                    ) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                            is OutboxOutcome.Waiting -> {
                                Text("Not sent yet: ${row.label}", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    outcome.reason ?: "It stays queued and is sent the next time $targetLabel syncs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutboxOutcome.Sent -> Unit
                        }
                    }
                }
                if (state.movedBackCount > 0) {
                    Text(
                        "${if (state.movedBackCount == 1) "1 change was" else "${state.movedBackCount} changes were"} moved back to $restoredLabel. " +
                            "Open the review again from $restoredLabel to relink it to another record or discard it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("movedBackReplayedChanges")
                    )
                }
                if (state.rows.any { it.outcome is OutboxOutcome.Waiting }) {
                    OutlinedButton(
                        onClick = onSendNow,
                        modifier = Modifier.fillMaxWidth().testTag("sendReplayedChangesButton")
                    ) { Text("Send Again") }
                }
            }
        }
    }
}
