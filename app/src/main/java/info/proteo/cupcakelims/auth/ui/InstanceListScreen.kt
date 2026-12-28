package info.proteo.cupcakelims.auth.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.window.core.layout.WindowWidthSizeClass
import info.proteo.cupcakelims.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.settings.ui.BackupSettingsViewModel
import info.proteo.cupcakelims.settings.ui.RestoreBackupDialog
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstanceListScreen(
    onAddInstance: () -> Unit,
    onNeedsLogin: (String) -> Unit,
    onSignedIn: () -> Unit,
    onOpenLocalSdrf: () -> Unit = {},
    onOpenTutorials: () -> Unit = {},
    viewModel: InstanceListViewModel = hiltViewModel(),
    backupViewModel: BackupSettingsViewModel = hiltViewModel()
) {
    val instances by viewModel.knownInstances.collectAsState()
    val restoredNotebooks by viewModel.restoredNotebooks.collectAsState()
    val restoreState by backupViewModel.restoreState.collectAsState()
    var showRestoreDialog by remember { mutableStateOf(false) }

    val allEmpty = instances.isEmpty() && restoredNotebooks.isEmpty()

    Scaffold(
        topBar = {
            if (!allEmpty) {
                TopAppBar(title = { Text("Cupcake Notebooks") })
            }
        }
    ) { padding ->
        val isWide = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass !=
            WindowWidthSizeClass.COMPACT

        if (allEmpty) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.widthIn(max = 440.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_cupcake_logo),
                        contentDescription = null,
                        modifier = Modifier.size(140.dp)
                    )
                    Text(
                        "Cupcake",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    Text(
                        "Connect to a lab server, work offline, or restore an encrypted backup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, bottom = 32.dp)
                    )
                    StartActions(
                        isWide = isWide,
                        onAddInstance = onAddInstance,
                        onContinueOffline = { viewModel.continueOffline(onSignedIn) },
                        onOpenLocalSdrf = onOpenLocalSdrf,
                        onRestoreBackup = {
                            backupViewModel.resetRestoreState()
                            showRestoreDialog = true
                        },
                        onOpenTutorials = onOpenTutorials
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (instances.isNotEmpty()) {
                        items(instances, key = { it.id }) { instance ->
                            InstanceRow(
                                instance = instance,
                                onClick = {
                                    viewModel.selectInstance(
                                        instance = instance,
                                        onNeedsLogin = { onNeedsLogin(instance.id) },
                                        onSignedIn = onSignedIn
                                    )
                                },
                                onRemove = { viewModel.removeInstance(instance) }
                            )
                            HorizontalDivider()
                        }
                    }
                    if (restoredNotebooks.isNotEmpty()) {
                        item(key = "restored-header") {
                            Text(
                                text = "Restored Offline Notebooks",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                            )
                        }
                        items(restoredNotebooks, key = { "restored-${it.id}" }) { notebook ->
                            RestoredNotebookRow(
                                notebook = notebook,
                                onClick = { viewModel.selectRestoredNotebook(notebook, onSignedIn) },
                                onRemove = { viewModel.removeRestoredNotebook(notebook) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    StartActions(
                        isWide = isWide,
                        onAddInstance = onAddInstance,
                        onContinueOffline = { viewModel.continueOffline(onSignedIn) },
                        onOpenLocalSdrf = onOpenLocalSdrf,
                        onRestoreBackup = {
                            backupViewModel.resetRestoreState()
                            showRestoreDialog = true
                        },
                        onOpenTutorials = onOpenTutorials
                    )
                }
            }
        }
    }

    if (showRestoreDialog) {
        RestoreBackupDialog(
            state = restoreState,
            displayNameForUri = backupViewModel::displayNameForUri,
            onStartRestore = backupViewModel::restoreFromUri,
            onOpenRestored = { summary ->
                showRestoreDialog = false
                viewModel.selectRestoredNotebook(summary, onSignedIn)
            },
            onDismiss = {
                backupViewModel.resetRestoreState()
                showRestoreDialog = false
            }
        )
    }
}

@Composable
private fun InstanceRow(instance: KnownInstance, onClick: () -> Unit, onRemove: () -> Unit) {
    ListItem(
        headlineContent = { Text(instance.label) },
        supportingContent = {
            Text(instance.lastUsername?.let { "${instance.baseUrl} · $it" } ?: instance.baseUrl)
        },
        trailingContent = {
            TextButton(onClick = onRemove) {
                Text("Remove")
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}

@Composable
private fun RestoredNotebookRow(
    notebook: RestoredNotebookSummary,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    ListItem(
        headlineContent = { Text(notebook.label) },
        supportingContent = {
            Text(
                buildString {
                    append("Offline Backup Copy")
                    notebook.sourceBaseUrl?.let { append(" | $it") }
                    append(" | ")
                    append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(notebook.restoredAtEpochMillis)))
                }
            )
        },
        trailingContent = {
            TextButton(onClick = onRemove) {
                Text("Delete")
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}

@Composable
private fun StartActions(
    isWide: Boolean,
    onAddInstance: () -> Unit,
    onContinueOffline: () -> Unit,
    onOpenLocalSdrf: () -> Unit,
    onRestoreBackup: () -> Unit,
    onOpenTutorials: () -> Unit
) {
    if (isWide) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(onClick = onAddInstance, modifier = Modifier.weight(1f)) {
                    Text("Add Instance")
                }
                OutlinedButton(onClick = onContinueOffline, modifier = Modifier.weight(1f)) {
                    Text("Continue Offline")
                }
                OutlinedButton(
                    onClick = onOpenLocalSdrf,
                    modifier = Modifier.weight(1f).testTag("openLocalSdrfEditorButton")
                ) {
                    Text("SDRF Editor")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onRestoreBackup, modifier = Modifier.weight(1f)) {
                    Text("Restore Backup")
                }
                OutlinedButton(
                    onClick = onOpenTutorials,
                    modifier = Modifier.weight(1f).testTag("loginTutorialButton")
                ) {
                    Text("Tutorial")
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onAddInstance, modifier = Modifier.fillMaxWidth()) {
                Text("Add Instance")
            }
            OutlinedButton(onClick = onContinueOffline, modifier = Modifier.fillMaxWidth()) {
                Text("Continue Offline")
            }
            OutlinedButton(
                onClick = onOpenLocalSdrf,
                modifier = Modifier.fillMaxWidth().testTag("openLocalSdrfEditorButton")
            ) {
                Text("SDRF Metadata Editor")
            }
            OutlinedButton(onClick = onRestoreBackup, modifier = Modifier.fillMaxWidth()) {
                Text("Restore from Backup")
            }
            OutlinedButton(
                onClick = onOpenTutorials,
                modifier = Modifier.fillMaxWidth().testTag("loginTutorialButton")
            ) {
                Text("Tutorial")
            }
        }
    }
}
