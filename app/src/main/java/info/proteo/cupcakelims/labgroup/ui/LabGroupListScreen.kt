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
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabGroupListScreen(
    onBack: () -> Unit,
    onCreateLabGroup: () -> Unit,
    onOpenLabGroup: (Long) -> Unit,
    onOpenPendingInvitations: () -> Unit,
    viewModel: LabGroupListViewModel = hiltViewModel()
) {
    val labGroups by viewModel.labGroups.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lab Groups") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    TextButton(onClick = onOpenPendingInvitations) { Text("Invites") }
                    TextButton(onClick = viewModel::syncNow) { Text("Sync Now") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(labGroups, key = { it.serverId }) { group ->
                    LabGroupRow(group, onClick = { onOpenLabGroup(group.serverId) })
                    HorizontalDivider()
                }
            }
            Button(
                onClick = onCreateLabGroup,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("New Lab Group")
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
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
