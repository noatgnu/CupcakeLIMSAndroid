package info.proteo.cupcakelims.labgroup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LabGroupPermissionsScreen(
    labGroupId: Long,
    onBack: () -> Unit,
    viewModel: LabGroupPermissionsViewModel = hiltViewModel<LabGroupPermissionsViewModel, LabGroupPermissionsViewModel.Factory>(
        key = "permissions-$labGroupId",
        creationCallback = { factory -> factory.create(labGroupId) }
    )
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manage Permissions") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                viewModel.isLoading -> CircularProgressIndicator(modifier = Modifier.padding(top = 32.dp))
                viewModel.members.isEmpty() -> Text(
                    "This lab group has no direct members.",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 32.dp)
                )
                else -> LazyColumn(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    items(viewModel.members, key = { it.id }) { member ->
                        val current = viewModel.permissionFor(member.id)
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("labGroupPermissionRow_${member.username}")
                        ) {
                            Text(member.username, style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                LabGroupPermissionKind.entries.forEach { kind ->
                                    FilterChip(
                                        selected = current.has(kind),
                                        onClick = { viewModel.setPermission(member.id, kind, !current.has(kind)) },
                                        label = { Text(kind.label) },
                                        enabled = viewModel.canChange(kind),
                                        modifier = Modifier.testTag("permissionToggle_${member.username}_${kind.tag}")
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    if (!viewModel.isStaff) {
                        item {
                            Text(
                                "Only site staff can change Process Jobs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text(viewModel.errorTitle) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("OK") } }
        )
    }
}
