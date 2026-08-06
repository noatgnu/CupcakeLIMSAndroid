package info.proteo.cupcakelims.session.ui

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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.session.data.SessionEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionListScreen(
    onBack: () -> Unit,
    onCreateSession: () -> Unit,
    onOpenSession: (String) -> Unit,
    viewModel: SessionListViewModel = hiltViewModel()
) {
    val sessions by viewModel.sessions.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sessions") },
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
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(sessions, key = { it.clientId }) { session ->
                    SessionRow(session, isSignedIn, onClick = { onOpenSession(session.clientId) })
                    HorizontalDivider()
                }
            }
            Button(
                onClick = onCreateSession,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("New Session")
            }
        }
    }
}

@Composable
private fun SessionRow(session: SessionEntity, isSignedIn: Boolean, onClick: () -> Unit) {
    val subtitle = buildString {
        append(
            when {
                session.serverId != null -> session.status
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        if (session.protocolClientIds.isNotEmpty()) {
            append(" · ${session.protocolClientIds.size} protocol(s)")
        }
    }
    ListItem(
        headlineContent = { Text(session.name?.takeIf { it.isNotBlank() } ?: "Untitled Session") },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
