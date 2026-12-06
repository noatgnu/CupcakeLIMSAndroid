package info.proteo.cupcakelims.protocolsio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOSessionExportStatusEntryDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolsIOSessionExportScreen(
    sessionServerId: Long,
    onBack: () -> Unit,
    viewModel: ProtocolsIOSessionExportViewModel = hiltViewModel<ProtocolsIOSessionExportViewModel, ProtocolsIOSessionExportViewModel.Factory>(
        key = sessionServerId.toString(),
        creationCallback = { factory -> factory.create(sessionServerId) }
    )
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export to protocols.io") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = viewModel::export,
                        enabled = viewModel.selectedProtocolIds.isNotEmpty() && !viewModel.isExporting
                    ) {
                        if (viewModel.isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Export")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (viewModel.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            viewModel.errorMessage?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
            viewModel.queuedMessage?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
            }
            if (!viewModel.isLoading && viewModel.entries.isEmpty()) {
                Text(
                    "This session has no protocols to export.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize().weight(1f, fill = false)) {
                items(viewModel.entries, key = { it.protocol }) { entry ->
                    StatusRow(
                        entry = entry,
                        selected = entry.protocol in viewModel.selectedProtocolIds,
                        onToggle = { viewModel.toggleProtocolSelected(entry.protocol) }
                    )
                }
            }
            if (viewModel.entries.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Switch(checked = viewModel.newRuns, onCheckedChange = viewModel::onNewRunsChange)
                    Text(
                        "Create new runs",
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Text(
                    "Off updates the run you already exported, when you exported one before.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusRow(
    entry: ProtocolsIOSessionExportStatusEntryDto,
    selected: Boolean,
    onToggle: () -> Unit
) {
    ListItem(
        headlineContent = { Text(entry.protocolTitle) },
        supportingContent = { Text(statusDescription(entry)) },
        leadingContent = {
            Icon(
                if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null
            )
        },
        modifier = Modifier.clickable(onClick = onToggle)
    )
}

private fun statusDescription(entry: ProtocolsIOSessionExportStatusEntryDto): String {
    return when {
        entry.run != null && entry.runIsCurrent -> "Already exported, up to date (${entry.variedSteps} step(s) varied)"
        entry.run != null -> "Already exported, out of date (${entry.variedSteps} step(s) varied since)"
        entry.protocolExport != null -> "Protocol exported, no run yet (${entry.variedSteps} step(s) varied)"
        else -> "Not exported to protocols.io yet — export the protocol first"
    }
}
