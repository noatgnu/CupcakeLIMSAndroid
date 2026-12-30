package info.proteo.cupcakelims.job.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun JobDetailsDialog(viewModel: JobDetailViewModel) {
    if (!viewModel.showJobDetailsDialog) return
    val draft = viewModel.jobDetailsDraft
    val canEdit = viewModel.jobDetailsCanEdit
    val suggestions = viewModel.jobAutocomplete
    AlertDialog(
        onDismissRequest = viewModel::closeJobDetails,
        modifier = Modifier.testTag("jobDetailsDialog"),
        title = { Text("Job Details") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                viewModel.jobDetailsErrorMessage?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp).testTag("jobDetailsError")
                    )
                }
                if (viewModel.isLoadingJobDetails) {
                    CircularProgressIndicator(modifier = Modifier.padding(16.dp).testTag("jobDetailsLoading"))
                    return@Column
                }
                if (viewModel.jobDetailsOriginal == null) return@Column
                OutlinedTextField(
                    value = draft.jobName,
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(jobName = it)) },
                    label = { Text("Job Name") },
                    singleLine = true,
                    enabled = canEdit,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("jobDetailsNameField")
                )
                OutlinedTextField(
                    value = draft.sampleNumber,
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(sampleNumber = it.filter(Char::isDigit))) },
                    label = { Text("Number of Samples") },
                    singleLine = true,
                    enabled = canEdit,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("jobDetailsSampleNumberField")
                )
                SuggestedField(
                    label = "Search Engine",
                    value = draft.searchEngine,
                    options = suggestions.searchEngineNames,
                    enabled = canEdit,
                    tag = "jobDetailsSearchEngine",
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(searchEngine = it)) }
                )
                SuggestedField(
                    label = "Version",
                    value = draft.searchEngineVersion,
                    options = suggestions.versionsFor(draft.searchEngine),
                    enabled = canEdit,
                    tag = "jobDetailsSearchEngineVersion",
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(searchEngineVersion = it)) }
                )
                OutlinedTextField(
                    value = draft.method,
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(method = it)) },
                    label = { Text("Method") },
                    singleLine = true,
                    enabled = canEdit,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("jobDetailsMethodField")
                )
                OutlinedTextField(
                    value = draft.location,
                    onValueChange = { viewModel.updateJobDetailsDraft(draft.copy(location = it)) },
                    label = { Text("Location") },
                    singleLine = true,
                    enabled = canEdit,
                    modifier = Modifier.fillMaxWidth().testTag("jobDetailsLocationField")
                )
                if (!canEdit) {
                    Text(
                        "You can't edit this job.",
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 8.dp).testTag("jobDetailsReadOnlyNote")
                    )
                }
            }
        },
        confirmButton = {
            if (canEdit) {
                TextButton(
                    onClick = viewModel::saveJobDetails,
                    enabled = viewModel.canSaveJobDetails,
                    modifier = Modifier.testTag("confirmJobDetailsButton")
                ) {
                    Text(if (viewModel.isSavingJobDetails) "Saving…" else "Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::closeJobDetails, modifier = Modifier.testTag("cancelJobDetailsButton")) {
                Text(if (canEdit) "Cancel" else "Done")
            }
        }
    )
}

@Composable
private fun SuggestedField(
    label: String,
    value: String,
    options: List<String>,
    enabled: Boolean,
    tag: String,
    onValueChange: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            enabled = enabled,
            trailingIcon = if (enabled && options.isNotEmpty()) {
                {
                    IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("${tag}Suggestions")) {
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "Values from your earlier jobs")
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth().testTag("${tag}Field")
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    },
                    modifier = Modifier.testTag("${tag}Option_$option")
                )
            }
        }
    }
}
