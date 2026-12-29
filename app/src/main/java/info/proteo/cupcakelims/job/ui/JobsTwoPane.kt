package info.proteo.cupcakelims.job.ui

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
fun JobsTwoPane(
    onBack: (() -> Unit)?,
    onCreateJob: () -> Unit,
    onOpenMetadataEditor: (String) -> Unit = {},
    onOpenLocalSdrf: () -> Unit = {},
    onOpenMetadataTables: () -> Unit = {},
    onOpenPendingLocalSdrfEditor: (String) -> Unit = {}
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            JobListScreen(
                onBack = onBack,
                onCreateJob = onCreateJob,
                onOpenJob = onSelect,
                onOpenLocalSdrf = onOpenLocalSdrf,
                onOpenMetadataTables = onOpenMetadataTables
            )
        },
        detailPane = { clientId ->
            JobDetailScreen(
                clientId = clientId,
                onBack = { selected = null },
                onOpenMetadataEditor = onOpenMetadataEditor,
                onOpenPendingLocalSdrfEditor = onOpenPendingLocalSdrfEditor
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a job",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
