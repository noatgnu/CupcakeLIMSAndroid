package info.proteo.cupcakelims.access.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.access.data.AccessRole
import info.proteo.cupcakelims.access.data.AccessTarget
import info.proteo.cupcakelims.access.data.Grantee

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessManagementScreen(
    target: AccessTarget,
    onBack: () -> Unit
) {
    val viewModel: AccessManagementViewModel = hiltViewModel(
        key = "access_${target::class.simpleName}_${target.serverId}",
        creationCallback = { factory: AccessManagementViewModel.Factory -> factory.create(target) }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manage Access") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (viewModel.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
            ) {
                if (viewModel.isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                viewModel.state.ownerUsername?.let { owner ->
                    SectionHeader("Owner")
                    ListItem(headlineContent = { Text(owner) })
                    HorizontalDivider()
                }

                SectionHeader("Editors")
                GranteeList(
                    grantees = viewModel.state.editors,
                    emptyLabel = "No editors",
                    role = AccessRole.EDITOR,
                    onRemove = viewModel::removeGrantee
                )

                SectionHeader("Viewers")
                GranteeList(
                    grantees = viewModel.state.viewers,
                    emptyLabel = "No viewers",
                    role = AccessRole.VIEWER,
                    onRemove = viewModel::removeGrantee
                )

                SectionHeader("Add Person")
                OutlinedTextField(
                    value = viewModel.searchText,
                    onValueChange = viewModel::onSearchTextChange,
                    label = { Text("Search users…") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("accessSearchUsersField")
                )

                if (viewModel.isSearching) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator() }
                } else {
                    viewModel.searchResults.forEach { user ->
                        ListItem(
                            headlineContent = { Text(user.username) },
                            trailingContent = {
                                Row {
                                    TextButton(
                                        onClick = { viewModel.addUser(user, AccessRole.EDITOR) },
                                        modifier = Modifier.testTag("addAsEditorButton_${user.username}")
                                    ) { Text("Editor") }
                                    TextButton(
                                        onClick = { viewModel.addUser(user, AccessRole.VIEWER) },
                                        modifier = Modifier.testTag("addAsViewerButton_${user.username}")
                                    ) { Text("Viewer") }
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Couldn't update access") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@Composable
private fun GranteeList(
    grantees: List<Grantee>,
    emptyLabel: String,
    role: AccessRole,
    onRemove: (Grantee, AccessRole) -> Unit
) {
    if (grantees.isEmpty()) {
        ListItem(
            headlineContent = {
                Text(emptyLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        )
        HorizontalDivider()
        return
    }
    grantees.forEach { grantee ->
        ListItem(
            headlineContent = { Text(grantee.username) },
            trailingContent = {
                IconButton(
                    onClick = { onRemove(grantee, role) },
                    modifier = Modifier.testTag(
                        if (role == AccessRole.EDITOR) {
                            "removeEditorButton_${grantee.username}"
                        } else {
                            "removeViewerButton_${grantee.username}"
                        }
                    )
                ) {
                    Icon(
                        Icons.Outlined.RemoveCircleOutline,
                        contentDescription = if (role == AccessRole.EDITOR) {
                            "Remove editor ${grantee.username}"
                        } else {
                            "Remove viewer ${grantee.username}"
                        },
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            },
            modifier = Modifier.testTag(
                if (role == AccessRole.EDITOR) {
                    "editorRow_${grantee.username}"
                } else {
                    "viewerRow_${grantee.username}"
                }
            )
        )
        HorizontalDivider()
    }
}
