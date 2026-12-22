package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.auth.data.DeviceTokenDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceTokensScreen(
    onBack: () -> Unit,
    onSignedOut: () -> Unit,
    viewModel: DeviceTokensViewModel = hiltViewModel()
) {
    LaunchedEffect(viewModel.didSignOut) {
        if (viewModel.didSignOut) onSignedOut()
    }

    val fromIndex = if (viewModel.totalCount == 0) 0 else viewModel.offset + 1
    val toIndex = (viewModel.offset + viewModel.tokens.size).coerceAtMost(viewModel.totalCount)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("API Tokens") },
                navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(viewModel.tokens, key = { it.id }) { token ->
                    DeviceTokenRow(
                        token = token,
                        isRevealed = token.id in viewModel.revealedTokenIds,
                        onToggleReveal = { viewModel.toggleReveal(token.id) },
                        onRotate = { viewModel.rotate(token.id) },
                        onToggleEnabled = { viewModel.toggle(token.id) },
                        onDelete = { viewModel.requestDelete(token) }
                    )
                    HorizontalDivider()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = viewModel::previousPage, enabled = viewModel.offset > 0) { Text("Previous") }
                Text("$fromIndex-$toIndex of ${viewModel.totalCount}")
                TextButton(onClick = viewModel::nextPage, enabled = viewModel.offset + viewModel.tokens.size < viewModel.totalCount) { Text("Next") }
            }
        }
    }

    if (viewModel.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { Text("Delete This Device's Token?") },
            text = { Text("This is your current device's token. Deleting this token will sign this device out immediately.") },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDelete,
                    enabled = !viewModel.isDeletingToken
                ) { Text("Delete Anyway") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteConfirm) { Text("Cancel") }
            }
        )
    }

    if (viewModel.showCreateDialog) {
        var permissionMenuExpanded by remember { mutableStateOf(false) }
        val created = viewModel.createdToken
        AlertDialog(
            onDismissRequest = viewModel::dismissCreateDialog,
            title = { Text(if (created != null) "Token Created" else "New Token") },
            text = {
                Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                    if (created != null) {
                        Text(
                            "Copy this now — you won't be able to see it again.",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Text(created.token, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        OutlinedTextField(
                            value = viewModel.newTokenLabel,
                            onValueChange = viewModel::onNewTokenLabelChange,
                            label = { Text("Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )
                        OutlinedTextField(
                            value = viewModel.newTokenDescription,
                            onValueChange = viewModel::onNewTokenDescriptionChange,
                            label = { Text("Description") },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )
                        Column {
                            Text("Permission", style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { permissionMenuExpanded = true }) {
                                Text(viewModel.newTokenPermission.replaceFirstChar { it.uppercase() })
                            }
                            DropdownMenu(expanded = permissionMenuExpanded, onDismissRequest = { permissionMenuExpanded = false }) {
                                DEVICE_TOKEN_PERMISSION_OPTIONS.forEach { permission ->
                                    DropdownMenuItem(
                                        text = { Text(permission.replaceFirstChar { it.uppercase() }) },
                                        onClick = { viewModel.onNewTokenPermissionChange(permission); permissionMenuExpanded = false }
                                    )
                                }
                            }
                        }
                        viewModel.createErrorMessage?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                if (created == null) {
                    TextButton(
                        onClick = viewModel::createToken,
                        enabled = viewModel.newTokenLabel.isNotBlank() && !viewModel.isCreatingToken
                    ) { Text("Create") }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCreateDialog) { Text(if (created != null) "Done" else "Cancel") }
            }
        )
    }
}

@Composable
private fun DeviceTokenRow(
    token: DeviceTokenDto,
    isRevealed: Boolean,
    onToggleReveal: () -> Unit,
    onRotate: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDelete: () -> Unit
) {
    val rowActions = listOf(
        CustomAccessibilityAction(if (isRevealed) "Hide token" else "Reveal token") { onToggleReveal(); true },
        CustomAccessibilityAction("Rotate") { onRotate(); true },
        CustomAccessibilityAction(if (token.enabled) "Disable" else "Enable") { onToggleEnabled(); true },
        CustomAccessibilityAction("Delete") { onDelete(); true }
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { customActions = rowActions }
            .padding(16.dp)
    ) {
        Text(token.label, style = MaterialTheme.typography.titleSmall)
        val badges = buildString {
            if (!token.enabled) append(" · Disabled")
            if (token.isExpired) append(" · Expired")
        }
        if (badges.isNotEmpty()) {
            Text(badges.trimStart(' ', '·'), color = MaterialTheme.colorScheme.error)
        }
        Text(
            (if (isRevealed) token.token else "•".repeat(24)),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
        )
        TextButton(onClick = onToggleReveal) { Text(if (isRevealed) "Hide" else "Reveal") }
        Text(
            "${token.permission.replaceFirstChar { it.uppercase() }} · Last used: ${token.lastUsedAt ?: "never"}",
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRotate) { Text("Rotate") }
            TextButton(onClick = onToggleEnabled) { Text(if (token.enabled) "Disable" else "Enable") }
            TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
}
