package info.proteo.cupcakelims.ontology.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import info.proteo.cupcakelims.ontology.data.OntologyTerm

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OntologyBrowserScreen(
    onBack: () -> Unit,
    onOpenOfflineData: () -> Unit,
    viewModel: OntologyBrowserViewModel = hiltViewModel()
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshImportedBundles()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ontology Browser") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenOfflineData,
                        modifier = Modifier.semantics { contentDescription = "Offline ontology data" }
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                    }
                    IconButton(onClick = viewModel::openDatabaseFilter) {
                        Icon(Icons.Outlined.FilterList, contentDescription = "Databases")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = viewModel.searchText,
                onValueChange = viewModel::onSearchTextChange,
                label = { Text("Search ontology terms") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("ontologyBrowserSearchField")
            )

            if (viewModel.availableModes.size > 1) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    viewModel.availableModes.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = viewModel.mode == option,
                            onClick = { viewModel.onModeChange(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, viewModel.availableModes.size)
                        ) {
                            Text(option.label)
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                OntologyMatchType.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = viewModel.matchType == option,
                        onClick = { viewModel.onMatchTypeChange(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, OntologyMatchType.entries.size)
                    ) {
                        Text(option.label)
                    }
                }
            }

            when {
                viewModel.isSearching && viewModel.buckets.isEmpty() -> CenteredBox {
                    CircularProgressIndicator()
                }

                !viewModel.hasQuery -> CenteredMessage(
                    title = "Search Ontology Terms",
                    message = "Type at least 2 characters to search across enabled databases."
                )

                viewModel.buckets.isEmpty() -> CenteredMessage(
                    title = "No Results",
                    message = "No matches in the currently enabled databases."
                )

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    viewModel.buckets.forEach { bucket ->
                        item(key = "header_${bucket.typeKey}") {
                            Text(
                                "${OntologyRegistry.displayName(bucket.typeKey)} (${bucket.terms.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .semantics { heading() }
                            )
                        }
                        items(bucket.terms, key = { it.id }) { term ->
                            ListItem(
                                headlineContent = { Text(term.title) },
                                supportingContent = {
                                    Column {
                                        term.accession?.let {
                                            Text(it, style = MaterialTheme.typography.labelSmall)
                                        }
                                        term.definition?.takeIf { it.isNotBlank() }?.let {
                                            Text(
                                                it,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ontologyResultRow_${term.id}")
                                    .clickable { viewModel.selectTerm(term) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (viewModel.isShowingDatabaseFilter) {
        DatabaseFilterDialog(
            enabled = viewModel.enabledTypeKeys,
            onToggle = viewModel::toggleTypeKey,
            onDismiss = viewModel::dismissDatabaseFilter
        )
    }

    viewModel.selectedTerm?.let { term ->
        TermDetailDialog(term = term, onDismiss = { viewModel.selectTerm(null) })
    }
}

@Composable
private fun CenteredBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun CenteredMessage(title: String, message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp)
            )
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun DatabaseFilterDialog(
    enabled: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Databases") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OntologyRegistry.termTypeKeys.forEach { typeKey ->
                    ListItem(
                        headlineContent = { Text(OntologyRegistry.displayName(typeKey)) },
                        trailingContent = {
                            Switch(
                                checked = typeKey in enabled,
                                onCheckedChange = null
                            )
                        },
                        modifier = Modifier
                            .toggleable(
                                value = typeKey in enabled,
                                role = Role.Switch,
                                onValueChange = { onToggle(typeKey, it) }
                            )
                            .testTag("ontologyDatabaseToggle_$typeKey")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun TermDetailDialog(term: OntologyTerm, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(term.title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                DetailRow("Database", OntologyRegistry.displayName(term.typeKey))
                term.accession?.let { DetailRow("Accession", it) }
                term.definition?.takeIf { it.isNotBlank() }?.let { DetailRow("Definition", it) }
                when (term) {
                    is OntologyTerm.Taxonomy -> {
                        term.commonName?.let { DetailRow("Common Name", it) }
                        term.rank?.let { DetailRow("Rank", it) }
                        term.synonyms?.let { DetailRow("Synonyms", it) }
                    }

                    is OntologyTerm.Unimod -> {
                        term.deltaMonoMass?.let { DetailRow("Delta Mono Mass", it.toString()) }
                        term.deltaComposition?.let { DetailRow("Composition", it) }
                    }

                    is OntologyTerm.ChemicalCompound -> {
                        term.formula?.let { DetailRow("Formula", it) }
                        term.mass?.let { DetailRow("Mass", it) }
                        term.charge?.let { DetailRow("Charge", it.toString()) }
                        term.smiles?.let { DetailRow("SMILES", it) }
                        term.inchi?.let { DetailRow("InChI", it) }
                        term.synonyms?.let { DetailRow("Synonyms", it) }
                    }

                    is OntologyTerm.SubcellularLocation -> {
                        term.topology?.let { DetailRow("Topology", it) }
                        term.orientation?.let { DetailRow("Orientation", it) }
                        term.synonyms?.let { DetailRow("Synonyms", it) }
                    }

                    is OntologyTerm.Simple -> {
                        term.badge?.let { DetailRow("Type", it) }
                        term.synonyms?.let { DetailRow("Synonyms", it) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
