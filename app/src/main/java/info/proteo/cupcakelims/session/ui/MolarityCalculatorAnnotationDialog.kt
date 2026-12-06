package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.session.data.MolarityCalcOutcome
import info.proteo.cupcakelims.session.data.MolarityCalculator
import info.proteo.cupcakelims.session.data.MolarityHistoryEntry
import info.proteo.cupcakelims.session.data.MolarityInputs
import info.proteo.cupcakelims.session.data.MolarityMode
import info.proteo.cupcakelims.session.data.MolarityUnits
import info.proteo.cupcakelims.session.data.encodeMolarityHistory
import info.proteo.cupcakelims.storage.data.ReagentSuggestion
import kotlinx.coroutines.delay
import java.util.Locale

private val molarityUnitNames = MolarityUnits.molarity.map { it.first }
private val volumeUnitNames = MolarityUnits.volume.map { it.first }
private val massUnitNames = MolarityUnits.mass.map { it.first }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MolarityCalculatorAnnotationDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    onSearchReagents: suspend (String) -> List<ReagentSuggestion> = { emptyList() }
) {
    var mode by remember { mutableStateOf(MolarityMode.DYNAMIC) }
    var concentration by remember { mutableStateOf("") }
    var concentrationUnit by remember { mutableStateOf("mM") }
    var volume by remember { mutableStateOf("") }
    var volumeUnit by remember { mutableStateOf("mL") }
    var molecularWeight by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var weightUnit by remember { mutableStateOf("mg") }
    var stockConcentration by remember { mutableStateOf("") }
    var stockConcentrationUnit by remember { mutableStateOf("M") }
    var targetConcentration by remember { mutableStateOf("") }
    var targetConcentrationUnit by remember { mutableStateOf("M") }
    var stockVolume by remember { mutableStateOf("") }
    var stockVolumeUnit by remember { mutableStateOf("mL") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var lastEntry by remember { mutableStateOf<MolarityHistoryEntry?>(null) }
    val history = remember { mutableStateListOf<MolarityHistoryEntry>() }
    var reagentSearchText by remember { mutableStateOf("") }
    var isSearchingReagents by remember { mutableStateOf(false) }
    var reagentSuggestions by remember { mutableStateOf<List<ReagentSuggestion>>(emptyList()) }

    LaunchedEffect(reagentSearchText) {
        if (reagentSearchText.isBlank()) {
            reagentSuggestions = emptyList()
            isSearchingReagents = false
            return@LaunchedEffect
        }
        delay(300)
        isSearchingReagents = true
        reagentSuggestions = try {
            onSearchReagents(reagentSearchText)
        } finally {
            isSearchingReagents = false
        }
    }

    fun clearForm() {
        concentration = ""
        volume = ""
        molecularWeight = ""
        weight = ""
        stockConcentration = ""
        targetConcentration = ""
        stockVolume = ""
        errorText = null
        lastEntry = null
        reagentSearchText = ""
        reagentSuggestions = emptyList()
    }

    fun compute() {
        val inputs = MolarityInputs(
            concentration = concentration.toDoubleOrNull(),
            concentrationUnit = concentrationUnit,
            volume = volume.toDoubleOrNull(),
            volumeUnit = volumeUnit,
            molecularWeight = molecularWeight.toDoubleOrNull(),
            weight = weight.toDoubleOrNull(),
            weightUnit = weightUnit,
            stockConcentration = stockConcentration.toDoubleOrNull(),
            stockConcentrationUnit = stockConcentrationUnit,
            targetConcentration = targetConcentration.toDoubleOrNull(),
            targetConcentrationUnit = targetConcentrationUnit,
            stockVolume = stockVolume.toDoubleOrNull(),
            stockVolumeUnit = stockVolumeUnit
        )
        when (val outcome = MolarityCalculator.calculate(mode, inputs)) {
            is MolarityCalcOutcome.Failure -> {
                errorText = outcome.message
                lastEntry = null
            }
            is MolarityCalcOutcome.Success -> {
                errorText = null
                val entry = outcome.entry
                history.add(entry)
                lastEntry = entry
                if (mode == MolarityMode.DYNAMIC) {
                    val computed = entry.result.toString()
                    when (entry.calculatedField) {
                        "concentration" -> concentration = computed
                        "volume" -> volume = computed
                        "molecularWeight" -> molecularWeight = computed
                        "weight" -> weight = computed
                    }
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Molarity Calculator") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(
                            onClick = { onSave(encodeMolarityHistory(history)) },
                            enabled = history.isNotEmpty()
                        ) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())
            ) {
                ModePicker(mode) { mode = it; errorText = null; lastEntry = null }

                Text(
                    when (mode) {
                        MolarityMode.DYNAMIC -> "Fill any 3 of 4, the 4th is calculated"
                        MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION -> "C1 × V1 = C2 × V2"
                        else -> "Inputs"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(vertical = 8.dp)
                )

                when (mode) {
                    MolarityMode.DYNAMIC -> {
                        UnitField("Concentration", concentration, { concentration = it }, concentrationUnit, { concentrationUnit = it }, molarityUnitNames)
                        UnitField("Volume", volume, { volume = it }, volumeUnit, { volumeUnit = it }, volumeUnitNames)
                        PlainNumberField("Molecular Weight (g/mol)", molecularWeight) { molecularWeight = it }
                        UnitField("Weight", weight, { weight = it }, weightUnit, { weightUnit = it }, massUnitNames)
                    }
                    MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION -> {
                        UnitField("Concentration", concentration, { concentration = it }, concentrationUnit, { concentrationUnit = it }, molarityUnitNames)
                        UnitField("Volume", volume, { volume = it }, volumeUnit, { volumeUnit = it }, volumeUnitNames)
                        PlainNumberField("Molecular Weight (g/mol)", molecularWeight) { molecularWeight = it }
                        ResultUnitPicker(weightUnit, { weightUnit = it }, massUnitNames)
                    }
                    MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION -> {
                        UnitField("Weight", weight, { weight = it }, weightUnit, { weightUnit = it }, massUnitNames)
                        UnitField("Concentration", concentration, { concentration = it }, concentrationUnit, { concentrationUnit = it }, molarityUnitNames)
                        PlainNumberField("Molecular Weight (g/mol)", molecularWeight) { molecularWeight = it }
                        ResultUnitPicker(volumeUnit, { volumeUnit = it }, volumeUnitNames)
                    }
                    MolarityMode.CONCENTRATION_FROM_MASS_AND_VOLUME -> {
                        UnitField("Weight", weight, { weight = it }, weightUnit, { weightUnit = it }, massUnitNames)
                        UnitField("Volume", volume, { volume = it }, volumeUnit, { volumeUnit = it }, volumeUnitNames)
                        PlainNumberField("Molecular Weight (g/mol)", molecularWeight) { molecularWeight = it }
                        ResultUnitPicker(concentrationUnit, { concentrationUnit = it }, molarityUnitNames)
                    }
                    MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION -> {
                        UnitField("Stock Concentration", stockConcentration, { stockConcentration = it }, stockConcentrationUnit, { stockConcentrationUnit = it }, molarityUnitNames)
                        UnitField("Target Concentration", targetConcentration, { targetConcentration = it }, targetConcentrationUnit, { targetConcentrationUnit = it }, molarityUnitNames)
                        UnitField("Stock Volume", stockVolume, { stockVolume = it }, stockVolumeUnit, { stockVolumeUnit = it }, volumeUnitNames)
                        ResultUnitPicker(volumeUnit, { volumeUnit = it }, volumeUnitNames)
                    }
                }

                if (mode != MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION) {
                    Text(
                        "Look Up Molecular Weight",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    OutlinedTextField(
                        value = reagentSearchText,
                        onValueChange = { reagentSearchText = it },
                        label = { Text("Search reagents…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                    )
                    when {
                        isSearchingReagents -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        reagentSearchText.isNotBlank() && reagentSuggestions.isEmpty() ->
                            Text(
                                "No reagents with a molecular weight match that search.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        else -> reagentSuggestions.forEach { suggestion ->
                            val mw = suggestion.reagent.molecularWeight
                            if (mw != null) {
                                TextButton(
                                    onClick = {
                                        molecularWeight = mw.toString()
                                        reagentSearchText = ""
                                        reagentSuggestions = emptyList()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text("${suggestion.reagent.reagentName ?: "Unknown"} (${String.format(Locale.US, "%.2f", mw)} g/mol)")
                                        suggestion.locationBreadcrumb?.let { breadcrumb ->
                                            Text(
                                                "📦 $breadcrumb",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Button(onClick = { compute() }, modifier = Modifier.weight(1f)) { Text("Calculate") }
                    OutlinedButton(onClick = { clearForm() }, modifier = Modifier.padding(start = 8.dp)) { Text("Clear") }
                }

                errorText?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                }
                lastEntry?.let { entry ->
                    Text(
                        MolarityCalculator.formatExpression(entry),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("History (${history.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 4.dp))
                history.reversed().forEach { entry ->
                    Text(
                        MolarityCalculator.formatExpression(entry),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ModePicker(mode: MolarityMode, onModeChange: (MolarityMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Mode", style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(mode.label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MolarityMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = { onModeChange(option); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun PlainNumberField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
}

@Composable
private fun ResultUnitPicker(unit: String, onUnitChange: (String) -> Unit, units: List<String>) {
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Text("Result Unit", style = MaterialTheme.typography.labelMedium)
        UnitPicker(unit, onUnitChange, units)
    }
}

@Composable
private fun UnitField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    unit: String,
    onUnitChange: (String) -> Unit,
    units: List<String>
) {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
        UnitPicker(unit, onUnitChange, units)
    }
}

@Composable
private fun UnitPicker(unit: String, onUnitChange: (String) -> Unit, units: List<String>) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = true }) { Text(unit) }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        units.forEach { option ->
            DropdownMenuItem(text = { Text(option) }, onClick = { onUnitChange(option); expanded = false })
        }
    }
}
