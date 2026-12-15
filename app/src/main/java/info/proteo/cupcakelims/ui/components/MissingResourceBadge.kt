package info.proteo.cupcakelims.ui.components

import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun MissingResourceBadge(
    kind: String,
    modifier: Modifier = Modifier,
    name: String? = null,
    detail: String? = null,
    lookup: (suspend () -> List<DeletedResourceDto>)? = null
) {
    var showExplanation by remember { mutableStateOf(false) }
    var deletions by remember { mutableStateOf<List<DeletedResourceDto>>(emptyList()) }
    var lookedUp by remember { mutableStateOf(false) }
    val title = if (!name.isNullOrBlank()) "$name · Missing" else "Missing ${kind.lowercase()}"
    val explanation = detail
        ?: "This ${kind.lowercase()} is no longer available to you. It may have been deleted, or you may no longer have access to it."

    Surface(
        onClick = { showExplanation = true },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .testTag("missingResourceBadge")
            .semantics { contentDescription = title }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
    }

    if (showExplanation) {
        LaunchedEffect(Unit) {
            if (!lookedUp && lookup != null) {
                deletions = runCatching { lookup() }.getOrDefault(emptyList())
                lookedUp = true
            }
        }
        AlertDialog(
            onDismissRequest = { showExplanation = false },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    deletions.forEach { deletion ->
                        Text(deletionSentence(deletion), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    if (deletions.isEmpty() || lookup == null) {
                        Text(explanation)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showExplanation = false }) { Text("OK") } }
        )
    }
}

internal fun deletionSentence(deletion: DeletedResourceDto): String {
    val millis = BackupReplayRepository.deletedAtMillis(deletion)
    val date = millis?.let {
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it))
    } ?: "an unknown date"
    val who = deletion.deletedBy?.let { " by $it" }.orEmpty()
    return "Deleted on $date$who."
}
