package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.MetadataImportScope

@Composable
fun ImportSdrfDialog(
    replaceExisting: Boolean,
    onReplaceExistingChange: (Boolean) -> Unit,
    canImportStaffColumns: Boolean,
    scope: MetadataImportScope,
    onScopeChange: (MetadataImportScope) -> Unit,
    onChooseFile: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import SDRF File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = replaceExisting, role = Role.Switch, onValueChange = onReplaceExistingChange)
                        .testTag("importReplaceExistingToggle"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Replace Existing Data")
                        Text(
                            if (replaceExisting) {
                                "The file's columns replace the table's."
                            } else {
                                "The file's values are merged into the table."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = replaceExisting, onCheckedChange = null)
                }
                if (canImportStaffColumns) {
                    Text("Columns to Import", style = MaterialTheme.typography.titleSmall)
                    Column(modifier = Modifier.selectableGroup().testTag("importScopePicker")) {
                        MetadataImportScope.entries.forEach { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = option == scope,
                                        role = Role.RadioButton,
                                        onClick = { onScopeChange(option) }
                                    )
                                    .padding(vertical = 4.dp)
                                    .testTag("importScope_${option.wireValue}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = option == scope, onClick = null)
                                Text(option.label, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onChooseFile, modifier = Modifier.testTag("importChooseFileButton")) {
                Text("Choose File")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
