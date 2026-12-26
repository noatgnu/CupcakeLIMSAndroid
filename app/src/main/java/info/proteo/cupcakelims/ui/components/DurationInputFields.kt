package info.proteo.cupcakelims.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.wear.shared.CupcakeDuration
import info.proteo.cupcakelims.wear.shared.CupcakeDurationParts

data class DurationFieldValues(
    val days: String = "",
    val hours: String = "",
    val minutes: String = "",
    val seconds: String = ""
) {
    val isEmpty: Boolean
        get() = listOf(days, hours, minutes, seconds).all { it.isBlank() }

    val resolvedSeconds: Int?
        get() {
            if (isEmpty) return null
            return CupcakeDurationParts(
                days = days.toIntOrNull() ?: 0,
                hours = hours.toIntOrNull() ?: 0,
                minutes = minutes.toIntOrNull() ?: 0,
                seconds = seconds.toIntOrNull() ?: 0
            ).totalSeconds
        }

    val totalSeconds: Int?
        get() = resolvedSeconds?.takeIf { it > 0 }

    companion object {
        fun fromTotalSeconds(totalSeconds: Int?): DurationFieldValues {
            if (totalSeconds == null || totalSeconds <= 0) return DurationFieldValues()
            val parts = CupcakeDurationParts.fromTotalSeconds(totalSeconds)
            fun text(value: Int) = if (value > 0) value.toString() else ""
            return DurationFieldValues(text(parts.days), text(parts.hours), text(parts.minutes), text(parts.seconds))
        }
    }
}

@Composable
fun DurationInputFields(
    values: DurationFieldValues,
    onValuesChange: (DurationFieldValues) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    label: String = "Duration (optional)"
) {
    fun digitsOnly(value: String) = value.isEmpty() || value.all { it.isDigit() }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DurationField("d", "Days", values.days, "${testTagPrefix}Days", Modifier.weight(1f)) {
                if (digitsOnly(it)) onValuesChange(values.copy(days = it))
            }
            DurationField("h", "Hours", values.hours, "${testTagPrefix}Hours", Modifier.weight(1f)) {
                if (digitsOnly(it)) onValuesChange(values.copy(hours = it))
            }
            DurationField("m", "Minutes", values.minutes, "${testTagPrefix}Minutes", Modifier.weight(1f)) {
                if (digitsOnly(it)) onValuesChange(values.copy(minutes = it))
            }
            DurationField("s", "Seconds", values.seconds, "${testTagPrefix}Seconds", Modifier.weight(1f)) {
                if (digitsOnly(it)) onValuesChange(values.copy(seconds = it))
            }
        }
        values.totalSeconds?.let {
            Text(
                CupcakeDuration.compact(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("${testTagPrefix}Total")
            )
        }
    }
}

@Composable
private fun DurationField(
    unit: String,
    description: String,
    value: String,
    tag: String,
    modifier: Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(unit) },
        placeholder = { Text("0") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
            .testTag(tag)
            .semantics { contentDescription = description }
    )
}
