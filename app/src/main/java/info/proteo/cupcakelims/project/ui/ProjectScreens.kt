package info.proteo.cupcakelims.project.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import info.proteo.cupcakelims.transcription.data.DictationTermParent
import info.proteo.cupcakelims.transcription.ui.DictationTermsSection
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.ui.search.filterBySearch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectListScreen(
    onBack: (() -> Unit)?,
    onCreateProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    viewModel: ProjectListViewModel = hiltViewModel()
) {
    val projects by viewModel.projects.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleProjects = filterBySearch(projects, searchQuery) {
        listOf(it.projectName, it.projectDescription)
    }
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    TutorialScreenEffect("projectList")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Projects") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onCreateProject) {
                        Icon(Icons.Outlined.Add, contentDescription = "New project")
                    }
                    if (isSignedIn) {
                        TextButton(onClick = viewModel::syncNow) { Text("Sync Now") }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (projects.isEmpty()) {
                Text(
                    "No projects yet. Create one to organise jobs and sessions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            ListSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search projects",
                testTag = "projectSearchField"
            )
            if (visibleProjects.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(visibleProjects, key = { it.clientId }) { project ->
                    ProjectRow(project) { onOpenProject(project.clientId) }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ProjectRow(project: ProjectEntity, onClick: () -> Unit) {
    val subtitle = buildString {
        project.projectDescription?.takeIf { it.isNotBlank() }?.let { append(it) }
        if (isNotEmpty()) append(" · ")
        append("${project.sessionCount} session(s)")
        if (project.serverId == null) append(" · Local only")
    }
    ListItem(
        headlineContent = { Text(project.projectName) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .tutorialAnchor("project.row.${project.clientId.lowercase()}")
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: ProjectDetailViewModel = hiltViewModel<ProjectDetailViewModel, ProjectDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val project by viewModel.project.collectAsState()

    TutorialScreenEffect("projectDetail:${clientId.lowercase()}")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.projectName ?: "Project") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::openEdit, enabled = project?.serverId != null) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit project")
                    }
                    var overflowOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Delete project", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = { overflowOpen = false; viewModel.openDeleteDialog() }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text(project?.projectName.orEmpty()) },
                overlineContent = { Text("Name") }
            )
            HorizontalDivider()
            ListItem(
                headlineContent = {
                    Text(project?.projectDescription?.takeIf { it.isNotBlank() } ?: "No description")
                },
                overlineContent = { Text("Description") }
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("${project?.sessionCount ?: 0}") },
                overlineContent = { Text("Sessions") }
            )
            HorizontalDivider()
            project?.let { current ->
                DictationTermsSection(
                    parent = DictationTermParent.Project(current.clientId, current.serverId),
                    title = "Dictation Terms",
                    footer = "Names to recognise when dictating notes in this project's sessions. Everyone in the project shares these."
                )
            }
            viewModel.errorMessage?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    if (viewModel.isEditing) {
        AlertDialog(
            onDismissRequest = viewModel::dismissEdit,
            title = { Text("Edit Project") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.editName,
                        onValueChange = viewModel::onEditNameChange,
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = viewModel.editDescription,
                        onValueChange = viewModel::onEditDescriptionChange,
                        label = { Text("Description") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::saveEdit, enabled = viewModel.editName.isNotBlank()) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissEdit) { Text("Cancel") } }
        )
    }

    if (viewModel.showDeleteDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDialog,
            title = { Text("Delete Project?") },
            text = { Text("This removes the project from the server.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteProject(onDeleted) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissDeleteDialog) { Text("Cancel") } }
        )
    }
}
