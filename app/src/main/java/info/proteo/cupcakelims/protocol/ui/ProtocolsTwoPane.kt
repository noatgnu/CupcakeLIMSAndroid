package info.proteo.cupcakelims.protocol.ui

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
fun ProtocolsTwoPane(
    onBack: (() -> Unit)?,
    onCreateProtocol: () -> Unit,
    onImportProtocol: () -> Unit,
    onBrowseProtocolsIO: () -> Unit,
    onOpenSection: (String) -> Unit,
    onEditProtocol: (String) -> Unit,
    onManageAccess: (Long) -> Unit,
    onOpenSession: (String) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            ProtocolListScreen(
                onBack = onBack,
                onCreateProtocol = onCreateProtocol,
                onImportProtocol = onImportProtocol,
                onBrowseProtocolsIO = onBrowseProtocolsIO,
                onOpenProtocol = onSelect
            )
        },
        detailPane = { clientId ->
            ProtocolDetailScreen(
                clientId = clientId,
                onBack = { selected = null },
                onOpenSection = onOpenSection,
                onEdit = { onEditProtocol(clientId) },
                onDeleted = { selected = null },
                onManageAccess = onManageAccess,
                onSessionStarted = onOpenSession
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a protocol",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
