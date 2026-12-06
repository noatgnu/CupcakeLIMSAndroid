package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import info.proteo.cupcakelims.ui.adaptive.TwoPaneListDetail

@Composable
fun SessionsTwoPane(
    onBack: (() -> Unit)?,
    onCreateSession: () -> Unit,
    onEditSession: (String) -> Unit,
    onOpenFolders: (String) -> Unit,
    onOpenBenchMode: (String) -> Unit = {},
    onManageAccess: (Long) -> Unit,
    onExportToProtocolsIO: (Long) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            SessionListScreen(
                onBack = onBack,
                onCreateSession = onCreateSession,
                onOpenSession = onSelect
            )
        },
        detailPane = { clientId ->
            SessionDetailScreen(
                clientId = clientId,
                onBack = { selected = null },
                onEdit = { onEditSession(clientId) },
                onDeleted = { selected = null },
                onOpenFolders = { onOpenFolders(clientId) },
                onOpenBenchMode = { onOpenBenchMode(clientId) },
                onManageAccess = onManageAccess,
                onExportToProtocolsIO = onExportToProtocolsIO
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a session",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
