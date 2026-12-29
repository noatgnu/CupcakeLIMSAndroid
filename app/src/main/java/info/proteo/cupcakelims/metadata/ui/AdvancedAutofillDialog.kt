package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.AdvancedAutofillDraft
import info.proteo.cupcakelims.metadata.data.AutofillFillStrategy
import info.proteo.cupcakelims.metadata.data.AutofillVariationDraft
import info.proteo.cupcakelims.metadata.data.AutofillVariationType
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto

@Composable
fun AdvancedAutofillDialog(
    draft: AdvancedAutofillDraft,
    columns: List<MetadataColumnDto>,
    sampleCount: Int,
    isRunning: Boolean,
    errorMessage: String?,
    onChange: ((AdvancedAutofillDraft) -> AdvancedAutofillDraft) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val problem = draft.problem(sampleCount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Advanced Autofill") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Writes the variations below into their columns for samples 1 up to Samples to Fill, replacing those samples' values in those columns.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft.templateSamples,
                    onValueChange = { value -> onChange { it.copy(templateSamples = value) } },
                    label = { Text("Template Samples (e.g. 1 or 1-2)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("advancedAutofillTemplateSamplesField")
                )
                OutlinedTextField(
                    value = draft.targetSampleCount,
                    onValueChange = { value -> onChange { it.copy(targetSampleCount = value.filter(Char::isDigit)) } },
                    label = { Text("Samples to Fill") },
                    supportingText = { Text("At most $sampleCount, this table's sample count.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("advancedAutofillTargetSampleCountField")
                )
                ChoiceMenu(
                    label = "Fill Strategy",
                    selected = draft.fillStrategy.label,
                    options = AutofillFillStrategy.entries.map { it.label to it },
                    tag = "advancedAutofillFillStrategyMenu",
                    onSelect = { strategy -> onChange { it.copy(fillStrategy = strategy) } }
                )
                Text(fillStrategyHint(draft.fillStrategy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider()
                Text("Variations", style = MaterialTheme.typography.titleSmall)
                draft.variations.forEachIndexed { index, variation ->
                    VariationEditor(
                        index = index,
                        variation = variation,
                        columns = columns,
                        canRemove = draft.variations.size > 1,
                        onChange = { transform ->
                            onChange { current ->
                                current.copy(variations = current.variations.mapIndexed { i, item -> if (i == index) transform(item) else item })
                            }
                        },
                        onRemove = { onChange { current -> current.copy(variations = current.variations.filterIndexed { i, _ -> i != index }) } }
                    )
                    HorizontalDivider()
                }
                TextButton(
                    onClick = { onChange { it.copy(variations = it.variations + AutofillVariationDraft()) } },
                    modifier = Modifier.testTag("addAutofillVariationButton")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text("Add Variation", modifier = Modifier.padding(start = 4.dp))
                }
                (errorMessage ?: problem)?.let { message ->
                    Text(
                        message,
                        color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("advancedAutofillMessage")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onApply,
                enabled = problem == null && !isRunning,
                modifier = Modifier.testTag("applyAdvancedAutofillButton")
            ) { Text(if (isRunning) "Applying…" else "Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun fillStrategyHint(strategy: AutofillFillStrategy): String = when (strategy) {
    AutofillFillStrategy.CartesianProduct -> "Every combination of the variations in turn, starting again when they run out."
    AutofillFillStrategy.Sequential -> "Each column cycles through its own values, sample by sample."
    AutofillFillStrategy.Interleaved -> "Like Sequential, but the whole pattern starts again after the longest variation."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VariationEditor(
    index: Int,
    variation: AutofillVariationDraft,
    columns: List<MetadataColumnDto>,
    canRemove: Boolean,
    onChange: ((AutofillVariationDraft) -> AutofillVariationDraft) -> Unit,
    onRemove: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("autofillVariation_$index")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                ChoiceMenu(
                    label = "Column",
                    selected = columns.firstOrNull { it.id == variation.columnId }?.let(::columnLabel) ?: "Choose…",
                    options = columns.map { columnLabel(it) to it.id },
                    tag = "autofillVariationColumnMenu_$index",
                    onSelect = { id -> onChange { it.copy(columnId = id) } }
                )
            }
            if (canRemove) {
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Remove variation ${index + 1}")
                }
            }
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            AutofillVariationType.entries.forEachIndexed { position, type ->
                SegmentedButton(
                    selected = variation.type == type,
                    onClick = { onChange { it.copy(type = type) } },
                    shape = SegmentedButtonDefaults.itemShape(position, AutofillVariationType.entries.size),
                    modifier = Modifier.testTag("autofillVariationType_${index}_${type.wireValue}")
                ) { Text(type.label) }
            }
        }
        when (variation.type) {
            AutofillVariationType.Range -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Start", variation.start, "autofillVariationStartField_$index", Modifier.weight(1f)) { value -> onChange { it.copy(start = value) } }
                NumberField("End", variation.end, "autofillVariationEndField_$index", Modifier.weight(1f)) { value -> onChange { it.copy(end = value) } }
                NumberField("Step", variation.step, "autofillVariationStepField_$index", Modifier.weight(1f)) { value -> onChange { it.copy(step = value) } }
            }
            AutofillVariationType.List -> OutlinedTextField(
                value = variation.values,
                onValueChange = { value -> onChange { it.copy(values = value) } },
                label = { Text("Values, separated by commas") },
                modifier = Modifier.fillMaxWidth().testTag("autofillVariationValuesField_$index")
            )
            AutofillVariationType.Pattern -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = variation.pattern,
                    onValueChange = { value -> onChange { it.copy(pattern = value) } },
                    label = { Text("Pattern (use {i})") },
                    singleLine = true,
                    modifier = Modifier.weight(2f).testTag("autofillVariationPatternField_$index")
                )
                NumberField("Count", variation.count, "autofillVariationCountField_$index", Modifier.weight(1f)) { value -> onChange { it.copy(count = value) } }
            }
        }
    }
}

private fun columnLabel(column: MetadataColumnDto): String = column.displayName?.takeIf { it.isNotBlank() } ?: column.name

@Composable
private fun NumberField(label: String, value: String, tag: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onChange(input.filter { it.isDigit() || it == '-' }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.testTag(tag)
    )
}

@Composable
private fun <T> ChoiceMenu(label: String, selected: String, options: List<Pair<String, T>>, tag: String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) {
            Text("$label: $selected")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, value) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { open = false; onSelect(value) },
                    modifier = Modifier.testTag("${tag}_option_$text")
                )
            }
        }
    }
}
