package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.MetadataCellCoord
import info.proteo.cupcakelims.metadata.data.MetadataColumnPatch
import info.proteo.cupcakelims.metadata.data.MetadataEditableColumn
import info.proteo.cupcakelims.metadata.data.MetadataFillSeriesConfig
import info.proteo.cupcakelims.metadata.data.MetadataFindReplaceScope
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetEngine

@Composable
fun MetadataFillSeriesDialog(
    rangeDescription: String,
    initialConfig: MetadataFillSeriesConfig,
    onDismiss: () -> Unit,
    onApply: (MetadataFillSeriesConfig) -> Unit,
    firstSampleIndex: Int = 1
) {
    var template by remember(initialConfig) { mutableStateOf(initialConfig.template) }
    var startText by remember(initialConfig) { mutableStateOf(initialConfig.startNumber.toString()) }
    var stepText by remember(initialConfig) { mutableStateOf(initialConfig.step.toString()) }
    var padText by remember(initialConfig) { mutableStateOf(initialConfig.zeroPadWidth.toString()) }

    val config = remember(template, startText, stepText, padText) {
        MetadataFillSeriesConfig(
            template = template,
            startNumber = startText.toIntOrNull() ?: 1,
            step = stepText.toIntOrNull() ?: 1,
            zeroPadWidth = (padText.toIntOrNull() ?: 0).coerceIn(0, 8)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fill Series") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    rangeDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text("Template (use {n} or {sample_index})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("fillSeriesTemplateField")
                )
                Text(
                    "{n} counts from Start by Step. {sample_index} is each row's sample number.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it },
                        label = { Text("Start") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("fillSeriesStartField")
                    )
                    OutlinedTextField(
                        value = stepText,
                        onValueChange = { stepText = it },
                        label = { Text("Step") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("fillSeriesStepField")
                    )
                    OutlinedTextField(
                        value = padText,
                        onValueChange = { padText = it },
                        label = { Text("Pad") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("fillSeriesPadField")
                    )
                }
                val previewValues = (0..3).map { config.valueAtOffset(it, firstSampleIndex + it) }.joinToString(", ")
                Text(
                    "Preview: $previewValues",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("fillSeriesPreviewText")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(config) },
                modifier = Modifier.testTag("applyFillSeriesButton")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MetadataTsvPastePreviewDialog(
    initialRawTsv: String,
    columns: List<MetadataEditableColumn>,
    sampleCount: Int,
    startCoord: MetadataCellCoord,
    ontologyLookup: ((String, List<String>) -> Boolean)?,
    onRefreshOntologyCache: (String) -> Unit,
    onDismiss: () -> Unit,
    onApply: (List<MetadataColumnPatch>) -> Unit
) {
    var rawTsv by remember(initialRawTsv) { mutableStateOf(initialRawTsv) }

    LaunchedEffect(rawTsv, columns, startCoord) {
        onRefreshOntologyCache(rawTsv)
    }

    val preview = remember(rawTsv, columns, sampleCount, startCoord, ontologyLookup) {
        MetadataSpreadsheetEngine.previewTsvPaste(
            rawTsv = rawTsv,
            columns = columns,
            sampleCount = sampleCount,
            startCoord = startCoord,
            ontologyLookup = ontologyLookup
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste TSV Preview") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = rawTsv,
                    onValueChange = { rawTsv = it },
                    label = { Text("Tab-separated text (Excel / TSV)") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("tsvPasteInputField")
                )

                Text(
                    buildString {
                        append("Editable: ${preview.editableCellCount}")
                        if (preview.flaggedCellCount > 0) append(" · Flagged: ${preview.flaggedCellCount}")
                        if (preview.skippedLockedCount > 0) append(" · Locked: ${preview.skippedLockedCount}")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (preview.flaggedCellCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("tsvPasteSummaryLabel")
                )

                if (preview.truncatedRowCount > 0 || preview.truncatedColumnCount > 0) {
                    Text(
                        "Ignored ${preview.truncatedRowCount} extra row(s) and ${preview.truncatedColumnCount} extra column(s) beyond table bounds.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                if (preview.cells.isEmpty()) {
                    Text(
                        "Paste tab-separated rows from Excel above to preview changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    preview.cells.take(120).forEach { cell ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                cell.isLocked -> Icon(
                                    Icons.Outlined.Lock,
                                    contentDescription = "Locked",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                cell.validationError != null -> Icon(
                                    Icons.Outlined.Warning,
                                    contentDescription = "Flagged",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                else -> Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = "Valid",
                                    tint = Color(0xFF2E7D32),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${cell.columnName} · Sample ${cell.sampleIndex}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${cell.oldValue.ifEmpty { "(empty)" }} -> ${cell.newValue.ifEmpty { "(empty)" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (cell.isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                when {
                                    cell.isLocked -> Text(
                                        "Locked cell (will be skipped)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    cell.validationError != null -> Text(
                                        cell.validationError,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                    if (preview.cells.size > 120) {
                        Text(
                            "Showing first 120 of ${preview.cells.size} cells.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (preview.flaggedCellCount > 0 && preview.validEditableCellCount > 0) {
                    TextButton(
                        onClick = { onApply(preview.patches(includeFlagged = false)) },
                        modifier = Modifier.testTag("pasteValidOnlyTsvButton")
                    ) {
                        Text("Valid Only (${preview.validEditableCellCount})")
                    }
                }
                TextButton(
                    onClick = { onApply(preview.patches(includeFlagged = true)) },
                    enabled = preview.editableCellCount > 0,
                    modifier = Modifier.testTag("pasteAllTsvButton")
                ) {
                    Text("Paste All (${preview.editableCellCount})")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MetadataTableFindReplaceDialog(
    columns: List<MetadataEditableColumn>,
    sampleCount: Int,
    currentColumnKey: String?,
    initialScope: MetadataFindReplaceScope,
    onDismiss: () -> Unit,
    onApply: (List<MetadataColumnPatch>) -> Unit
) {
    var scope by remember(initialScope) { mutableStateOf(initialScope) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var wholeCell by remember { mutableStateOf(false) }

    val preview = remember(columns, sampleCount, scope, currentColumnKey, findText, replaceText, caseSensitive, wholeCell) {
        MetadataSpreadsheetEngine.previewFindReplace(
            columns = columns,
            sampleCount = sampleCount,
            scope = scope,
            currentColumnKey = currentColumnKey,
            findText = findText,
            replaceText = replaceText,
            caseSensitive = caseSensitive,
            wholeCell = wholeCell
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & Replace") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().testTag("findReplaceScopePicker")
                ) {
                    MetadataFindReplaceScope.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = scope == option,
                            onClick = { scope = option },
                            shape = SegmentedButtonDefaults.itemShape(index, MetadataFindReplaceScope.entries.size)
                        ) {
                            Text(option.label)
                        }
                    }
                }

                if (scope == MetadataFindReplaceScope.CURRENT_COLUMN) {
                    val col = columns.firstOrNull { it.id == currentColumnKey }
                    Text(
                        col?.let { "Column: ${it.title}" }
                            ?: "Select a column first or switch to Whole Table.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = findText,
                    onValueChange = { findText = it },
                    label = { Text("Find") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tableFindTextField")
                )
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    label = { Text("Replace with") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tableReplaceTextField")
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
                    Text("Case sensitive", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = wholeCell, onCheckedChange = { wholeCell = it })
                    Text("Match whole cell", style = MaterialTheme.typography.bodySmall)
                }

                Text(
                    buildString {
                        append("Will replace ${preview.matches.size} cell(s) in ${preview.affectedColumnCount} column(s)")
                        if (preview.skippedLockedCount > 0) append(" · ${preview.skippedLockedCount} locked skipped")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.testTag("tableFindMatchCount")
                )

                if (preview.matches.isNotEmpty()) {
                    HorizontalDivider()
                    preview.matches.take(60).forEach { match ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(
                                "${match.columnName} · Sample ${match.sampleIndex}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${match.oldValue} -> ${match.newValue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(preview.patches()) },
                enabled = preview.matches.isNotEmpty(),
                modifier = Modifier.testTag("applyTableFindReplaceButton")
            ) {
                Text("Replace All")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
