package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import info.proteo.cupcakelims.ui.theme.ProtocolLineSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilitySettingsScreen(
    onBack: () -> Unit,
    onOpenBenchInputSettings: () -> Unit = {},
    viewModel: AccessibilitySettingsViewModel = hiltViewModel()
) {
    val lineSpacing by viewModel.protocolLineSpacing.collectAsState()
    val useAtkinson by viewModel.useAtkinsonHyperlegible.collectAsState()
    val largerTapTargets by viewModel.largerTapTargets.collectAsState()
    val readingComfort = LocalReadingComfort.current
    val fontScalePercent = (LocalDensity.current.fontScale * 100f).toInt()

    TutorialScreenEffect("accessibilitySettings")

    val previewReagents = remember {
        listOf(
            StepReagentEntity(
                clientId = "preview-reagent-1",
                serverId = 1L,
                stepClientId = "preview-step",
                reagentServerId = null,
                reagentName = "1 M Tris-HCl (pH 7.5)",
                reagentUnit = "µL",
                quantity = 50.0,
                scalable = false,
                scalableFactor = 1.0
            )
        )
    }
    val previewAnnotated = remember(previewReagents) {
        StepTemplateRenderer.renderAnnotated(
            "Add %1.quantity% %1.unit% of %1.name%, mix gently by inversion, and incubate on ice for 15 minutes.",
            previewReagents
        )
    }

    val systemSummary = remember(readingComfort.isHighContrast, readingComfort.animatorsEnabled, fontScalePercent) {
        val parts = mutableListOf("Font scale $fontScalePercent%")
        if (readingComfort.isHighContrast) parts.add("High-contrast text on")
        if (!readingComfort.animatorsEnabled) parts.add("Animations off")
        parts.joinToString(" · ")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accessibility") },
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
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    "Protocol Line Spacing",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("protocolLineSpacingPicker")
                ) {
                    ProtocolLineSpacing.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ProtocolLineSpacing.entries.size
                            ),
                            onClick = { viewModel.setProtocolLineSpacing(option) },
                            selected = lineSpacing == option,
                            label = { Text(option.label) }
                        )
                    }
                }
                Text(
                    "Adds vertical breathing room between lines of protocol steps and notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                Text(
                    "Protocol Typeface",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = useAtkinson,
                            role = Role.Switch,
                            onValueChange = viewModel::setUseAtkinsonHyperlegible
                        )
                        .padding(vertical = 8.dp)
                        .testTag("atkinsonHyperlegibleToggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text("Atkinson Hyperlegible Font", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "High-legibility typeface (SIL OFL) designed for low-vision readers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = useAtkinson, onCheckedChange = null)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                Text(
                    "Preview",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = previewAnnotated,
                        style = readingComfort.applyToProtocolStyle(MaterialTheme.typography.bodyLarge),
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("readingComfortPreviewText")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                Text(
                    "Motor & Touch",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .toggleable(
                            value = largerTapTargets,
                            role = Role.Switch,
                            onValueChange = viewModel::setLargerTapTargets
                        )
                        .padding(vertical = 8.dp)
                        .testTag("largerTapTargetsToggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text("Larger Tap Targets", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Enlarges buttons and spacing in Bench Mode and step timers for easier tapping with gloves or reduced dexterity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = largerTapTargets, onCheckedChange = null)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(onClick = onOpenBenchInputSettings)
                        .padding(vertical = 8.dp)
                        .testTag("benchInputSettingsLink"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text("External Controllers & Shortcuts", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Configure media remotes, game controllers, function keys, and T/C shortcuts for Bench Mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                Text(
                    "System Accessibility Settings",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() }
                )
                Text(
                    "Cupcake follows Android system font scaling, high-contrast text, and animator scale automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    systemSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("systemAccessibilitySummary")
                )
            }
        }
    }
}
