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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageLocationScreen(
    onBack: () -> Unit,
    onOpenLocation: (Long) -> Unit,
    onCreateLocation: (Long?) -> Unit,
    onEditLocation: (Long?, Long) -> Unit,
    onOpenReagent: (String) -> Unit,
    onCreateReagent: (Long) -> Unit,
    viewModel: StorageLocationViewModel = hiltViewModel()
) {
    val children by viewModel.children.collectAsState()
    val reagents by viewModel.reagents.collectAsState()
    val current = viewModel.currentLocation

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current?.name ?: "Storage") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    if (viewModel.parentServerId != null) {
                        TextButton(onClick = { onEditLocation(current?.parentId, viewModel.parentServerId) }) {
                            Text("Edit")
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
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(children, key = { "loc-${it.serverId}" }) { location ->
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
                    if (reagents.isEmpty()) {
                        item(key = "reagents-empty") {
                            Text(
                                "No reagents.",
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    items(reagents, key = { "reagent-${it.clientId}" }) { reagent ->
                        StoredReagentRow(reagent, onClick = { onOpenReagent(reagent.clientId) })
                        HorizontalDivider()
                    }
                }
            }
            Button(
                onClick = { onCreateLocation(viewModel.parentServerId) },
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("New Location")
            }
            if (viewModel.parentServerId != null) {
                OutlinedButton(
                    onClick = { onCreateReagent(viewModel.parentServerId) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 0.dp).padding(bottom = 16.dp)
                ) {
                    Text("Add Reagent")
                }
            }
        }
    }
}

@Composable
private fun StorageLocationRow(location: StorageLocationEntity, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(location.name) },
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
        supportingContent = { Text(subtitle, color = subtitleColor) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
