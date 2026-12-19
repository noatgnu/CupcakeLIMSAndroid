package info.proteo.cupcakelims.protocol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun RateProtocolDialog(
    complexityRating: Int,
    durationRating: Int,
    isSaving: Boolean,
    errorMessage: String?,
    onComplexityChange: (Int) -> Unit,
    onDurationChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rate Protocol") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RatingSlider(
                    label = "Complexity",
                    value = complexityRating,
                    testTag = "complexityRatingSlider",
                    onValueChange = onComplexityChange
                )
                RatingSlider(
                    label = "Duration Accuracy",
                    value = durationRating,
                    testTag = "durationRatingSlider",
                    onValueChange = onDurationChange
                )
                Text(
                    "0 = not at all, 10 = extremely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = !isSaving,
                modifier = Modifier.testTag("saveRatingButton")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RatingSlider(
    label: String,
    value: Int,
    testTag: String,
    onValueChange: (Int) -> Unit
) {
    Column {
        Text("$label: $value")
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..10f,
            steps = 9,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .semantics { contentDescription = label }
        )
    }
}
