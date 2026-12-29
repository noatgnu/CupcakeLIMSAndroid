package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.MetadataColumnSettingsDraft

@Composable
fun MetadataColumnSettingsDialog(
    draft: MetadataColumnSettingsDraft,
    isSaving: Boolean,
    errorMessage: String?,
    onChange: ((MetadataColumnSettingsDraft) -> MetadataColumnSettingsDraft) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Column Settings") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { value -> onChange { it.copy(name = value) } },
                    label = { Text("Name (SDRF)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("columnSettingsNameField")
                )
                var typeMenuOpen by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { typeMenuOpen = true }, modifier = Modifier.testTag("columnSettingsTypeMenu")) {
                        Text("Type: ${draft.type}")
                    }
                    DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                        draft.typeOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = { typeMenuOpen = false; onChange { it.copy(type = option) } },
                                modifier = Modifier.testTag("columnSettingsType_$option")
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.ontologyType,
                    onValueChange = { value -> onChange { it.copy(ontologyType = value) } },
                    label = { Text("Ontology Type") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("columnSettingsOntologyTypeField")
                )
                Text("Flags", style = MaterialTheme.typography.titleSmall)
                FlagRow("Mandatory", draft.mandatory, "columnSettingsMandatoryToggle") { value -> onChange { it.copy(mandatory = value) } }
                FlagRow("Hidden", draft.hidden, "columnSettingsHiddenToggle") { value -> onChange { it.copy(hidden = value) } }
                FlagRow("Read Only", draft.readonly, "columnSettingsReadonlyToggle") { value -> onChange { it.copy(readonly = value) } }
                FlagRow("Staff Only", draft.staffOnly, "columnSettingsStaffOnlyToggle") { value -> onChange { it.copy(staffOnly = value) } }
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = draft.canSave && !isSaving,
                modifier = Modifier.testTag("saveColumnSettingsButton")
            ) { Text(if (isSaving) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FlagRow(label: String, checked: Boolean, tag: String, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(tag))
    }
}
