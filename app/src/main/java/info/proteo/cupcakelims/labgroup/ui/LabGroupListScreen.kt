package info.proteo.cupcakelims.labgroup.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabGroupListScreen(
    onBack: (() -> Unit)?,
    onCreateLabGroup: () -> Unit,
    onOpenLabGroup: (Long) -> Unit,
    onOpenPendingInvitations: () -> Unit,
    viewModel: LabGroupListViewModel = hiltViewModel()
) {
    val labGroups by viewModel.labGroups.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleLabgroups = filterBySearch(labGroups, searchQuery) { listOf(it.name, it.description) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lab Groups") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onCreateLabGroup) {
                        Icon(Icons.Outlined.Add, contentDescription = "New lab group")
                    }
                    TextButton(onClick = onOpenPendingInvitations) { Text("Invites") }
                    TextButton(onClick = viewModel::syncNow) { Text("Sync Now") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ListSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search lab groups",
                testTag = "labGroupSearchField"
            )
            if (visibleLabgroups.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(visibleLabgroups, key = { it.serverId }) { group ->
                    LabGroupRow(group, onClick = { onOpenLabGroup(group.serverId) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun LabGroupRow(group: LabGroupEntity, onClick: () -> Unit) {
    val subtitle = buildString {
        append("${group.memberCount} member(s)")
        if (group.isCreator) append(" · Creator")
    }
    ListItem(
        headlineContent = { Text(group.name) },
        leadingContent = { Icon(Icons.Outlined.Group, contentDescription = null) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
