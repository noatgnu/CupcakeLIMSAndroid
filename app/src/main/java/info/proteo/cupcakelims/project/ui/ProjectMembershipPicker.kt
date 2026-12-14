package info.proteo.cupcakelims.project.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.project.data.ProjectEntity

@Composable
fun ProjectMembershipPicker(
    projects: List<ProjectEntity>,
    selectedIds: List<Long>,
    multiple: Boolean = false,
    enabled: Boolean = true,
    onSelect: (List<Long>) -> Unit
) {
    ProjectPicker(
        projects = projects,
        selectedIds = selectedIds,
        idOf = { it.serverId },
        missingLabel = { id -> "Project #$id" },
        multiple = multiple,
        enabled = enabled,
        onSelect = onSelect
    )
}

@Composable
fun ProjectClientPicker(
    projects: List<ProjectEntity>,
    selectedClientId: String?,
    enabled: Boolean = true,
    onSelect: (String?) -> Unit
) {
    ProjectPicker(
        projects = projects,
        selectedIds = listOfNotNull(selectedClientId),
        idOf = { it.clientId },
        missingLabel = { "Unknown project" },
        multiple = false,
        enabled = enabled,
        onSelect = { onSelect(it.firstOrNull()) }
    )
}

@Composable
private fun <K : Any> ProjectPicker(
    projects: List<ProjectEntity>,
    selectedIds: List<K>,
    idOf: (ProjectEntity) -> K?,
    missingLabel: (K) -> String,
    multiple: Boolean,
    enabled: Boolean,
    onSelect: (List<K>) -> Unit
) {
    var isOpen by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptyList<K>()) }
    val names = selectedIds.map { id -> projects.firstOrNull { idOf(it) == id }?.projectName ?: missingLabel(id) }
    val label = if (multiple) "Projects" else "Project"
    TextButton(
        onClick = {
            selection = selectedIds
            isOpen = true
        },
        enabled = enabled
    ) {
        Text("$label: ${names.joinToString().ifEmpty { "None" }}")
    }

    if (isOpen) {
        AlertDialog(
            onDismissRequest = { isOpen = false },
            title = { Text(label) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (!multiple) {
                        Row(
                            Modifier.fillMaxWidth().clickable { selection = emptyList() },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selection.isEmpty(), onClick = { selection = emptyList() })
                            Text("No project")
                        }
                    }
                    projects.forEach { project ->
                        val id = idOf(project) ?: return@forEach
                        val selected = id in selection
                        val choose = {
                            selection = when {
                                !multiple -> listOf(id)
                                selected -> selection - id
                                else -> selection + id
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = choose),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (multiple) {
                                Checkbox(checked = selected, onCheckedChange = { choose() })
                            } else {
                                RadioButton(selected = selected, onClick = choose)
                            }
                            Text(project.projectName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSelect(selection)
                    isOpen = false
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { isOpen = false }) { Text("Cancel") } }
        )
    }
}
