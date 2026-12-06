package info.proteo.cupcakelims.ontology.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineOntologyDataScreen(
    onBack: () -> Unit,
    viewModel: OfflineOntologyDataViewModel = hiltViewModel()
) {
    val context = LocalContext.current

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
                    if (viewModel.isImportingAll) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp).padding(end = 8.dp))
                    } else {
                        TextButton(
                            onClick = viewModel::importAll,
                            enabled = viewModel.tables.isNotEmpty() &&
                                viewModel.importingTypeKey == null &&
                                !viewModel.allImported,
                            modifier = Modifier.semantics {
                                contentDescription = "importAllOntologyButton"
                            }
                        ) { Text("Import All") }
                    }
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

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                                if (isImporting) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                } else {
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
