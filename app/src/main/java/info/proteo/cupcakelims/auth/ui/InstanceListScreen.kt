package info.proteo.cupcakelims.auth.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.window.core.layout.WindowWidthSizeClass
import info.proteo.cupcakelims.R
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

    val instancesEmpty = instances.isEmpty()

    Scaffold(
        topBar = {
            if (!instancesEmpty) {
                TopAppBar(title = { Text("Cupcake Instances") })
            }
        }
    ) { padding ->
        val isWide = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass !=
            WindowWidthSizeClass.COMPACT

        if (instances.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.widthIn(max = 440.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_cupcake_logo),
                        contentDescription = null,
                        modifier = Modifier.size(140.dp)
                    )
                    Text(
                        "Cupcake",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    Text(
                        "Connect to a lab server, or work offline on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, bottom = 32.dp)
                    )
                    StartActions(
                        isWide = isWide,
                        onAddInstance = onAddInstance,
                        onContinueOffline = { viewModel.continueOffline(onSignedIn) }
                    )
                }
            }
        } else {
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
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    StartActions(
                        isWide = isWide,
                        onAddInstance = onAddInstance,
                        onContinueOffline = { viewModel.continueOffline(onSignedIn) }
                    )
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

@Composable
private fun StartActions(
    isWide: Boolean,
    onAddInstance: () -> Unit,
    onContinueOffline: () -> Unit
) {
    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onAddInstance, modifier = Modifier.weight(1f)) {
                Text("Add Instance")
            }
            OutlinedButton(onClick = onContinueOffline, modifier = Modifier.weight(1f)) {
                Text("Continue Offline")
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onAddInstance, modifier = Modifier.fillMaxWidth()) {
                Text("Add Instance")
            }
            OutlinedButton(onClick = onContinueOffline, modifier = Modifier.fillMaxWidth()) {
                Text("Continue Offline")
            }
        }
    }
}
