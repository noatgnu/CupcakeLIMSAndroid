package info.proteo.cupcakelims.protocolsio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOBrowseItemDto
import info.proteo.cupcakelims.ui.search.ListSearchField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolsIOBrowseScreen(
    onBack: () -> Unit,
    onImported: (String) -> Unit,
    viewModel: ProtocolsIOBrowseViewModel = hiltViewModel()
) {
    LaunchedEffect(viewModel.importedClientId) {
        viewModel.importedClientId?.let(onImported)
    }

    val level = viewModel.level
    val title = when (level) {
        is ProtocolsIOBrowseLevel.Workspaces -> "Browse protocols.io"
        is ProtocolsIOBrowseLevel.Workspace -> level.title
        is ProtocolsIOBrowseLevel.Folder -> level.title
    }
    val showingSearch = level is ProtocolsIOBrowseLevel.Workspaces && viewModel.searchText.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = { if (!viewModel.goBackWithinBrowse()) onBack() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (level is ProtocolsIOBrowseLevel.Workspaces) {
                ListSearchField(
                    value = viewModel.searchText,
                    onValueChange = viewModel::onSearchTextChange,
                    placeholder = "Search protocols.io",
                    testTag = "protocolsIOSearchField"
                )
            }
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
            if (viewModel.isImporting) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                    Text("Importing…")
                }
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (showingSearch) {
                    items(viewModel.searchResults, key = { it.rowKey }) { item ->
                        ProtocolsIOItemRow(item, onImport = { viewModel.importProtocol(item) })
                    }
                } else when (level) {
                    is ProtocolsIOBrowseLevel.Workspaces -> items(viewModel.workspaces, key = { it.uri }) { workspace ->
                        ListItem(
                            headlineContent = { Text(workspace.title) },
                            supportingContent = {
                                if (workspace.description.isNotBlank()) Text(workspace.description)
                            },
                            modifier = Modifier.clickable { viewModel.openWorkspace(workspace.uri, workspace.title) }
                        )
                    }
                    else -> items(viewModel.items, key = { it.rowKey }) { item ->
                        if (item.isFolder) {
                            ListItem(
                                headlineContent = { Text(item.title) },
                                leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                modifier = Modifier.clickable { viewModel.openFolder(item.guid ?: "", item.title) }
                            )
                        } else {
                            ProtocolsIOItemRow(item, onImport = { viewModel.importProtocol(item) })
                        }
                    }
                }
            }
            if (!showingSearch && (viewModel.page > 1 || viewModel.hasNext)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = viewModel::previousPage, enabled = viewModel.page > 1) {
                        Text("Previous")
                    }
                    Text("Page ${viewModel.page}", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = viewModel::nextPage, enabled = viewModel.hasNext) {
                        Text("Next")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtocolsIOItemRow(item: ProtocolsIOBrowseItemDto, onImport: () -> Unit) {
    val importable = item.importable != false
    ListItem(
        headlineContent = { Text(item.title) },
        supportingContent = {
            val type = item.protocolType
            if (!type.isNullOrBlank() && type != "protocol") {
                Text(type.replaceFirstChar { it.uppercase() })
            }
        },
        trailingContent = {
            if (!importable) {
                Text("Not importable", style = MaterialTheme.typography.bodySmall)
            } else {
                Icon(Icons.Outlined.CloudDownload, contentDescription = "Import")
            }
        },
        modifier = Modifier.clickable(enabled = importable, onClick = onImport)
    )
}
