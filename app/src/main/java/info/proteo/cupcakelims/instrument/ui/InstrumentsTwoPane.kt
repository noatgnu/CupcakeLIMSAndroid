package info.proteo.cupcakelims.instrument.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import info.proteo.cupcakelims.ui.adaptive.TwoPaneListDetail

@Composable
fun InstrumentsTwoPane(
    onBack: (() -> Unit)?,
    onCreateInstrument: () -> Unit,
    onEditInstrument: (Long) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            InstrumentListScreen(
                onBack = onBack,
                onCreateInstrument = onCreateInstrument,
                onOpenInstrument = onSelect
            )
        },
        detailPane = { serverId ->
            InstrumentDetailScreen(
                serverId = serverId,
                onBack = { selected = null },
                onEdit = onEditInstrument
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select an instrument",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
