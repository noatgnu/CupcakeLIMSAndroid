package info.proteo.cupcakelims.metadata.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.data.ColumnOverrideAlgorithm
import info.proteo.cupcakelims.metadata.data.ColumnOverrideChoice
import info.proteo.cupcakelims.metadata.data.ColumnOverrideMapping
import info.proteo.cupcakelims.metadata.data.ColumnOverridePreview

private val OVERRIDE_FILE_TYPES = arrayOf(
    "text/tab-separated-values",
    "text/csv",
    "text/plain",
    "text/*",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "application/octet-stream"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnOverrideDialog(tableId: Long, onApplied: () -> Unit, onDismiss: () -> Unit) {
    val viewModel = hiltViewModel<ColumnOverrideViewModel>(key = "column-override-$tableId")
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "override.tsv"
            viewModel.chooseFile(tableId, name) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().testTag("columnOverrideDialog")) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Override Columns from File") },
                        navigationIcon = {
                            val canGoBack = viewModel.step == ColumnOverrideStep.Mapping || viewModel.step == ColumnOverrideStep.Preview
                            if (canGoBack) {
                                IconButton(onClick = viewModel::back, modifier = Modifier.testTag("columnOverrideBackButton")) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                                }
                            } else {
                                IconButton(onClick = onDismiss, modifier = Modifier.testTag("closeColumnOverrideButton")) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Close")
                                }
                            }
                        }
                    )
                }
            ) { padding ->
                Column(modifier = Modifier.padding(padding).fillMaxSize()) {
                    if (viewModel.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    viewModel.errorMessage?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("columnOverrideError")
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        when (viewModel.step) {
                            ColumnOverrideStep.PickFile -> OverridePickFile(viewModel, tableId) { picker.launch(OVERRIDE_FILE_TYPES) }
                            ColumnOverrideStep.Mapping -> viewModel.mapping?.let { OverrideMappingStep(viewModel, it) }
                            ColumnOverrideStep.Preview -> viewModel.preview?.let { OverridePreviewStep(it) }
                            ColumnOverrideStep.Done -> OverrideDone(viewModel)
                        }
                    }
                    HorizontalDivider()
                    when (viewModel.step) {
                        ColumnOverrideStep.Mapping -> Button(
                            onClick = { viewModel.preview(tableId) },
                            enabled = !viewModel.isBusy && (viewModel.mapping?.mappedCount ?: 0) > 0,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("previewColumnOverrideButton")
                        ) { Text("Preview Changes") }
                        ColumnOverrideStep.Preview -> Button(
                            onClick = { viewModel.commit(tableId, onApplied) },
                            enabled = !viewModel.isBusy && viewModel.preview?.changesAnything == true,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("commitColumnOverrideButton")
                        ) { Text("Apply Changes") }
                        ColumnOverrideStep.Done -> Button(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("doneColumnOverrideButton")
                        ) { Text("Done") }
                        ColumnOverrideStep.PickFile -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun OverridePickFile(viewModel: ColumnOverrideViewModel, tableId: Long, onPick: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Replace the values of chosen columns with the columns of a TSV, CSV or Excel file. Each file row is a sample, " +
                "in order. Columns you don't map are left alone, and file columns the table doesn't have can be added.",
            style = MaterialTheme.typography.bodyMedium
        )
        TemplateChoiceMenu(
            label = "Initial mapping",
            selected = viewModel.algorithm.label,
            options = ColumnOverrideAlgorithm.entries.map { it.label to it },
            tag = "columnOverrideAlgorithmMenu",
            onSelect = { viewModel.changeAlgorithm(tableId, it) }
        )
        TemplateSwitchRow("Update default values", viewModel.options.updateValue, "columnOverrideUpdateValueToggle") {
            viewModel.options = viewModel.options.copy(updateValue = it)
        }
        TemplateSwitchRow("Update per-sample values", viewModel.options.updateModifiers, "columnOverrideUpdateModifiersToggle") {
            viewModel.options = viewModel.options.copy(updateModifiers = it)
        }
        TemplateSwitchRow("Normalise ontology terms when applying", viewModel.options.normalizeOntology, "columnOverrideNormalizeToggle") {
            viewModel.options = viewModel.options.copy(normalizeOntology = it)
        }
        Button(onClick = onPick, enabled = !viewModel.isBusy, modifier = Modifier.fillMaxWidth().testTag("chooseOverrideFileButton")) {
            Text("Choose File…")
        }
    }
}

@Composable
private fun OverrideMappingStep(viewModel: ColumnOverrideViewModel, mapping: ColumnOverrideMapping) {
    LazyColumn(modifier = Modifier.fillMaxSize().testTag("columnOverrideMappingList"), contentPadding = PaddingValues(16.dp)) {
        item {
            Text(viewModel.file?.name.orEmpty(), style = MaterialTheme.typography.titleSmall)
            Text(
                "${viewModel.fileRowCount} rows in the file, ${viewModel.tableSampleCount} samples in the table. " +
                    "${mapping.mappedCount} of ${mapping.headers.size} file columns will be used" +
                    if (mapping.newColumnCount > 0) ", ${mapping.newColumnCount} as new columns." else ".",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        items(mapping.headers, key = { it.fileColIndex }) { header ->
            val choice = mapping.choiceFor(header.fileColIndex)
            val options = mapping.tableColumns.map<_, Pair<String, ColumnOverrideChoice>> { it.columnName to ColumnOverrideChoice.Existing(it.columnId) } +
                listOf(
                    "Create new column" to ColumnOverrideChoice.CreateNew,
                    "Ignore" to ColumnOverrideChoice.Ignore
                )
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("columnOverrideRow_${header.header}")) {
                Text(header.header, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                TemplateChoiceMenu(
                    label = "Into",
                    selected = mapping.label(choice),
                    options = options,
                    tag = "columnOverrideTarget_${header.header}",
                    onSelect = { viewModel.choose(header.fileColIndex, it) }
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun OverridePreviewStep(preview: ColumnOverridePreview) {
    LazyColumn(modifier = Modifier.fillMaxSize().testTag("columnOverridePreview"), contentPadding = PaddingValues(16.dp)) {
        if (preview.warnings.isNotEmpty()) {
            items(preview.warnings) { warning ->
                Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!preview.changesAnything) {
            item { Text("No columns would change.", style = MaterialTheme.typography.bodyMedium) }
        }
        if (preview.columnsMatched.isNotEmpty()) {
            item { Text("Columns to update (${preview.columnsMatched.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 8.dp)) }
            items(preview.columnsMatched, key = { "m_${it.columnId}" }) { column ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("columnOverrideChange_${column.columnName}")) {
                    Text(column.columnName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (column.currentValue != column.newValue) {
                        Text(
                            "Default: ${column.currentValue.orEmpty().ifEmpty { "empty" }} → ${column.newValue.orEmpty().ifEmpty { "empty" }}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (column.newModifiers.isNotEmpty()) {
                        Text(
                            column.newModifiers.take(3).joinToString("; ") { "samples ${it.samples}: ${it.value}" } +
                                if (column.newModifiers.size > 3) "; and ${column.newModifiers.size - 3} more" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider()
            }
        }
        if (preview.columnsToAdd.isNotEmpty()) {
            item { Text("Columns to add (${preview.columnsToAdd.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 8.dp)) }
            items(preview.columnsToAdd, key = { "a_${it.fileColIndex}" }) { column ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("columnOverrideAdd_${column.fileHeader}")) {
                    Text(column.fileHeader, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    column.newValue?.takeIf { it.isNotEmpty() }?.let { Text("Default: $it", style = MaterialTheme.typography.bodySmall) }
                    column.warning.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun OverrideDone(viewModel: ColumnOverrideViewModel) {
    val result = viewModel.result ?: return
    Column(modifier = Modifier.fillMaxSize().padding(16.dp).testTag("columnOverrideResult"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "${result.columnsUpdated} ${if (result.columnsUpdated == 1) "column" else "columns"} updated, " +
                "${result.columnsAdded} added.",
            style = MaterialTheme.typography.titleMedium
        )
        result.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
