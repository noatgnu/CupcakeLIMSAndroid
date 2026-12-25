package info.proteo.cupcakelims.protocol.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.components.DurationInputFields
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import info.proteo.cupcakelims.wear.shared.CupcakeDuration
import kotlinx.coroutines.flow.emptyFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionDetailScreen(
    onBack: () -> Unit,
    viewModel: SectionDetailViewModel = hiltViewModel()
) {
    val sectionWithSteps by viewModel.sectionWithSteps.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()

    TutorialScreenEffect("protocolSection:${viewModel.clientId.lowercase()}")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        sectionWithSteps?.section?.sectionDescription?.takeIf { it.isNotBlank() }
                            ?: "Section"
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = true)) {
                val steps = sectionWithSteps?.steps.orEmpty().sortedBy { it.order }
                items(steps, key = { it.clientId }) { step ->
                    val reagents by viewModel.stepReagents(step.clientId)
                        .collectAsState(initial = emptyList())
                    StepRow(
                        step,
                        isSignedIn,
                        reagents,
                        onEdit = { viewModel.openEditStepDialog(step) },
                        onDelete = { viewModel.deleteStep(step.clientId) },
                        onAttachReagent = { viewModel.openAttachReagentDialog(step.clientId) },
                        lookupMissing = viewModel::lookupMissingStepReagents
                    )
                    reagents.forEach { reagent ->
                        val reagentEditable = isEditableInContext(reagent.serverId)
                        val reagentActions = buildList {
                            if (reagentEditable) {
                                add(CustomAccessibilityAction("Edit reagent") {
                                    viewModel.openEditReagentDialog(reagent)
                                    true
                                })
                                add(CustomAccessibilityAction("Remove reagent") {
                                    viewModel.detachReagent(reagent.clientId)
                                    true
                                })
                            }
                        }
                        ListItem(
                            headlineContent = {
                                Text(reagent.reagentName, style = MaterialTheme.typography.bodyMedium)
                            },
                            supportingContent = {
                                Text(
                                    buildString {
                                        append(formatReagentQuantity(reagent.quantity))
                                        if (reagent.reagentUnit.isNotBlank()) append(" ${reagent.reagentUnit}")
                                        if (reagent.scalable) {
                                            val scaled = reagent.quantity * reagent.scalableFactor
                                            append(" · ×${formatReagentQuantity(reagent.scalableFactor)} = ${formatReagentQuantity(scaled)}")
                                            if (reagent.reagentUnit.isNotBlank()) append(" ${reagent.reagentUnit}")
                                        }
                                        if (viewModel.showsReagentSyncStatus && reagent.serverId == null) append(" · Not synced")
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Outlined.Science, contentDescription = null)
                            },
                            trailingContent = {
                                if (reagentEditable) {
                                    IconButton(onClick = { viewModel.detachReagent(reagent.clientId) }) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Remove reagent",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .padding(start = 24.dp)
                                .tutorialAnchor("step.reagent.${reagent.clientId.lowercase()}")
                                .clickable(enabled = reagentEditable) { viewModel.openEditReagentDialog(reagent) }
                                .semantics {
                                    if (reagentActions.isNotEmpty()) {
                                        customActions = reagentActions
                                    }
                                }
                                .testTag("stepReagent_${reagent.reagentName}")
                        )
                    }
                    HorizontalDivider()
                }
            }
            if (viewModel.reagentStepClientId != null) {
                AttachReagentDialog(viewModel)
            }
            if (viewModel.editingStepReagent != null) {
                EditStepReagentDialog(viewModel)
            }
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Button(
                onClick = viewModel::openAddStepDialog,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .tutorialAnchor("section.addStep")
            ) {
                Text("Add Step")
            }
        }
    }

    if (viewModel.showAddStepDialog) {
        val isEditing = viewModel.editingStepClientId != null
        var isShowingInsertReagentPicker by remember { mutableStateOf(false) }
        val editingReagents by (viewModel.editingStepClientId?.let { viewModel.stepReagents(it) } ?: emptyFlow())
            .collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = viewModel::dismissAddStepDialog,
            title = { Text(if (isEditing) "Edit Step" else "Add Step") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.newStepDescription,
                        onValueChange = viewModel::onNewStepDescriptionChange,
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = { isShowingInsertReagentPicker = true },
                        modifier = Modifier.testTag("insertReagentTokenButton")
                    ) {
                        Icon(Icons.Outlined.Science, contentDescription = null)
                        Text("Insert Reagent")
                    }
                    DurationInputFields(
                        values = viewModel.newStepDuration,
                        onValuesChange = viewModel::onNewStepDurationChange,
                        testTagPrefix = "stepDuration"
                    )
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveStep,
                    enabled = viewModel.newStepDescription.text.isNotBlank() && !viewModel.isSaving
                ) { Text(if (isEditing) "Save" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddStepDialog) { Text("Cancel") }
            }
        )
        if (isShowingInsertReagentPicker) {
            InsertReagentTokenDialog(
                reagents = editingReagents,
                allowsLocalTokens = viewModel.allowsLocalReagentTokens,
                onInsert = { token ->
                    viewModel.insertReagentToken(token)
                    isShowingInsertReagentPicker = false
                },
                onDismiss = { isShowingInsertReagentPicker = false }
            )
        }
    }
}

@Composable
private fun InsertReagentTokenDialog(
    reagents: List<StepReagentEntity>,
    allowsLocalTokens: Boolean,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Insert Reagent") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (reagents.isEmpty()) {
                    Text(
                        "No reagents attached to this step yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                reagents.forEach { reagent ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(reagent.reagentName, style = MaterialTheme.typography.titleSmall)
                        val id = reagent.serverId?.toString()
                            ?: reagent.clientId.lowercase().takeIf { allowsLocalTokens }
                        if (id == null) {
                            Text(
                                "Syncing… available once this reagent finishes syncing.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            ReagentTokenOption("Name", "%$id.name%", onInsert)
                            ReagentTokenOption("Quantity", "%$id.quantity%", onInsert)
                            if (reagent.scalable) {
                                ReagentTokenOption("Scaled Quantity", "%$id.scaled_quantity%", onInsert)
                            }
                            ReagentTokenOption("Unit", "%$id.unit%", onInsert)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ReagentTokenOption(title: String, token: String, onInsert: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onInsert(token) }
            .testTag("reagentTokenOption_$title"),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title)
        Text(
            token,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun AttachReagentDialog(viewModel: SectionDetailViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::dismissAttachReagentDialog,
        title = { Text("Attach Reagent") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = viewModel.reagentName,
                    onValueChange = viewModel::onReagentNameChange,
                    label = { Text("Reagent name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reagentNameField")
                )
                viewModel.reagentSuggestions.forEach { suggestion ->
                    ListItem(
                        headlineContent = { Text(suggestion.name) },
                        supportingContent = { Text(suggestion.unit) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.pickReagentSuggestion(suggestion) }
                            .testTag("reagentSuggestion_${suggestion.name}")
                    )
                }
                OutlinedTextField(
                    value = viewModel.reagentUnit,
                    onValueChange = viewModel::onReagentUnitChange,
                    label = { Text("Unit") },
                    isError = viewModel.reagentName.isNotBlank() && viewModel.reagentUnit.isBlank(),
                    supportingText = {
                        if (viewModel.reagentName.isNotBlank() && viewModel.reagentUnit.isBlank()) {
                            Text("A unit is required.")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                OutlinedTextField(
                    value = viewModel.reagentQuantity,
                    onValueChange = viewModel::onReagentQuantityChange,
                    label = { Text("Quantity") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .toggleable(
                            value = viewModel.reagentScalable,
                            role = Role.Switch,
                            onValueChange = viewModel::onReagentScalableChange
                        )
                        .testTag("attachReagentScalableSwitch"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Scalable")
                    Switch(
                        checked = viewModel.reagentScalable,
                        onCheckedChange = null
                    )
                }
                if (viewModel.reagentScalable) {
                    OutlinedTextField(
                        value = viewModel.reagentScalableFactor,
                        onValueChange = viewModel::onReagentScalableFactorChange,
                        label = { Text("Scale factor") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("attachReagentScaleFactorField")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::attachReagent,
                enabled = viewModel.canAttachReagent,
                modifier = Modifier.testTag("attachReagentButton")
            ) { Text("Attach") }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissAttachReagentDialog) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditStepReagentDialog(viewModel: SectionDetailViewModel) {
    val reagent = viewModel.editingStepReagent ?: return
    val previewScaled = remember(
        viewModel.editReagentQuantity,
        viewModel.editReagentScalable,
        viewModel.editReagentScalableFactor
    ) {
        val qty = viewModel.editReagentQuantity.toDoubleOrNull()
        val factor = viewModel.editReagentScalableFactor.toDoubleOrNull()
        if (viewModel.editReagentScalable && qty != null && factor != null) qty * factor else null
    }
    AlertDialog(
        onDismissRequest = viewModel::dismissEditReagentDialog,
        title = { Text("Edit ${reagent.reagentName}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = viewModel.editReagentQuantity,
                    onValueChange = viewModel::onEditReagentQuantityChange,
                    label = { Text("Quantity (${reagent.reagentUnit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editReagentQuantityField")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .toggleable(
                            value = viewModel.editReagentScalable,
                            role = Role.Switch,
                            onValueChange = viewModel::onEditReagentScalableChange
                        )
                        .testTag("editReagentScalableSwitch"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Scalable")
                    Switch(
                        checked = viewModel.editReagentScalable,
                        onCheckedChange = null
                    )
                }
                if (viewModel.editReagentScalable) {
                    OutlinedTextField(
                        value = viewModel.editReagentScalableFactor,
                        onValueChange = viewModel::onEditReagentScalableFactorChange,
                        label = { Text("Scale factor") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("editReagentScaleFactorField")
                    )
                    previewScaled?.let { scaled ->
                        Text(
                            text = "Scaled quantity: ${StepTemplateRenderer.formatQuantity(scaled)} ${reagent.reagentUnit}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::saveEditedReagent,
                enabled = viewModel.canSaveEditedReagent,
                modifier = Modifier.testTag("saveStepReagentButton")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissEditReagentDialog) { Text("Cancel") }
        }
    )
}

@Composable
private fun StepRow(
    step: ProtocolStepEntity,
    isSignedIn: Boolean,
    reagents: List<StepReagentEntity>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAttachReagent: () -> Unit,
    lookupMissing: suspend (List<Long>) -> List<DeletedResourceDto>
) {
    val subtitle = buildString {
        append(
            when {
                step.serverId != null -> "Synced"
                isSignedIn -> "Pending sync"
                else -> "Local only"
            }
        )
        step.stepDuration?.let { append(" · ${CupcakeDuration.compact(it)}") }
    }
    val readingComfort = LocalReadingComfort.current
    val stepEditable = isEditableInContext(step.serverId)
    val stepActions = buildList {
        add(CustomAccessibilityAction("Attach reagent") { onAttachReagent(); true })
        if (stepEditable) {
            add(CustomAccessibilityAction("Edit step") { onEdit(); true })
            add(CustomAccessibilityAction("Delete step") { onDelete(); true })
        }
    }
    ListItem(
        modifier = Modifier.semantics { customActions = stepActions },
        headlineContent = {
            Text(
                text = StepTemplateRenderer.renderAnnotated(step.stepDescription, reagents),
                style = readingComfort.applyToProtocolStyle(MaterialTheme.typography.bodyLarge)
            )
        },
        supportingContent = {
            Column {
                Text(subtitle)
                if (StepTemplateRenderer.hasUnresolvedTokens(step.stepDescription, reagents)) {
                    MissingResourceBadge(
                        kind = "Reagent",
                        detail = MISSING_STEP_REAGENT_DETAIL,
                        modifier = Modifier.padding(top = 4.dp),
                        lookup = { lookupMissing(StepTemplateRenderer.unresolvedTokenServerIds(step.stepDescription, reagents)) }
                    )
                }
            }
        },
        trailingContent = {
            Row {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.tutorialAnchor("step.actions.${step.clientId.lowercase()}")
                    ) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Step actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Attach reagent") },
                            leadingIcon = { Icon(Icons.Outlined.Science, contentDescription = null) },
                            onClick = { menuOpen = false; onAttachReagent() }
                        )
                        val stepEditable = isEditableInContext(step.serverId)
                        DropdownMenuItem(
                            text = { Text("Edit step") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            enabled = stepEditable,
                            onClick = { menuOpen = false; onEdit() }
                        )
                        if (stepEditable) DropdownMenuItem(
                            text = { Text("Delete step", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
    )
}

private fun formatReagentQuantity(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

private const val MISSING_STEP_REAGENT_DETAIL =
    "This step refers to a reagent that is no longer available to you. It may have been removed from the step or deleted, or you may no longer have access to it."
