package info.proteo.cupcakelims.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSwitchInstance: () -> Unit,
    onSignedOut: () -> Unit,
    onOpenProtocols: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenJobs: () -> Unit,
    onOpenLabGroups: () -> Unit,
    onOpenInstruments: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenApiTokens: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenAppearance: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val activeContext by viewModel.activeContext.collectAsState()
    val metadata by viewModel.metadata.collectAsState()
    val isForceOffline by viewModel.isForceOffline.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Cupcake") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (val ctx = activeContext) {
                is ActiveContext.Instance -> {
                    Text(ctx.instance.label, style = MaterialTheme.typography.titleLarge)
                    Text(ctx.instance.baseUrl, style = MaterialTheme.typography.bodySmall)
                    metadata?.let { meta ->
                        Text("Signed in as ${meta.username ?: "unknown"}")
                        meta.email?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                is ActiveContext.Standalone -> {
                    Text("Offline / Standalone", style = MaterialTheme.typography.titleLarge)
                    Text("Not connected to a server.", style = MaterialTheme.typography.bodySmall)
                }
                ActiveContext.None -> {
                    Text("No active instance", style = MaterialTheme.typography.titleLarge)
                }
            }

            HorizontalDivider()

            if (activeContext is ActiveContext.Instance) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Force Offline")
                    Switch(checked = isForceOffline, onCheckedChange = viewModel::setForceOffline)
                }
            }

            Button(onClick = onOpenProtocols, modifier = Modifier.fillMaxWidth()) {
                Text("Protocols")
            }
            Button(onClick = onOpenSessions, modifier = Modifier.fillMaxWidth()) {
                Text("Sessions")
            }
            Button(onClick = onOpenJobs, modifier = Modifier.fillMaxWidth()) {
                Text("Jobs")
            }
            Button(onClick = onOpenAppearance, modifier = Modifier.fillMaxWidth()) {
                Text("Appearance")
            }
            if (activeContext is ActiveContext.Instance) {
                Button(onClick = onOpenLabGroups, modifier = Modifier.fillMaxWidth()) {
                    Text("Lab Groups")
                }
                Button(onClick = onOpenInstruments, modifier = Modifier.fillMaxWidth()) {
                    Text("Instruments")
                }
                Button(onClick = onOpenAccountSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Account")
                }
                Button(onClick = onOpenApiTokens, modifier = Modifier.fillMaxWidth()) {
                    Text("API Tokens")
                }
                Button(onClick = onOpenStorage, modifier = Modifier.fillMaxWidth()) {
                    Text("Storage")
                }
            }

            OutlinedButton(onClick = onSwitchInstance, modifier = Modifier.fillMaxWidth()) {
                Text("Switch Instance")
            }
            OutlinedButton(
                onClick = { viewModel.signOut(onSignedOut) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Sign Out")
            }
        }
    }
}
