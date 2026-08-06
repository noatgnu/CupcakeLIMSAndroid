package info.proteo.cupcakelims.job.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.job.data.JobEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobListScreen(
    onBack: () -> Unit,
    onCreateJob: () -> Unit,
    onOpenJob: (String) -> Unit,
    viewModel: JobListViewModel = hiltViewModel()
) {
    val jobs by viewModel.jobs.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    var filterMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Jobs") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    if (isSignedIn) {
                        TextButton(onClick = viewModel::syncNow) { Text("Sync Now") }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = viewModel.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                label = { Text("Search") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                TextButton(onClick = { filterMenuExpanded = true }) {
                    Text("Status: ${viewModel.statusFilter.label}")
                }
                DropdownMenu(expanded = filterMenuExpanded, onDismissRequest = { filterMenuExpanded = false }) {
                    JobStatusFilter.entries.forEach { filter ->
                        DropdownMenuItem(
                            text = { Text(filter.label) },
                            onClick = {
                                viewModel.onStatusFilterChange(filter)
                                filterMenuExpanded = false
                            }
                        )
                    }
                }
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(jobs, key = { it.clientId }) { job ->
                    JobRow(job, isSignedIn, onClick = { onOpenJob(job.clientId) })
                    HorizontalDivider()
                }
            }
            Button(
                onClick = onCreateJob,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("New Job")
            }
        }
    }
}

@Composable
private fun JobRow(job: JobEntity, isSignedIn: Boolean, onClick: () -> Unit) {
    val syncBadge = when {
        job.serverId != null -> null
        isSignedIn -> "Pending sync"
        else -> "Local only"
    }
    val statusLabel = job.status.replace('_', ' ').replaceFirstChar { it.uppercase() }
    val subtitle = listOfNotNull(statusLabel, syncBadge).joinToString(" · ")
    ListItem(
        headlineContent = { Text(job.jobName?.takeIf { it.isNotBlank() } ?: "Untitled Job") },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
