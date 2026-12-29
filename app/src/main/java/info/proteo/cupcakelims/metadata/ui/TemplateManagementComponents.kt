package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.TemplateVisibility

@Composable
fun <T> TemplateChoiceMenu(label: String, selected: String, options: List<Pair<String, T>>, tag: String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) { Text("$label: $selected") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, value) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { open = false; onSelect(value) },
                    modifier = Modifier.testTag("${tag}_option_$text")
                )
            }
        }
    }
}

@Composable
fun TemplateVisibilityPicker(
    visibility: TemplateVisibility,
    labGroupId: Long?,
    labGroups: List<LabGroupEntity>,
    tagPrefix: String,
    onVisibilityChange: (TemplateVisibility) -> Unit,
    onLabGroupChange: (Long?) -> Unit
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        TemplateVisibility.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = visibility == option,
                onClick = { onVisibilityChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index, TemplateVisibility.entries.size),
                modifier = Modifier.testTag("${tagPrefix}Visibility_${option.wireValue}")
            ) { Text(option.label) }
        }
    }
    if (visibility == TemplateVisibility.Group) {
        TemplateChoiceMenu(
            label = "Lab Group",
            selected = labGroups.firstOrNull { it.serverId == labGroupId }?.name ?: "None",
            options = listOf<Pair<String, Long?>>("None" to null) + labGroups.map { it.name to it.serverId },
            tag = "${tagPrefix}LabGroupMenu",
            onSelect = onLabGroupChange
        )
    }
}

@Composable
fun TemplateSwitchRow(label: String, checked: Boolean, tag: String, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun TemplateErrorDialog(title: String, message: String?, onDismiss: () -> Unit) {
    if (message == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}
