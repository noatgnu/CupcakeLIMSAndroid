package info.proteo.cupcakelims.protocol.ui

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocol.data.ProtocolEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolListScreen(
    onBack: () -> Unit,
    onCreateProtocol: () -> Unit,
    onOpenProtocol: (String) -> Unit,
    viewModel: ProtocolListViewModel = hiltViewModel()
) {
    val protocols by viewModel.protocols.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Protocols") },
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
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f).testTag("protocolList")) {
                items(protocols, key = { it.clientId }) { protocol ->
                    ProtocolRow(protocol, isSignedIn, onClick = { onOpenProtocol(protocol.clientId) })
                    HorizontalDivider()
                }
            }
            Button(
                onClick = onCreateProtocol,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("newProtocolButton")
            ) {
                Text("New Protocol")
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
        supportingContent = badge?.let { { Text(it, color = MaterialTheme.colorScheme.secondary) } },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("protocolListItem_${protocol.clientId}")
    )
}
