package info.proteo.cupcakelims.labgroup.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.labgroup.data.MemberDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabGroupDetailScreen(
    serverId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onManagePermissions: (Long) -> Unit,
    onLeft: () -> Unit,
    viewModel: LabGroupDetailViewModel = hiltViewModel<LabGroupDetailViewModel, LabGroupDetailViewModel.Factory>(
        key = serverId.toString(),
        creationCallback = { factory -> factory.create(serverId) }
    )
) {
    val group by viewModel.labGroup.collectAsState()
    val isStaff by viewModel.isStaff.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(group?.name ?: "Lab Group") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (group?.canManage == true) {
                        IconButton(onClick = { onEdit(viewModel.serverId) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit")
                    }
                    }
                    val canLeave = group?.let { !it.isCreator && it.isMember } == true
                    if (canLeave) {
                        var overflowOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { overflowOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Leave Lab Group", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Logout,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = { overflowOpen = false; viewModel.requestLeaveGroup() }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        val current = group ?: return@Scaffold
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState())) {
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
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("Invite Member…")
                }
            }

            if (current.canManage) {
                LaunchedEffect(viewModel.serverId) { viewModel.loadPendingInvitations() }
                if (viewModel.pendingInvitations.isNotEmpty()) {
                    Text(
                        "Pending Invitations",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                    )
                    viewModel.pendingInvitations.forEach { invitation ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("pendingInvitation_${invitation.invitedEmail}")
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(invitation.invitedEmail)
                                invitation.inviterName?.takeIf { it.isNotBlank() }?.let {
                                    Text("Invited by $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TextButton(
                                onClick = { viewModel.requestCancelInvitation(invitation) },
                                modifier = Modifier.testTag("cancelInvitation_${invitation.invitedEmail}")
                            ) { Text("Cancel Invite") }
                        }
                        HorizontalDivider()
                    }
                }
                OutlinedButton(
                    onClick = { onManagePermissions(viewModel.serverId) },
                    modifier = Modifier.padding(top = 8.dp).testTag("manageLabGroupPermissionsButton")
                ) {
                    Text("Manage Permissions…")
                }
            }

            if (isStaff) {
                Text(
                    "Add Member (Staff)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                )
                OutlinedTextField(
                    value = viewModel.addMemberSearchText,
                    onValueChange = viewModel::onAddMemberSearchTextChange,
                    label = { Text("Search users…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                viewModel.addMemberErrorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
                if (viewModel.isSearchingUsersToAdd) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
                } else {
                    viewModel.addMemberSearchResults.forEach { user ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(user.username, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { viewModel.addMember(user) },
                                enabled = !viewModel.isAddingMember
                            ) { Text("Add") }
                        }
                    }
                }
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

    viewModel.invitationPendingCancel?.let { invitation ->
        AlertDialog(
            onDismissRequest = viewModel::dismissCancelInvitation,
            title = { Text("Cancel Invitation?") },
            text = { Text("${invitation.invitedEmail} will no longer be able to join with this invitation.") },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmCancelInvitation,
                    enabled = !viewModel.isCancellingInvitation,
                    modifier = Modifier.testTag("confirmCancelInvitationButton")
                ) { Text("Cancel Invitation", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCancelInvitation) { Text("Keep") }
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
    val memberActions = buildList {
        if (canManage) {
            add(CustomAccessibilityAction("Remove") { onRemove(); true })
        }
    }
    ListItem(
        modifier = Modifier.semantics {
            if (memberActions.isNotEmpty()) {
                customActions = memberActions
            }
        },
        headlineContent = { Text(displayName) },
        supportingContent = { Text(member.username) },
        trailingContent = {
            if (canManage) {
                TextButton(onClick = onRemove) { Text("Remove") }
            }
        }
    )
}
