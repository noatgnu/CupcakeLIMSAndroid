package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun FindReplaceDialog(
    columnLabel: String,
    oldValue: String,
    newValue: String,
    updatePools: Boolean,
    canApply: Boolean,
    isApplying: Boolean,
    errorMessage: String?,
    onOldValueChange: (String) -> Unit,
    onNewValueChange: (String) -> Unit,
    onUpdatePoolsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & Replace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    columnLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = oldValue,
                    onValueChange = onOldValueChange,
                    label = { Text("Find value") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("findReplaceOldValueField")
                )
                OutlinedTextField(
                    value = newValue,
                    onValueChange = onNewValueChange,
                    label = { Text("Replace with") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("findReplaceNewValueField")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = updatePools,
                            role = Role.Switch,
                            onValueChange = onUpdatePoolsChange
                        )
                        .testTag("findReplaceUpdatePoolsToggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Also update sample pools")
                    Switch(
                        checked = updatePools,
                        onCheckedChange = null
                    )
                }
                Text(
                    "Replaces this exact value everywhere it's used in this column: the default " +
                        "value and any per-sample overrides, merging overlapping sample ranges automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onApply,
                enabled = canApply && !isApplying,
                modifier = Modifier.testTag("applyFindReplaceButton")
            ) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ReplaceCompleteDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace Complete") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}
