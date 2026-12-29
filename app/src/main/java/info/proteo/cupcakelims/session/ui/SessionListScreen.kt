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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Add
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
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionListScreen(
    onBack: (() -> Unit)?,
    onCreateSession: () -> Unit,
    onOpenSession: (String) -> Unit,
    viewModel: SessionListViewModel = hiltViewModel()
) {
    val sessions by viewModel.sessions.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleSessions = filterBySearch(sessions, searchQuery) { listOf(it.name, it.status) }
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    val protocolTitles by viewModel.protocolTitles.collectAsState()
    TutorialScreenEffect("sessionList")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sessions") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onCreateSession) {
                        Icon(Icons.Outlined.Add, contentDescription = "New session")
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
                placeholder = "Search sessions",
                testTag = "sessionSearchField"
            )
            if (visibleSessions.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(visibleSessions, key = { it.clientId }) { session ->
                    SessionRow(session, isSignedIn, protocolTitles[session.clientId].orEmpty(), onClick = { onOpenSession(session.clientId) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SessionRow(session: SessionEntity, isSignedIn: Boolean, protocolTitles: List<String>, onClick: () -> Unit) {
    val subtitle = buildString {
        append(
            when {
                session.serverId != null -> session.status
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        if (protocolTitles.isNotEmpty()) {
            append(" · ${protocolTitles.joinToString(", ")}")
        } else if (session.protocolClientIds.isNotEmpty()) {
            append(" · ${session.protocolClientIds.size} protocol(s)")
        }
    }
    ListItem(
        headlineContent = { Text(session.name?.takeIf { it.isNotBlank() } ?: "Untitled Session") },
        leadingContent = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
