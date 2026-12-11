package info.proteo.cupcakelims.ontology.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.ontology.data.OntologyBundleProgress
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineOntologyDataScreen(
    onBack: () -> Unit,
    viewModel: OfflineOntologyDataViewModel
) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.loadManifest() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Offline Ontology Data") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = viewModel::importAll,
                        enabled = viewModel.tables.isNotEmpty() &&
                            viewModel.importingTypeKey == null &&
                            !viewModel.isImportingAll &&
                            !viewModel.allImported,
                        modifier = Modifier.semantics {
                            contentDescription = "importAllOntologyButton"
                        }
                    ) { Text("Import All") }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                viewModel.isLoadingManifest && viewModel.tables.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text(
                        "Loading available ontology data…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                viewModel.tables.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No ontology data available.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> Column(modifier = Modifier.fillMaxSize()) {
                    if (viewModel.importingTypeKey != null) {
                        ReferenceDataProgress(viewModel)
                        HorizontalDivider()
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(viewModel.tables, key = { it.name }) { table ->
                            val state = viewModel.states[table.name]
                            val isImporting = viewModel.importingTypeKey == table.name
                            ListItem(
                                headlineContent = { Text(OntologyRegistry.displayName(table.name)) },
                                supportingContent = {
                                    Column {
                                        Text(
                                            "${"%,d".format(table.rowCount)} rows · " +
                                                Formatter.formatShortFileSize(context, table.compressedBytes),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        state?.importedAtMillis?.let { millis ->
                                            Text(
                                                "Imported ${
                                                    DateFormat.getDateTimeInstance(
                                                        DateFormat.MEDIUM,
                                                        DateFormat.SHORT
                                                    ).format(Date(millis))
                                                }",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                },
                                trailingContent = {
                                    if (!isImporting) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            TextButton(
                                                onClick = { viewModel.importTable(table) },
                                                enabled = viewModel.importingTypeKey == null && !viewModel.isImportingAll,
                                                modifier = Modifier.semantics {
                                                    contentDescription = "importOntologyButton_${table.name}"
                                                }
                                            ) {
                                                Text(if (state?.isImported == true) "Re-import" else "Import")
                                            }
                                            if (state?.isImported == true) {
                                                IconButton(
                                                    onClick = { viewModel.removeTable(table) },
                                                    enabled = viewModel.importingTypeKey == null && !viewModel.isImportingAll,
                                                    modifier = Modifier.semantics {
                                                        contentDescription = "removeOntologyButton_${table.name}"
                                                    }
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Delete,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    ReferenceDataImportErrorDialog(viewModel)
}

@Composable
internal fun ReferenceDataPreloadPrompt(viewModel: OfflineOntologyDataViewModel) {
    LaunchedEffect(viewModel) { viewModel.checkForPreloadPrompt() }
    if (viewModel.showsPreloadPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.answerPreloadPrompt(preload = false) },
            title = { Text("Preload Reference Data?") },
            text = {
                Text(
                    "Cupcake can download species, tissue, disease, and other reference data now " +
                        "so it’s available offline later. This works best over Wi-Fi. " +
                        "You can also do this anytime from Offline Ontology Data."
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.answerPreloadPrompt(preload = true) }) { Text("Preload Now") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.answerPreloadPrompt(preload = false) }) { Text("Not Now") }
            }
        )
    }
}

@Composable
internal fun ReferenceDataImportErrorDialog(viewModel: OfflineOntologyDataViewModel) {
    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Couldn't import") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) { Text("OK") }
            }
        )
    }
}

@Composable
internal fun ReferenceDataProgress(viewModel: OfflineOntologyDataViewModel) {
    val key = viewModel.importingTypeKey
    if (key != null) {
        val progress by viewModel.progress.collectAsState()
        OntologyImportStatus(
            title = OntologyRegistry.displayName(key),
            progress = progress,
            processedTables = viewModel.processedTables,
            totalTables = viewModel.totalTables
        )
    } else if (viewModel.isPreparingPreload) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Loading available ontology data…", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun OntologyImportStatus(
    title: String,
    progress: OntologyBundleProgress?,
    processedTables: Int,
    totalTables: Int
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (totalTables > 1) {
            Text("$processedTables of $totalTables data sets processed", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(
                progress = { processedTables.toFloat() / totalTables },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(title, style = MaterialTheme.typography.titleSmall)
        when (progress) {
            is OntologyBundleProgress.Downloading -> {
                if (progress.totalBytes > 0) {
                    val received = Formatter.formatShortFileSize(context, progress.receivedBytes)
                    val total = Formatter.formatShortFileSize(context, progress.totalBytes)
                    Text("Downloading · $received of $total", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { (progress.receivedBytes.toDouble() / progress.totalBytes).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text("Downloading…", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            OntologyBundleProgress.Saving -> {
                Text("Saving…", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            null -> {
                Text("Preparing download…", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
