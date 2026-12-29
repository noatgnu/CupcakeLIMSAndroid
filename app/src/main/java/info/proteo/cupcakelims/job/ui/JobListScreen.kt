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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import info.proteo.cupcakelims.ui.search.ListSearchField
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobListScreen(
    onBack: (() -> Unit)?,
    onCreateJob: () -> Unit,
    onOpenJob: (String) -> Unit,
    onOpenLocalSdrf: () -> Unit = {},
    onOpenMetadataTables: () -> Unit = {},
    viewModel: JobListViewModel = hiltViewModel()
) {
    val jobs by viewModel.jobs.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    val projectLabels by viewModel.projectLabels.collectAsState()
    var filterMenuExpanded by remember { mutableStateOf(false) }

    TutorialScreenEffect("jobList")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Jobs") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenLocalSdrf,
                        modifier = Modifier.testTag("localSdrfFilesButton")
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = "Local SDRF files")
                    }
                    if (isSignedIn) {
                        IconButton(
                            onClick = onOpenMetadataTables,
                            modifier = Modifier.testTag("metadataTablesBrowserButton")
                        ) {
                            Icon(Icons.Outlined.TableChart, contentDescription = "Metadata tables")
                        }
                    }
                    IconButton(
                        onClick = onCreateJob,
                        modifier = Modifier.tutorialAnchor("jobs.newJob")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "New job")
                    }
                    if (isSignedIn) {
                        TextButton(onClick = viewModel::syncNow) { Text("Sync Now") }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ListSearchField(
                value = viewModel.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                placeholder = "Search jobs",
                testTag = "jobSearchField"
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .tutorialAnchor("jobs.list")
            ) {
                items(jobs, key = { it.clientId }) { job ->
                    JobRow(job, isSignedIn, projectLabels[job.clientId], onClick = { onOpenJob(job.clientId) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun JobRow(job: JobEntity, isSignedIn: Boolean, projectLabel: String?, onClick: () -> Unit) {
    val syncBadge = when {
        job.serverId != null -> null
        isSignedIn -> "Pending sync"
        else -> "Local only"
    }
    val statusLabel = job.status.replace('_', ' ').replaceFirstChar { it.uppercase() }
    val subtitle = listOfNotNull(statusLabel, projectLabel, syncBadge).joinToString(" · ")
    ListItem(
        headlineContent = { Text(job.jobName?.takeIf { it.isNotBlank() } ?: "Untitled Job") },
        leadingContent = { Icon(Icons.Outlined.Assignment, contentDescription = null) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier
            .fillMaxWidth()
            .tutorialAnchor("job.row.${job.clientId.lowercase()}")
            .clickable(onClick = onClick)
    )
}
