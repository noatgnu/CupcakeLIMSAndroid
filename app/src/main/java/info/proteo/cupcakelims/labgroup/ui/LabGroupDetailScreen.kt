package info.proteo.cupcakelims.labgroup.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import info.proteo.cupcakelims.labgroup.data.MemberDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabGroupDetailScreen(
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onLeft: () -> Unit,
    viewModel: LabGroupDetailViewModel = hiltViewModel()
) {
    val group by viewModel.labGroup.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(group?.name ?: "Lab Group") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    if (group?.canManage == true) {
                        TextButton(onClick = { onEdit(viewModel.serverId) }) { Text("Edit") }
                    }
                }
            )
        }
    ) { padding ->
        val current = group ?: return@Scaffold
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            current.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text("Members: ${current.memberCount}", modifier = Modifier.padding(bottom = 4.dp))
            Text("Sub-groups: ${current.subGroupsCount}", modifier = Modifier.padding(bottom = 4.dp))
            Text(
                "Allows Member Invites: ${if (current.allowMemberInvites) "Yes" else "No"}",
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                "Allows Job Processing: ${if (current.allowProcessJobs) "Yes" else "No"}",
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Text("Members", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (!viewModel.isLoadingMembers && viewModel.members.isEmpty() && viewModel.errorMessage == null) {
                Text("No members.", color = MaterialTheme.colorScheme.secondary)
            }
            viewModel.members.forEach { member ->
                MemberRow(
                    member,
                    canManage = current.canManage,
                    onRemove = { viewModel.requestRemoveMember(member) }
                )
                HorizontalDivider()
            }

            if (current.canInvite) {
                Button(
                    onClick = viewModel::openInviteDialog,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                ) {
                    Text("Invite Member…")
                }
            }

            if (!current.isCreator && current.isMember) {
                TextButton(
                    onClick = viewModel::requestLeaveGroup,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Leave Lab Group", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (viewModel.showInviteDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissInviteDialog,
            title = { Text("Invite Member") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.inviteEmail,
                        onValueChange = viewModel::onInviteEmailChange,
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = viewModel.inviteMessage,
                        onValueChange = viewModel::onInviteMessageChange,
                        label = { Text("Message (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.inviteError?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::sendInvite,
                    enabled = viewModel.canSaveInvite && !viewModel.isInviting
                ) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInviteDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.memberPendingRemoval?.let { member ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveMember,
            title = { Text("Remove Member?") },
            text = { Text("Remove ${member.username} from this lab group?") },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmRemoveMember,
                    enabled = !viewModel.isRemovingMember
                ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRemoveMember) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLeaveConfirm,
            title = { Text("Leave Lab Group?") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.leaveGroup(onLeft) },
                    enabled = !viewModel.isLeaving
                ) { Text("Leave", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLeaveConfirm) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MemberRow(member: MemberDto, canManage: Boolean, onRemove: () -> Unit) {
    val displayName = listOfNotNull(member.firstName, member.lastName).joinToString(" ").ifBlank { member.username }
    ListItem(
        headlineContent = { Text(displayName) },
        supportingContent = { Text(member.username) },
        trailingContent = {
            if (canManage) {
                TextButton(onClick = onRemove) { Text("Remove") }
            }
        }
    )
}
