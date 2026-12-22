package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.bench.data.BenchConfigurableAction
import info.proteo.cupcakelims.bench.data.BenchGameControllerButton
import info.proteo.cupcakelims.bench.data.BenchMediaButton
import info.proteo.cupcakelims.bench.data.BenchRemappableKey
import info.proteo.cupcakelims.bench.data.BenchShortcutBinding
import info.proteo.cupcakelims.bench.data.BenchShortcutModifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BenchInputSettingsScreen(
    onBack: () -> Unit,
    viewModel: BenchInputSettingsViewModel = hiltViewModel()
) {
    val config by viewModel.config.collectAsState()
    var mediaExpanded by remember { mutableStateOf(true) }
    var gamepadExpanded by remember { mutableStateOf(false) }
    var keysExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("External Controllers & Shortcuts") },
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
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .testTag("benchInputSettingsList"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "intro") {
                    Text(
                        "Bind Bench Mode actions to media remotes, game controllers, programmable keypads, and keyboard shortcuts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                item(key = "shortcuts") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Keyboard Shortcuts",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.semantics { heading() }
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .toggleable(
                                        value = config.singleKeyShortcutsEnabled,
                                        role = Role.Switch,
                                        onValueChange = viewModel::setSingleKeyShortcutsEnabled
                                    )
                                    .testTag("singleKeyShortcutsToggle"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                                    Text("Single-Key Shortcuts (T / C)", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "When off, plain-letter shortcuts are disabled while Ctrl/Alt shortcuts remain active.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = config.singleKeyShortcutsEnabled, onCheckedChange = null)
                            }
                            HorizontalDivider()
                            ShortcutBindingEditorRow(
                                label = "Start / Pause Timer",
                                binding = config.timerShortcut,
                                effectiveLabel = config.timerShortcutDisplay ?: "Off",
                                keyTag = "timerShortcutKeyPicker",
                                modifierTag = "timerShortcutModifierPicker",
                                onBindingChange = viewModel::setTimerShortcut
                            )
                            ShortcutBindingEditorRow(
                                label = "Confirm Pending Action",
                                binding = config.confirmShortcut,
                                effectiveLabel = config.confirmShortcutDisplay ?: "Off",
                                keyTag = "confirmShortcutKeyPicker",
                                modifierTag = "confirmShortcutModifierPicker",
                                onBindingChange = viewModel::setConfirmShortcut
                            )
                            viewModel.shortcutConflictMessage?.let { message ->
                                Text(
                                    text = message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                        .testTag("shortcutConflictMessage")
                                )
                            }
                        }
                    }
                }

                item(key = "media_header") {
                    SectionToggleHeader(
                        title = "Media Remote Controls",
                        subtitle = "Bluetooth headsets, remotes, and HID media keys",
                        expanded = mediaExpanded,
                        onToggle = { mediaExpanded = !mediaExpanded },
                        headerTestTag = "mediaRemoteControlsHeader"
                    )
                }
                if (mediaExpanded) {
                    itemsIndexed(BenchMediaButton.entries, key = { _, b -> "media_${b.wireValue}" }) { _, button ->
                        ActionBindingRow(
                            title = button.title,
                            selectedAction = config.actionFor(button),
                            testTag = "mediaBinding_${button.wireValue}",
                            onSelect = { action -> viewModel.setMediaAction(button, action) }
                        )
                    }
                }

                item(key = "gamepad_header") {
                    SectionToggleHeader(
                        title = "Game Controller",
                        subtitle = "Bluetooth or USB gamepads and adaptive controllers",
                        expanded = gamepadExpanded,
                        onToggle = { gamepadExpanded = !gamepadExpanded },
                        headerTestTag = "gameControllerHeader"
                    )
                }
                if (gamepadExpanded) {
                    itemsIndexed(BenchGameControllerButton.entries, key = { _, b -> "gamepad_${b.wireValue}" }) { _, button ->
                        ActionBindingRow(
                            title = button.title,
                            selectedAction = config.actionFor(button),
                            testTag = "gamepadBinding_${button.wireValue}",
                            onSelect = { action -> viewModel.setGameControllerAction(button, action) }
                        )
                    }
                }

                item(key = "keys_header") {
                    SectionToggleHeader(
                        title = "Navigation & Function Keys",
                        subtitle = "Page Up/Down, arrows, and programmable F13–F24 switches",
                        expanded = keysExpanded,
                        onToggle = { keysExpanded = !keysExpanded },
                        headerTestTag = "remappableKeysHeader"
                    )
                }
                if (keysExpanded) {
                    item(key = "keys_hint") {
                        Text(
                            "Function keys F13–F24 work even while the Bench command field is focused.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    itemsIndexed(BenchRemappableKey.entries, key = { _, k -> "key_${k.wireValue}" }) { _, key ->
                        ActionBindingRow(
                            title = key.title,
                            selectedAction = config.actionFor(key),
                            testTag = "keyBinding_${key.wireValue}",
                            onSelect = { action -> viewModel.setKeyAction(key, action) }
                        )
                    }
                }

                item(key = "reset") {
                    OutlinedButton(
                        onClick = viewModel::resetToDefaults,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("resetBenchInputDefaultsButton")
                    ) {
                        Text("Reset Controls & Shortcuts to Defaults")
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionToggleHeader(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    headerTestTag: String
) {
    val stateLabel = if (expanded) "expanded" else "collapsed"
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clickable(onClick = onToggle)
                .semantics { contentDescription = "$title, $subtitle, $stateLabel" }
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(headerTestTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null
            )
        }
    }
}

@Composable
private fun ActionBindingRow(
    title: String,
    selectedAction: BenchConfigurableAction,
    testTag: String,
    onSelect: (BenchConfigurableAction) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable { menuOpen = true }
                    .semantics { contentDescription = "$title, ${selectedAction.title}" }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        selectedAction.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                BenchConfigurableAction.entries.forEach { action ->
                    DropdownMenuItem(
                        text = {
                            Text(if (action == selectedAction) "• ${action.title}" else action.title)
                        },
                        onClick = {
                            menuOpen = false
                            onSelect(action)
                        },
                        modifier = Modifier.testTag("actionOption_${action.wireValue}")
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutBindingEditorRow(
    label: String,
    binding: BenchShortcutBinding,
    effectiveLabel: String,
    keyTag: String,
    modifierTag: String,
    onBindingChange: (BenchShortcutBinding) -> Unit
) {
    var keyMenuOpen by remember { mutableStateOf(false) }
    var modifierMenuOpen by remember { mutableStateOf(false) }
    val keyLabel = if (binding.isDisabled) "Off" else binding.normalizedKey.uppercase()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "$label ($effectiveLabel)",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { keyMenuOpen = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .semantics { contentDescription = "$label key: $keyLabel" }
                        .testTag(keyTag)
                ) {
                    Text("Key: $keyLabel")
                }
                DropdownMenu(expanded = keyMenuOpen, onDismissRequest = { keyMenuOpen = false }) {
                    BenchShortcutBinding.AVAILABLE_KEYS.forEach { candidate ->
                        val title = if (candidate.isEmpty()) "Off" else candidate.uppercase()
                        DropdownMenuItem(
                            text = { Text(title) },
                            onClick = {
                                keyMenuOpen = false
                                onBindingChange(binding.copy(key = candidate))
                            }
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { modifierMenuOpen = true },
                    enabled = !binding.isDisabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .semantics { contentDescription = "$label modifier: ${binding.modifier.title}" }
                        .testTag(modifierTag)
                ) {
                    Text(binding.modifier.title)
                }
                DropdownMenu(expanded = modifierMenuOpen, onDismissRequest = { modifierMenuOpen = false }) {
                    BenchShortcutModifier.entries.forEach { mod ->
                        DropdownMenuItem(
                            text = { Text(mod.title) },
                            onClick = {
                                modifierMenuOpen = false
                                onBindingChange(binding.copy(modifier = mod))
                            }
                        )
                    }
                }
            }
        }
    }
}
