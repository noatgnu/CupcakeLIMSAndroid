package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.SamplePoolDto

@Composable
fun SamplePoolsSection(
    sampleCount: Int,
    pools: List<SamplePoolDto>,
    canEdit: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onAddPool: () -> Unit,
    onEditPool: (SamplePoolDto) -> Unit,
    onDeletePool: (SamplePoolDto) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Sample Pools", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))

        errorMessage?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
        }

        if (!isLoading && pools.isEmpty() && errorMessage == null) {
            Text("No sample pools.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
        }
        pools.forEach { pool ->
            SamplePoolRow(
                pool,
                canEdit = canEdit,
                onClick = { onEditPool(pool) },
                onDelete = { onDeletePool(pool) }
            )
            HorizontalDivider()
        }

        if (canEdit) {
            TextButton(
                onClick = onAddPool,
                enabled = sampleCount >= 1,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(" New sample pool")
            }
        }
    }
}

@Composable
private fun SamplePoolRow(pool: SamplePoolDto, canEdit: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(pool.poolName + if (pool.isReference) " · Reference" else "")
            Text("${pool.totalSamples} sample(s)", color = MaterialTheme.colorScheme.secondary)
        }
        if (canEdit) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun AddOrEditSamplePoolDialog(
    sampleCount: Int,
    isEditing: Boolean,
    poolName: String,
    onPoolNameChange: (String) -> Unit,
    poolDescription: String,
    onPoolDescriptionChange: (String) -> Unit,
    isReference: Boolean,
    onIsReferenceChange: (Boolean) -> Unit,
    pooledOnlySamplesText: String,
    onPooledOnlySamplesTextChange: (String) -> Unit,
    pooledAndIndependentSamplesText: String,
    onPooledAndIndependentSamplesTextChange: (String) -> Unit,
    isSaving: Boolean,
    canSave: Boolean,
    errorMessage: String?,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit Sample Pool" else "New Sample Pool") },
        text = {
            Column {
                OutlinedTextField(
                    value = poolName,
                    onValueChange = onPoolNameChange,
                    label = { Text("Pool Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                OutlinedTextField(
                    value = poolDescription,
                    onValueChange = onPoolDescriptionChange,
                    label = { Text("Description (optional)") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Checkbox(checked = isReference, onCheckedChange = onIsReferenceChange)
                    Text("Reference Pool", modifier = Modifier.padding(top = 12.dp))
                }
                OutlinedTextField(
                    value = pooledOnlySamplesText,
                    onValueChange = onPooledOnlySamplesTextChange,
                    label = { Text("Pooled Only Samples") },
                    placeholder = { Text("e.g. 1-3, 5") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                OutlinedTextField(
                    value = pooledAndIndependentSamplesText,
                    onValueChange = onPooledAndIndependentSamplesTextChange,
                    label = { Text("Pooled and Independent Samples") },
                    placeholder = { Text("e.g. 6-7") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Samples 1–$sampleCount are available on this table",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = canSave && !isSaving) { Text(if (isEditing) "Save" else "Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
