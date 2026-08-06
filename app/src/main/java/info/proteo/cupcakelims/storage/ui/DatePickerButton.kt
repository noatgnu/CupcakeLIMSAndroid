package info.proteo.cupcakelims.storage.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerButton(
    label: String,
    valueDate: String,
    onValueChange: (String) -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val wireFormat = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }
    val displayFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    val initialMillis = remember(valueDate) {
        if (valueDate.isBlank()) System.currentTimeMillis() else runCatching { wireFormat.parse(valueDate)?.time }.getOrNull() ?: System.currentTimeMillis()
    }
    val displayText = if (valueDate.isBlank()) "Not set" else runCatching { displayFormat.format(wireFormat.parse(valueDate)!!) }.getOrDefault(valueDate)

    TextButton(onClick = { showDatePicker = true }) {
        Text("$label: $displayText")
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { onValueChange(wireFormat.format(it)) }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
