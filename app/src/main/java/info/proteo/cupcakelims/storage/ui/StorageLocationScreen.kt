package info.proteo.cupcakelims.storage.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Edit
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageLocationScreen(
    parentServerId: Long?,
    onBack: (() -> Unit)?,
    onOpenLocation: (Long) -> Unit,
    onCreateLocation: (Long?) -> Unit,
    onEditLocation: (Long?, Long) -> Unit,
    onOpenReagent: (String) -> Unit,
    onCreateReagent: (Long) -> Unit,
    viewModel: StorageLocationViewModel = hiltViewModel<StorageLocationViewModel, StorageLocationViewModel.Factory>(
        key = "storage_${parentServerId ?: "root"}",
        creationCallback = { factory -> factory.create(parentServerId) }
    )
) {
    val children by viewModel.children.collectAsState()
    val reagents by viewModel.reagents.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleChildren = filterBySearch(children, searchQuery) { listOf(it.name, it.description, it.objectType) }
    val visibleReagents = filterBySearch(reagents, searchQuery) { listOf(it.reagentName, it.reagentUnit) }
    val current = viewModel.currentLocation

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current?.name ?: "Storage") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onCreateLocation(viewModel.parentServerId) }) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New location")
                    }
                    viewModel.parentServerId?.let { parent ->
                        IconButton(onClick = { onCreateReagent(parent) }) {
                            Icon(Icons.Outlined.Science, contentDescription = "Add reagent")
                        }
                    }
                    if (viewModel.parentServerId != null) {
                        IconButton(onClick = { onEditLocation(current?.parentId, viewModel.parentServerId) }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit location")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            current?.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(16.dp))
            }
            ListSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search this location",
                testTag = "storageSearchField"
            )
            if (searchQuery.isNotBlank() && visibleChildren.isEmpty() && visibleReagents.isEmpty()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(visibleChildren, key = { "loc-${it.serverId}" }) { location ->
                    StorageLocationRow(location, onClick = { onOpenLocation(location.serverId) })
                    HorizontalDivider()
                }
                if (viewModel.parentServerId != null) {
                    item(key = "reagents-header") {
                        Text(
                            "Reagents",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    if (visibleReagents.isEmpty()) {
                        item(key = "reagents-empty") {
                            Text(
                                "No reagents.",
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    items(visibleReagents, key = { "reagent-${it.clientId}" }) { reagent ->
                        StoredReagentRow(reagent, onClick = { onOpenReagent(reagent.clientId) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageLocationRow(location: StorageLocationEntity, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(location.name) },
        leadingContent = { Icon(Icons.Outlined.Inventory2, contentDescription = null) },
        supportingContent = { Text(location.objectType.replaceFirstChar { it.uppercase() }, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}

@Composable
private fun StoredReagentRow(reagent: StoredReagentEntity, onClick: () -> Unit) {
    val subtitle = buildString {
        append("${reagent.quantity} ${reagent.reagentUnit}")
        if (reagent.currentQuantity != null && reagent.currentQuantity != reagent.quantity) {
            append(" (Current: ${reagent.currentQuantity} ${reagent.reagentUnit})")
        }
    }
    val subtitleColor = if (reagent.currentQuantity != null && reagent.currentQuantity != reagent.quantity) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    ListItem(
        headlineContent = { Text(reagent.reagentName) },
        leadingContent = { Icon(Icons.Outlined.Science, contentDescription = null) },
        supportingContent = { Text(subtitle, color = subtitleColor) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
