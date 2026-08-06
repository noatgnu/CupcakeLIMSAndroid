package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext

private val APPEARANCE_OPTIONS = listOf("system" to "System", "light" to "Light", "dark" to "Dark")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsScreen(
    onBack: () -> Unit,
    viewModel: AppearanceSettingsViewModel = hiltViewModel()
) {
    val activeContext by viewModel.activeContext.collectAsState()
    val globalAppearance by viewModel.globalAppearance.collectAsState()
    val instanceOverrideEnabled by viewModel.instanceOverrideEnabled.collectAsState()
    val instanceAppearance by viewModel.instanceAppearance.collectAsState()
    val useFixedStepTextSize by viewModel.useFixedStepTextSize.collectAsState()
    val stepTextSize by viewModel.stepTextSize.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            AppearancePicker(selected = globalAppearance, onSelect = viewModel::setGlobalAppearance)

            if (activeContext is ActiveContext.Instance) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Override for This Instance")
                    Switch(checked = instanceOverrideEnabled, onCheckedChange = viewModel::setInstanceOverrideEnabled)
                }
                if (instanceOverrideEnabled) {
                    AppearancePicker(
                        selected = instanceAppearance,
                        onSelect = viewModel::setInstanceAppearance,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            Text("Step Text Size", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Use Fixed Text Size")
                Switch(checked = useFixedStepTextSize, onCheckedChange = viewModel::setUseFixedStepTextSize)
            }
            if (useFixedStepTextSize) {
                Slider(
                    value = stepTextSize.toFloat(),
                    onValueChange = { viewModel.setStepTextSize(it.toInt()) },
                    valueRange = 12f..28f,
                    steps = 15,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Text(
                    "The quick brown fox jumps over the lazy dog.",
                    fontSize = stepTextSize.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun AppearancePicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        APPEARANCE_OPTIONS.forEach { (value, label) ->
            TextButton(onClick = { onSelect(value) }) {
                Text(
                    label,
                    color = if (selected == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
