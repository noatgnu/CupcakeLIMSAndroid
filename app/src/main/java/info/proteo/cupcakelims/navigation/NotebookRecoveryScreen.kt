package info.proteo.cupcakelims.navigation

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.data.db.NotebookRecoveryArchive
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort

@Composable
internal fun notebookIsOpen(
    onChooseNotebook: () -> Unit,
    inspect: suspend (AppStartViewModel) -> NotebookAvailability,
    key: String? = null,
    startup: AppStartViewModel = hiltViewModel()
): Boolean {
    var availability by remember(key) { mutableStateOf<NotebookAvailability?>(null) }
    var attempt by remember(key) { mutableStateOf(0) }
    LaunchedEffect(key, attempt) {
        availability = inspect(startup)
    }
    val notebook = availability
    if (notebook == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text("Checking and upgrading notebook…")
            }
        }
        return false
    }
    if (!notebook.canOpen) {
        NotebookRecoveryScreen(
            instanceId = notebook.instanceId,
            onRetry = {
                availability = null
                attempt++
            },
            onChooseNotebook = onChooseNotebook
        )
    }
    return notebook.canOpen
}

@Composable
private fun NotebookRecoveryScreen(
    instanceId: String?,
    onRetry: () -> Unit,
    onChooseNotebook: () -> Unit,
    viewModel: NotebookRecoveryViewModel = hiltViewModel()
) {
    val export by viewModel.export.collectAsState()
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
        viewModel::destinationSelected
    )
    LaunchedEffect(export) {
        if (export == RecoveryExportState.Ready) {
            viewModel.pickerOpened()
            try {
                picker.launch(NotebookRecoveryArchive.suggestedFileName)
            } catch (_: ActivityNotFoundException) {
                viewModel.pickerUnavailable()
            }
        }
    }

    val buttonModifier = Modifier.defaultMinSize(
        minHeight = AccessibleTapTargetMetrics.minimumTouchDp(LocalReadingComfort.current.largerTapTargets).dp
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Notebook unavailable")
        Text("Cupcake couldn’t open the local notebook. Your notebook has been kept on this device.")
        Text("The recovery ZIP contains unencrypted notebook data. Save it somewhere private.")
        when (val state = export) {
            RecoveryExportState.Preparing -> Text("Preparing recovery copy…")
            RecoveryExportState.Saving -> Text("Saving recovery copy…")
            is RecoveryExportState.Finished -> Text(state.message)
            else -> Unit
        }
        Button(onClick = onRetry, enabled = !export.busy, modifier = buttonModifier) { Text("Try again") }
        Button(onClick = { viewModel.prepare(instanceId) }, enabled = !export.busy, modifier = buttonModifier) {
            Text("Save recovery copy")
        }
        Button(onClick = onChooseNotebook, enabled = !export.busy, modifier = buttonModifier) { Text("Choose another notebook") }
    }
}
