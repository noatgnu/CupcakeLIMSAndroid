package info.proteo.cupcakelims.instrument.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.instrument.data.InstrumentEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentListScreen(
    onBack: () -> Unit,
    onCreateInstrument: () -> Unit,
    onOpenInstrument: (Long) -> Unit,
    viewModel: InstrumentListViewModel = hiltViewModel()
) {
    val instruments by viewModel.instruments.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Instruments") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = { TextButton(onClick = viewModel::syncNow) { Text("Sync Now") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(instruments, key = { it.serverId }) { instrument ->
                    InstrumentRow(instrument, onClick = { onOpenInstrument(instrument.serverId) })
                    HorizontalDivider()
                }
            }
            Button(
                onClick = onCreateInstrument,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("New Instrument")
            }
        }
    }
}

@Composable
private fun InstrumentRow(instrument: InstrumentEntity, onClick: () -> Unit) {
    val subtitle = buildString {
        append(if (instrument.enabled) "Enabled" else "Disabled")
        if (instrument.acceptsBookings) append(" · Accepts Bookings")
    }
    ListItem(
        headlineContent = { Text(instrument.name) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
