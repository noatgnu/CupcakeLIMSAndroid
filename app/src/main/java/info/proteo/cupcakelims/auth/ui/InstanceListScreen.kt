package info.proteo.cupcakelims.auth.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import info.proteo.cupcakelims.core.storage.KnownInstance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstanceListScreen(
    onAddInstance: () -> Unit,
    onNeedsLogin: (String) -> Unit,
    onSignedIn: () -> Unit,
    viewModel: InstanceListViewModel = hiltViewModel()
) {
    val instances by viewModel.knownInstances.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Cupcake Instances") }) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(instances, key = { it.id }) { instance ->
                    InstanceRow(
                        instance = instance,
                        onClick = {
                            viewModel.selectInstance(
                                instance = instance,
                                onNeedsLogin = { onNeedsLogin(instance.id) },
                                onSignedIn = onSignedIn
                            )
                        },
                        onRemove = { viewModel.removeInstance(instance) }
                    )
                    HorizontalDivider()
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(onClick = onAddInstance, modifier = Modifier.fillMaxWidth()) {
                    Text("Add Instance")
                }
                OutlinedButton(
                    onClick = { viewModel.continueOffline(onSignedIn) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue Offline")
                }
            }
        }
    }
}

@Composable
private fun InstanceRow(instance: KnownInstance, onClick: () -> Unit, onRemove: () -> Unit) {
    ListItem(
        headlineContent = { Text(instance.label) },
        supportingContent = {
            Text(instance.lastUsername?.let { "${instance.baseUrl} · $it" } ?: instance.baseUrl)
        },
        trailingContent = {
            TextButton(onClick = onRemove) {
                Text("Remove")
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
