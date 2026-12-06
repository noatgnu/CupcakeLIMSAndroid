package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.session.data.WebVTTCue
import info.proteo.cupcakelims.session.data.WebVTTFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptionEditorDialog(
    transcription: String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val cues = remember {
        mutableStateListOf<WebVTTCue>().apply {
            addAll(transcription?.let { WebVTTFormatter.parse(it) }.orEmpty())
        }
    }
    var nextCueStart by remember { mutableStateOf(cues.lastOrNull()?.end ?: 0.0) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Edit Captions") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(onClick = {
                            cues.add(WebVTTCue(start = nextCueStart, end = nextCueStart + 3.0, text = ""))
                            nextCueStart += 3.0
                        }) { Text("Add Cue") }
                        TextButton(onClick = { onSave(WebVTTFormatter.serialize(cues)) }) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            if (cues.isEmpty()) {
                Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Text("No captions yet. Tap \"Add Cue\" to start captioning.", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                    items(cues.size) { index ->
                        val cue = cues[index]
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(
                                "${formatSeconds(cue.start)} → ${formatSeconds(cue.end)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            OutlinedTextField(
                                value = cue.text,
                                onValueChange = { newText -> cues[index] = cue.copy(text = newText) },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            )
                            Row {
                                TextButton(onClick = { cues.removeAt(index) }) { Text("Delete Cue") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatSeconds(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    val secs = seconds % 60
    return String.format(java.util.Locale.US, "%02d:%05.2f", minutes, secs)
}
