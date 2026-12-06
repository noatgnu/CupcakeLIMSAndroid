package info.proteo.cupcakelims.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetadataSettingsScreen(
    onBack: () -> Unit,
    onOpenOfflineData: () -> Unit,
    viewModel: MetadataSettingsViewModel = hiltViewModel()
) {
    var picking by remember { mutableStateOf<PickerTarget?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Metadata") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            ListItem(
                headlineContent = { Text("Default Schema") },
                supportingContent = { Text(viewModel.labelFor(viewModel.defaultSchema)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { picking = PickerTarget.GLOBAL }
                    .semantics { contentDescription = "defaultSchemaPicker" }
            )
            HorizontalDivider()
            Text(
                "When adding a metadata field, template search prefers this schema. " +
                    "The same column can exist in several schemas, pick a default here, " +
                    "or switch schemas per-search.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            if (!viewModel.isSchemaDataAvailable) {
                ListItem(
                    headlineContent = { Text("No schema data on this device") },
                    supportingContent = {
                        Text("Import \"SDRF Schemas\" in Offline Ontology Data to choose a default.")
                    },
                    modifier = Modifier.fillMaxWidth().clickable { onOpenOfflineData() }
                )
                HorizontalDivider()
            }

            if (viewModel.isInstance) {
                Text(
                    "THIS INSTANCE",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
                )
                ListItem(
                    headlineContent = { Text("Override for This Instance") },
                    trailingContent = {
                        Switch(
                            checked = viewModel.overrideEnabled,
                            onCheckedChange = viewModel::onOverrideEnabledChange,
                            modifier = Modifier.semantics {
                                contentDescription = "defaultSchemaOverrideToggle"
                            }
                        )
                    }
                )
                HorizontalDivider()
                if (viewModel.overrideEnabled) {
                    ListItem(
                        headlineContent = { Text("Default Schema Override") },
                        supportingContent = { Text(viewModel.labelFor(viewModel.instanceSchema)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { picking = PickerTarget.INSTANCE }
                            .semantics { contentDescription = "defaultSchemaOverridePicker" }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    picking?.let { target ->
        val selected = if (target == PickerTarget.GLOBAL) viewModel.defaultSchema else viewModel.instanceSchema
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text("Default Schema") },
            text = {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        SchemaOption("None (show all schemas)", selected.isEmpty()) {
                            if (target == PickerTarget.GLOBAL) {
                                viewModel.onDefaultSchemaChange("")
                            } else {
                                viewModel.onInstanceSchemaChange("")
                            }
                            picking = null
                        }
                        viewModel.schemas.forEach { schema ->
                            SchemaOption(schema.label, selected == schema.name) {
                                if (target == PickerTarget.GLOBAL) {
                                    viewModel.onDefaultSchemaChange(schema.name)
                                } else {
                                    viewModel.onInstanceSchemaChange(schema.name)
                                }
                                picking = null
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = null }) { Text("Cancel") }
            }
        )
    }
}

private enum class PickerTarget { GLOBAL, INSTANCE }

@Composable
private fun SchemaOption(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected = selected, onClick = onClick) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}
