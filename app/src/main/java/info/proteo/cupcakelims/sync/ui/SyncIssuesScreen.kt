package info.proteo.cupcakelims.sync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import info.proteo.cupcakelims.data.sync.OutboxEntity
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncIssuesScreen(
    onBack: () -> Unit,
    viewModel: SyncIssuesViewModel = hiltViewModel()
) {
    val entries by viewModel.entries.collectAsState()
    var pendingDiscard by remember { mutableStateOf<OutboxEntity?>(null) }

    pendingDiscard?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDiscard = null },
            title = { Text("Discard this change?") },
            text = { Text("The record stays on this device, but this change will not be sent to the server.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.discard(entry); pendingDiscard = null },
                    modifier = Modifier.testTag("confirmDiscardRejectedChange")
                ) { Text("Discard upload", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDiscard = null }) { Text("Cancel") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sync Issues") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::retryNow, enabled = entries.isNotEmpty()) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Retry now")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (entries.isEmpty()) {
                ListItem(
                    headlineContent = { Text("Everything is synced") },
                    supportingContent = {
                        Text("Anything you create offline will appear here until it reaches the server.")
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                    }
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.id }) { entry ->
                    val conflict = entry.status == "conflict"
                    val rejected = entry.status == "rejected"
                    val failed = entry.status == "failed" || rejected || conflict
                    ListItem(
                        headlineContent = { Text(operationLabel(entry.operationType)) },
                        supportingContent = {
                            Column {
                                Text(
                                    statusLabel(entry.status, entry.retryCount),
                                    color = if (failed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                entry.lastError?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                                if (conflict) {
                                    Row {
                                        TextButton(
                                            onClick = { viewModel.keepMine(entry) },
                                            modifier = Modifier.testTag("keepMineConflict_${entry.id}")
                                        ) { Text("Keep Mine") }
                                        TextButton(
                                            onClick = { viewModel.useServer(entry) },
                                            modifier = Modifier.testTag("useServerConflict_${entry.id}")
                                        ) { Text("Use Server", color = MaterialTheme.colorScheme.error) }
                                    }
                                } else if (rejected || entry.status == "failed") {
                                    Row {
                                        TextButton(
                                            onClick = { viewModel.retry(entry) },
                                            modifier = Modifier.testTag("retryRejectedChange_${entry.id}")
                                        ) { Text("Retry") }
                                        TextButton(
                                            onClick = { pendingDiscard = entry },
                                            modifier = Modifier.testTag("discardRejectedChange_${entry.id}")
                                        ) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        },
                        leadingContent = {
                            Icon(
                                if (failed) Icons.Outlined.ErrorOutline else Icons.Outlined.CloudUpload,
                                contentDescription = null,
                                tint = if (failed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
