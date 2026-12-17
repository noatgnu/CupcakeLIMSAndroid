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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.ui.search.filterBySearch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentListScreen(
    onBack: (() -> Unit)?,
    onCreateInstrument: () -> Unit,
    onOpenInstrument: (Long) -> Unit,
    viewModel: InstrumentListViewModel = hiltViewModel()
) {
    val instruments by viewModel.instruments.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val visibleInstruments = filterBySearch(instruments, searchQuery) { listOf(it.name, it.description, it.ownerUsername) }

    TutorialScreenEffect("instrumentList")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Instruments") },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = { TextButton(onClick = viewModel::syncNow) { Text("Sync Now") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ListSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search instruments",
                testTag = "instrumentSearchField"
            )
            if (visibleInstruments.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(visibleInstruments, key = { it.serverId }) { instrument ->
                    InstrumentRow(instrument, onClick = { onOpenInstrument(instrument.serverId) })
                    HorizontalDivider()
                }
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
        leadingContent = { Icon(Icons.Outlined.Biotech, contentDescription = null) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .tutorialAnchor("instrument.row.${instrument.serverId}")
    )
}
