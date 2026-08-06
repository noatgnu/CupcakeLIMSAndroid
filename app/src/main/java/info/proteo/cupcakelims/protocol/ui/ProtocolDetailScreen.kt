package info.proteo.cupcakelims.protocol.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolDetailScreen(
    onBack: () -> Unit,
    onOpenSection: (String) -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: ProtocolDetailViewModel = hiltViewModel()
) {
    val protocolWithSections by viewModel.protocolWithSections.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(protocolWithSections?.protocol?.protocolTitle ?: "Protocol") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = { TextButton(onClick = onEdit) { Text("Edit") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            protocolWithSections?.protocol?.protocolDescription?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = true)) {
                val sections = protocolWithSections?.sections.orEmpty().sortedBy { it.order }
                items(sections, key = { it.clientId }) { section ->
                    SectionRow(
                        section,
                        isSignedIn,
                        onClick = { onOpenSection(section.clientId) },
                        onEdit = { viewModel.openEditSectionDialog(section) },
                        onDelete = { viewModel.deleteSection(section.clientId) }
                    )
                    HorizontalDivider()
                }
            }
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Button(
                onClick = viewModel::openAddSectionDialog,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("Add Section")
            }
            OutlinedButton(
                onClick = viewModel::openDeleteProtocolDialog,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 0.dp)
            ) {
                Text("Delete Protocol", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (viewModel.showDeleteProtocolDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteProtocolDialog,
            title = { Text("Delete Protocol?") },
            text = { Text("This deletes all of its sections and steps too. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deleteProtocol(onDeleted) },
                    enabled = !viewModel.isDeletingProtocol
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteProtocolDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showAddSectionDialog) {
        val isEditing = viewModel.editingSectionClientId != null
        AlertDialog(
            onDismissRequest = viewModel::dismissAddSectionDialog,
            title = { Text(if (isEditing) "Edit Section" else "Add Section") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.newSectionDescription,
                        onValueChange = viewModel::onNewSectionDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveSection,
                    enabled = viewModel.newSectionDescription.isNotBlank() && !viewModel.isSaving
                ) { Text(if (isEditing) "Save" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddSectionDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionRow(
    section: ProtocolSectionEntity,
    isSignedIn: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val subtitle = buildString {
        append(
            when {
                section.serverId != null -> "Synced"
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        section.sectionDuration?.let { append(" · ${it / 60} min") }
    }
    ListItem(
        headlineContent = { Text(section.sectionDescription?.takeIf { it.isNotBlank() } ?: "Untitled Section") },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Row {
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
