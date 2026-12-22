package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    val keepScreenOn by viewModel.keepScreenOn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    "Appearance",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                AppearancePicker(selected = globalAppearance, onSelect = viewModel::setGlobalAppearance)

                if (activeContext is ActiveContext.Instance) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = instanceOverrideEnabled,
                                role = Role.Switch,
                                onValueChange = viewModel::setInstanceOverrideEnabled
                            )
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Override for This Instance",
                            modifier = Modifier.weight(1f).padding(end = 16.dp)
                        )
                        Switch(checked = instanceOverrideEnabled, onCheckedChange = null)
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
                Text(
                    "Step Text Size",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = useFixedStepTextSize,
                            role = Role.Switch,
                            onValueChange = viewModel::setUseFixedStepTextSize
                        )
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Use Fixed Text Size",
                        modifier = Modifier.weight(1f).padding(end = 16.dp)
                    )
                    Switch(checked = useFixedStepTextSize, onCheckedChange = null)
                }
                if (useFixedStepTextSize) {
                    Slider(
                        value = stepTextSize.toFloat(),
                        onValueChange = { viewModel.setStepTextSize(it.toInt()) },
                        valueRange = 12f..28f,
                        steps = 15,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                    Text(
                        "The quick brown fox jumps over the lazy dog.",
                        fontSize = stepTextSize.sp,
                        lineHeight = (stepTextSize * 1.4f).sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
                Text(
                    "Screen",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = keepScreenOn,
                            role = Role.Switch,
                            onValueChange = viewModel::setKeepScreenOn
                        )
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text("Keep Screen On")
                        Text(
                            "Prevents the device from locking or dimming while you're inside an active session. Has no effect elsewhere in the app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = keepScreenOn, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
private fun AppearancePicker(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        APPEARANCE_OPTIONS.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = APPEARANCE_OPTIONS.size
                ),
                onClick = { onSelect(value) },
                selected = selected == value,
                label = { Text(label) }
            )
        }
    }
}
