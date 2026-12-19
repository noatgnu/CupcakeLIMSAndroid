package info.proteo.cupcakelims.tutorial.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import info.proteo.cupcakelims.storage.data.StoredReagentEntity

data class TutorialSimulatedLabel(val barcode: String, val detail: String) {
    companion object {
        const val UNLINKED_BARCODE = "CUP-NEW-0001"

        fun labelsFor(reagents: List<StoredReagentEntity>): List<TutorialSimulatedLabel> {
            val linked = reagents
                .mapNotNull { reagent ->
                    reagent.barcode?.takeIf { it.isNotBlank() }?.let {
                        TutorialSimulatedLabel(it, "Label on ${reagent.reagentName}")
                    }
                }
                .sortedBy { it.barcode }
            val hasUnlinked = linked.any { it.barcode.equals(UNLINKED_BARCODE, ignoreCase = true) }
            return if (hasUnlinked) {
                linked
            } else {
                linked + TutorialSimulatedLabel(UNLINKED_BARCODE, "Label on a new bottle, not linked to a reagent yet")
            }
        }
    }
}

@Composable
fun TutorialSimulatedScannerDialog(
    labels: List<TutorialSimulatedLabel>,
    onScan: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Simulated Scanner") },
        text = {
            Column {
                Text(
                    "The tutorial doesn't use the camera. Choose a label to scan it.",
                    style = MaterialTheme.typography.bodyMedium
                )
                labels.forEach { label ->
                    ListItem(
                        headlineContent = { Text(label.barcode) },
                        supportingContent = { Text(label.detail) },
                        leadingContent = { Icon(Icons.Outlined.QrCode, contentDescription = null) },
                        modifier = Modifier
                            .clickable { onScan(label.barcode) }
                            .testTag("tutorialSimulatedLabel_${label.barcode}")
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
