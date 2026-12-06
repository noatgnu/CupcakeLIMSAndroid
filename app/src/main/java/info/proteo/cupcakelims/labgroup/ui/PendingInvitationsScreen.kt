package info.proteo.cupcakelims.labgroup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.labgroup.data.LabGroupInvitationDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingInvitationsScreen(
    onBack: () -> Unit,
    viewModel: PendingInvitationsViewModel = hiltViewModel()
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pending Invitations") },
                navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (!viewModel.isLoading && viewModel.invitations.isEmpty() && viewModel.errorMessage == null) {
                Text("No Pending Invitations", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                Text(
                    "Lab group invitations sent to your account's email will appear here.",
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(viewModel.invitations, key = { it.id }) { invitation ->
                    InvitationRow(
                        invitation,
                        isResponding = viewModel.respondingToId == invitation.id,
                        onAccept = { viewModel.accept(invitation.id) },
                        onDecline = { viewModel.reject(invitation.id) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun InvitationRow(
    invitation: LabGroupInvitationDto,
    isResponding: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(invitation.labGroupName ?: "Lab Group", style = MaterialTheme.typography.titleMedium)
        Text(
            "Invited by ${invitation.inviterName ?: "unknown"}",
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
        )
        invitation.message?.takeIf { it.isNotBlank() }?.let {
            Text(it, modifier = Modifier.padding(bottom = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAccept, enabled = !isResponding) { Text("Accept") }
            TextButton(onClick = onDecline, enabled = !isResponding) {
                Text("Decline", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
