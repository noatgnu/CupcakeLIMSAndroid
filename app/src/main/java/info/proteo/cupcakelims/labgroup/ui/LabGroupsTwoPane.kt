package info.proteo.cupcakelims.labgroup.ui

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
fun LabGroupsTwoPane(
    onBack: (() -> Unit)?,
    onCreateLabGroup: () -> Unit,
    onOpenPendingInvitations: () -> Unit,
    onEditLabGroup: (Long) -> Unit,
    onManagePermissions: (Long) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            LabGroupListScreen(
                onBack = onBack,
                onCreateLabGroup = onCreateLabGroup,
                onOpenPendingInvitations = onOpenPendingInvitations,
                onOpenLabGroup = onSelect
            )
        },
        detailPane = { serverId ->
            LabGroupDetailScreen(
                serverId = serverId,
                onBack = { selected = null },
                onEdit = onEditLabGroup,
                onManagePermissions = onManagePermissions,
                onLeft = { selected = null }
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a lab group",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
