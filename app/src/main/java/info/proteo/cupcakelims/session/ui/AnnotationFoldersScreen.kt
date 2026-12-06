package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.session.data.AnnotationFolderDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationFoldersScreen(
    sessionClientId: String,
    folderId: Long?,
    onBack: () -> Unit,
    onOpenFolder: (Long) -> Unit,
    viewModel: AnnotationFoldersViewModel = hiltViewModel<AnnotationFoldersViewModel, AnnotationFoldersViewModel.Factory>(
        key = "folders_${sessionClientId}_${folderId ?: "root"}",
        creationCallback = { factory -> factory.create(sessionClientId, folderId) }
    )
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(viewModel.currentFolder?.folderName ?: "Folders") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::openNewFolderDialog) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New folder")
                    }
                    IconButton(onClick = viewModel::openNewNoteDialog, enabled = !viewModel.isRoot) {
                        Icon(Icons.Outlined.NoteAdd, contentDescription = "New note")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            if (viewModel.isLoading) {
                Text("Loading…", modifier = Modifier.padding(16.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(viewModel.folders, key = { "folder_${it.id}" }) { folder ->
                    FolderRow(
                        folder = folder,
                        onOpen = { onOpenFolder(folder.id) },
                        onRename = { viewModel.openRenameDialog(folder) },
                        onMove = { viewModel.openMoveDialog(folder) },
                        onDelete = { viewModel.deleteFolder(folder) }
                    )
                    HorizontalDivider()
                }
                if (!viewModel.isRoot) {
                    items(viewModel.notes, key = { "note_${it.id}" }) { note ->
                        Text(
                            note.annotation ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                        HorizontalDivider()
                    }
                }
                if (viewModel.isRoot && viewModel.folders.isEmpty() && !viewModel.isLoading) {
                    item {
                        Text(
                            "No folders yet. Folders must be entered to add notes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }

    if (viewModel.showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissNewFolderDialog,
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = viewModel.newFolderName,
                    onValueChange = viewModel::onNewFolderNameChange,
                    label = { Text("Folder Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::createFolder, enabled = viewModel.newFolderName.isNotBlank()) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissNewFolderDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showNewNoteDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissNewNoteDialog,
            title = { Text("New Note") },
            text = {
                OutlinedTextField(
                    value = viewModel.newNoteText,
                    onValueChange = viewModel::onNewNoteTextChange,
                    label = { Text("Note") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::createNote, enabled = viewModel.newNoteText.isNotBlank()) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissNewNoteDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.movingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMoveDialog,
            title = { Text("Move “${folder.folderName}”") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        viewModel.movePath.joinToString(" › ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (viewModel.canMoveUp) {
                        TextButton(onClick = viewModel::moveUpOneLevel) { Text("⬆ Up one level") }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    viewModel.moveErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    when {
                        viewModel.isMoveLoading -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
                        viewModel.moveCandidates.isEmpty() -> Text(
                            "No subfolders",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        else -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(viewModel.moveCandidates, key = { "move_${it.id}" }) { candidate ->
                                if (candidate.id == folder.id) {
                                    Text(
                                        "📁 ${candidate.folderName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                    )
                                } else {
                                    Text(
                                        "📁 ${candidate.folderName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.enterMoveDestination(candidate) }
                                            .padding(vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmMove, enabled = !viewModel.isMoving && !viewModel.isMoveLoading) {
                    Text("Move to ${viewModel.moveDestinationName}")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMoveDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.renamingFolder?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissRenameDialog,
            title = { Text("Rename Folder") },
            text = {
                OutlinedTextField(
                    value = viewModel.renameFolderName,
                    onValueChange = viewModel::onRenameFolderNameChange,
                    label = { Text("Folder Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::renameFolder, enabled = viewModel.renameFolderName.isNotBlank()) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRenameDialog) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FolderRow(
    folder: AnnotationFolderDto,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    ListItem(
        headlineContent = { Text(folder.folderName) },
        supportingContent = {
            Text("${folder.childFoldersCount} folder(s) · ${folder.annotationsCount} note(s)")
        },
        leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
        trailingContent = {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Folder actions")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                        onClick = { menuOpen = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    )
}
