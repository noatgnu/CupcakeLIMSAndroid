package info.proteo.cupcakelims.storage.ui

import androidx.activity.compose.BackHandler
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
fun StorageTwoPane(
    initialParentServerId: Long? = null,
    onBack: (() -> Unit)?,
    onCreateLocation: (Long?) -> Unit,
    onEditLocation: (Long?, Long) -> Unit,
    onCreateReagent: (Long, String?) -> Unit,
    onOpenInstrument: ((Long) -> Unit)? = null
) {
    var locationStack by rememberSaveable { mutableStateOf(listOfNotNull(initialParentServerId)) }
    var selectedReagent by rememberSaveable { mutableStateOf<String?>(null) }

    val currentLocation = locationStack.lastOrNull()

    BackHandler(enabled = locationStack.isNotEmpty()) {
        selectedReagent = null
        locationStack = locationStack.dropLast(1)
    }

    TwoPaneListDetail(
        selected = selectedReagent,
        onSelectedChange = { selectedReagent = it },
        listPane = { onSelect ->
            StorageLocationScreen(
                parentServerId = currentLocation,
                onBack = if (locationStack.isEmpty()) {
                    onBack
                } else {
                    { locationStack = locationStack.dropLast(1) }
                },
                onOpenLocation = { serverId ->
                    selectedReagent = null
                    locationStack = locationStack + serverId
                },
                onCreateLocation = onCreateLocation,
                onEditLocation = onEditLocation,
                onOpenReagent = onSelect,
                onCreateReagent = onCreateReagent,
                onOpenInstrument = onOpenInstrument
            )
        },
        detailPane = { clientId ->
            StoredReagentDetailScreen(
                clientId = clientId,
                onBack = { selectedReagent = null }
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a reagent",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
