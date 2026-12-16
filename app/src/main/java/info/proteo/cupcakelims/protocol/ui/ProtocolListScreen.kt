package info.proteo.cupcakelims.protocol.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDownload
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.ui.search.filterBySearch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolListScreen(
    onBack: (() -> Unit)?,
    onCreateProtocol: () -> Unit,
    onImportProtocol: () -> Unit,
    onBrowseProtocolsIO: () -> Unit,
    onOpenProtocol: (String) -> Unit,
    viewModel: ProtocolListViewModel = hiltViewModel()
) {
    val protocols by viewModel.protocols.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleProtocols = filterBySearch(protocols, searchQuery) {
        listOf(it.protocolTitle, it.protocolDescription)
    }

    TutorialScreenEffect("protocolList")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Protocols") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    var showImportMenu by rememberSaveable { mutableStateOf(false) }
                    IconButton(
                        onClick = { showImportMenu = true },
                        modifier = Modifier.testTag("importProtocolButton")
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = "Import protocol")
                    }
                    DropdownMenu(expanded = showImportMenu, onDismissRequest = { showImportMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("From a Link…") },
                            onClick = { showImportMenu = false; onImportProtocol() }
                        )
                        DropdownMenuItem(
                            text = { Text("Browse My Account…") },
                            onClick = { showImportMenu = false; onBrowseProtocolsIO() }
                        )
                    }
                    IconButton(
                        onClick = onCreateProtocol,
                        modifier = Modifier
                            .testTag("newProtocolButton")
                            .tutorialAnchor("protocols.newProtocol", setTestTag = false)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "New protocol")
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
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search protocols",
                testTag = "protocolSearchField"
            )
            if (visibleProtocols.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f).testTag("protocolList")) {
                items(visibleProtocols, key = { it.clientId }) { protocol ->
                    ProtocolRow(protocol, isSignedIn, onClick = { onOpenProtocol(protocol.clientId) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ProtocolRow(protocol: ProtocolEntity, isSignedIn: Boolean, onClick: () -> Unit) {
    val badge = when {
        protocol.serverId != null -> null
        isSignedIn -> "Pending sync"
        else -> "Local only"
    }
    ListItem(
        headlineContent = { Text(protocol.protocolTitle) },
        leadingContent = { Icon(Icons.Outlined.ListAlt, contentDescription = null) },
        supportingContent = badge?.let { { Text(it, color = MaterialTheme.colorScheme.secondary) } },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("protocolListItem_${protocol.clientId}")
            .tutorialAnchor("protocol.row.${protocol.clientId.lowercase()}", setTestTag = false)
    )
}
