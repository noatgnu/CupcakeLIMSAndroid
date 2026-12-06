package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.ui.DateTimePickerButton
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}

@Composable
fun BookInstrumentAnnotationDialog(
    instruments: List<InstrumentEntity>,
    onSave: (instrumentServerId: Long, instrumentName: String, timeStarted: String, timeEnded: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedInstrument by remember { mutableStateOf<InstrumentEntity?>(null) }
    var startMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 60L * 60_000) }
    var endMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 3 * 60L * 60_000) }
    var description by remember { mutableStateOf("") }

    val filteredInstruments = remember(instruments, searchQuery) {
        if (searchQuery.isBlank()) instruments else instruments.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Book Instrument") },
        text = {
            Column(modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it; selectedInstrument = null },
                    label = { Text("Search Instruments") },
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).padding(top = 4.dp)) {
                    items(filteredInstruments, key = { it.serverId }) { instrument ->
                        Text(
                            instrument.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selectedInstrument?.serverId == instrument.serverId) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable {
                                    selectedInstrument = instrument
                                    searchQuery = instrument.name
                                }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
                selectedInstrument?.let {
                    Text("Selected: ${it.name}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                DateTimePickerButton(
                    label = "Start",
                    valueMillis = startMillis,
                    onValueChange = { startMillis = it }
                )
                DateTimePickerButton(
                    label = "End",
                    valueMillis = endMillis,
                    onValueChange = { endMillis = it }
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Usage Description") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                if (endMillis <= startMillis) {
                    Text(
                        "End time must be after start time.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val instrument = selectedInstrument ?: return@TextButton
                    onSave(
                        instrument.serverId,
                        instrument.name,
                        isoFormat.format(startMillis),
                        isoFormat.format(endMillis),
                        description
                    )
                },
                enabled = selectedInstrument != null && endMillis > startMillis
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
