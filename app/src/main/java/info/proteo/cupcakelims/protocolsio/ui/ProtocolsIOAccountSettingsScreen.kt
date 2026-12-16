package info.proteo.cupcakelims.protocolsio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolsIOAccountSettingsScreen(
    onBack: () -> Unit,
    viewModel: ProtocolsIOAccountSettingsViewModel = hiltViewModel()
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("protocols.io") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (viewModel.status?.connected == true) {
                        var overflowOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { overflowOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Disconnect", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Logout,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    enabled = !viewModel.isDisconnecting,
                                    modifier = Modifier.semantics { contentDescription = "disconnectProtocolsIOAccountButton" },
                                    onClick = { overflowOpen = false; viewModel.disconnect() }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            val status = viewModel.status
            if (viewModel.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(top = 16.dp).semantics {
                        contentDescription = "protocolsIOAccountLoading"
                    }
                )
            } else if (status?.connected == true) {
                ListItem(
                    headlineContent = { Text(status.name?.takeIf { it.isNotBlank() } ?: status.username.orEmpty()) },
                    supportingContent = { status.lastUsedAt?.let { Text("Last used: $it") } }
                )
                if (viewModel.isDisconnecting) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 12.dp).size(18.dp), strokeWidth = 2.dp)
                }
            } else {
                Text(
                    "Connect your protocols.io account to import protocols, export Cupcake protocols " +
                        "and sessions, and search protocols.io reagents and units from metadata columns.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp)
                )
                OutlinedTextField(
                    value = viewModel.accessToken,
                    onValueChange = viewModel::onAccessTokenChange,
                    label = { Text("Access Token") },
                    singleLine = true,
                    enabled = !viewModel.isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .semantics { contentDescription = "protocolsIOAccessTokenField" }
                )
                viewModel.errorMessage?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Button(
                    onClick = viewModel::connect,
                    enabled = viewModel.accessToken.isNotBlank() && !viewModel.isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .semantics { contentDescription = "connectProtocolsIOAccountButton" }
                ) {
                    if (viewModel.isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Connect")
                    }
                }
            }
        }
        }
    }
}
