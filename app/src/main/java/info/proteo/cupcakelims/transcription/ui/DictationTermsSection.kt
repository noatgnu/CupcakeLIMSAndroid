package info.proteo.cupcakelims.transcription.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.transcription.data.DictationTermParent

@Composable
fun DictationTermsSection(
    parent: DictationTermParent,
    title: String,
    footer: String,
    canAdd: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    modifier: Modifier = Modifier,
    viewModel: DictationTermsViewModel = hiltViewModel(key = "dictationTerms-$parent")
) {
    LaunchedEffect(parent) { viewModel.bind(parent) }
    val terms by viewModel.terms.collectAsState()
    val tag = parent.scope.wireValue

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        Text(
            footer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        if (canAdd) {
            OutlinedTextField(
                value = viewModel.newText,
                onValueChange = viewModel::onNewTextChange,
                label = { Text("Term") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("newDictationTermField_$tag")
            )
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = viewModel.newSpokenForm,
                    onValueChange = viewModel::onNewSpokenFormChange,
                    label = { Text("Said as (optional)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("newDictationSpokenFormField_$tag")
                )
                TextButton(
                    onClick = viewModel::add,
                    enabled = viewModel.newText.isNotBlank(),
                    modifier = Modifier.testTag("addDictationTermButton_$tag")
                ) { Text("Add") }
            }
        }
        viewModel.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (terms.isEmpty()) {
            Text(
                "No dictation terms yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 8.dp)
            )
        } else {
            terms.forEach { term ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(term.text, style = MaterialTheme.typography.bodyMedium)
                        if (term.spokenForm.isNotBlank()) {
                            Text(
                                "Said as \"${term.spokenForm}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    if (term.canEdit) {
                        TextButton(
                            onClick = { viewModel.startEditing(term) },
                            modifier = Modifier.testTag("editDictationTermButton_${term.text}")
                        ) { Text("Edit") }
                        TextButton(
                            onClick = { viewModel.remove(term) },
                            modifier = Modifier.testTag("removeDictationTermButton_${term.text}")
                        ) { Text("Remove") }
                    }
                }
            }
        }
    }

    viewModel.editing?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissEditing,
            title = { Text("Edit Dictation Term") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.editText,
                        onValueChange = viewModel::onEditTextChange,
                        label = { Text("Term") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = viewModel.editSpokenForm,
                        onValueChange = viewModel::onEditSpokenFormChange,
                        label = { Text("Said as (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::saveEditing, enabled = viewModel.editText.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissEditing) { Text("Cancel") } }
        )
    }
}
