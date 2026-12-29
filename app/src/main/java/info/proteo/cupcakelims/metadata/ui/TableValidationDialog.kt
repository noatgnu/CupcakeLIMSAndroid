package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.asynctask.data.SchemaValidationResult
import info.proteo.cupcakelims.asynctask.data.TableValidationReport
import info.proteo.cupcakelims.asynctask.data.ValidationIssue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableValidationDialog(
    tableId: Long?,
    taskId: String?,
    onDismiss: () -> Unit
) {
    val viewModel = hiltViewModel<TableValidationViewModel>(key = "table-validation-${tableId ?: taskId}")
    LaunchedEffect(tableId, taskId) {
        if (taskId != null) viewModel.showReport(taskId) else viewModel.prepare()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().testTag("tableValidationDialog")) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Validate SDRF") },
                        navigationIcon = {
                            IconButton(onClick = onDismiss, modifier = Modifier.testTag("closeValidationButton")) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close")
                            }
                        }
                    )
                }
            ) { padding ->
                Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                    when (val phase = viewModel.phase) {
                        TableValidationPhase.Setup -> ValidationSetup(viewModel, onValidate = { tableId?.let(viewModel::validate) })
                        is TableValidationPhase.Running -> ValidationRunning(phase)
                        is TableValidationPhase.Finished -> ValidationReportList(
                            report = phase.report,
                            onValidateAgain = if (tableId != null) viewModel::startOver else null
                        )
                        is TableValidationPhase.Failed -> ValidationFailed(
                            message = phase.message,
                            onRetry = if (tableId != null) viewModel::startOver else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ValidationSetup(viewModel: TableValidationViewModel, onValidate: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(
                    "The server checks the table against the SDRF schemas you pick: required columns, column names, " +
                        "value formats and, unless you skip it, ontology terms.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("Options", style = MaterialTheme.typography.titleSmall)
                ValidationOption("Check SDRF format", viewModel.validateSdrfFormat, "validationSdrfFormatToggle") { viewModel.validateSdrfFormat = it }
                ValidationOption("Include sample pools", viewModel.includePools, "validationIncludePoolsToggle") { viewModel.includePools = it }
                ValidationOption("Skip ontology lookups (faster)", viewModel.skipOntology, "validationSkipOntologyToggle") { viewModel.skipOntology = it }
                Spacer(Modifier.height(12.dp))
                Text("Schemas", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = viewModel.schemaQuery,
                    onValueChange = { viewModel.schemaQuery = it },
                    label = { Text("Search schemas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("validationSchemaSearchField")
                )
                if (viewModel.isLoadingSchemas) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                viewModel.loadError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(viewModel.visibleSchemas, key = { it.name }) { schema ->
                val selected = schema.name in viewModel.selectedSchemas
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { viewModel.toggleSchema(schema.name) }
                        .padding(vertical = 4.dp)
                        .testTag("validationSchema_${schema.name}")
                ) {
                    Checkbox(checked = selected, onCheckedChange = null)
                    Column(modifier = Modifier.padding(start = 8.dp).weight(1f)) {
                        Text(schema.displayName ?: schema.name, style = MaterialTheme.typography.bodyLarge)
                        val detail = listOfNotNull(
                            schema.description?.takeIf { it.isNotBlank() },
                            schema.columnCount.takeIf { it > 0 }?.let { "$it columns" }
                        ).joinToString(" · ")
                        if (detail.isNotEmpty()) {
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        val count = viewModel.selectedSchemas.size
        Button(
            onClick = onValidate,
            enabled = count > 0,
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("runValidationButton")
        ) {
            Text(if (count == 1) "Validate with 1 schema" else "Validate with $count schemas")
        }
    }
}

@Composable
private fun ValidationOption(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun ValidationRunning(phase: TableValidationPhase.Running) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(modifier = Modifier.testTag("validationProgress"))
        Spacer(Modifier.height(16.dp))
        Text(phase.description ?: "Validating", style = MaterialTheme.typography.bodyLarge)
        if (phase.percent > 0) {
            Text("${phase.percent}%", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "You can close this. The validation keeps running and its report stays in Async Tasks.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ValidationFailed(message: String, onRetry: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("validationFailedMessage"))
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onRetry) { Text("Try Again") }
        }
    }
}

@Composable
private fun ValidationReportList(report: TableValidationReport, onValidateAgain: (() -> Unit)?) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("validationReport"),
        contentPadding = PaddingValues(16.dp)
    ) {
        item(key = "summary") { ValidationSummary(report) }
        if (report.generalErrors.isNotEmpty() || report.generalWarnings.isNotEmpty()) {
            item(key = "general") { SchemaHeader("General", report.generalErrors.isEmpty(), report.generalErrors.size, report.generalWarnings.size) }
            itemsIndexed(report.generalErrors + report.generalWarnings, key = { index, _ -> "general_$index" }) { index, issue ->
                IssueRow(issue, "validationIssue_general_$index")
            }
        }
        report.schemas.forEach { schema ->
            item(key = "schema_${schema.schemaName}") {
                SchemaHeader(schema.schemaName, schema.success, schema.errors.size, schema.warnings.size)
            }
            if (schema.errors.isEmpty() && schema.warnings.isEmpty()) {
                item(key = "schema_ok_${schema.schemaName}") {
                    Text("No problems found.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
                }
            }
            itemsIndexed(issuesOf(schema), key = { index, _ -> "issue_${schema.schemaName}_$index" }) { index, issue ->
                IssueRow(issue, "validationIssue_${schema.schemaName}_$index")
            }
        }
        if (onValidateAgain != null) {
            item(key = "again") {
                OutlinedButton(
                    onClick = onValidateAgain,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("validateAgainButton")
                ) { Text("Validate Again") }
            }
        }
    }
}

private fun issuesOf(schema: SchemaValidationResult): List<ValidationIssue> = schema.errors + schema.warnings

@Composable
private fun ValidationSummary(report: TableValidationReport) {
    val passed = report.success
    Surface(
        color = if (passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("validationSummary")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                if (passed) "Passed" else "Needs attention",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "${report.passedSchemas} of ${report.totalSchemas} schemas passed · " +
                    "${report.errorCount} ${if (report.errorCount == 1) "error" else "errors"}, " +
                    "${report.warningCount} ${if (report.warningCount == 1) "warning" else "warnings"}",
                style = MaterialTheme.typography.bodyMedium
            )
            report.tableName?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun SchemaHeader(name: String, success: Boolean, errors: Int, warnings: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).testTag("validationSchemaResult_$name")
    ) {
        Icon(
            if (success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = if (success) "Passed" else "Failed",
            tint = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp).weight(1f))
        Text(
            listOfNotNull(
                errors.takeIf { it > 0 }?.let { "$it ${if (it == 1) "error" else "errors"}" },
                warnings.takeIf { it > 0 }?.let { "$it ${if (it == 1) "warning" else "warnings"}" }
            ).joinToString(", "),
            style = MaterialTheme.typography.labelMedium
        )
    }
    HorizontalDivider()
}

@Composable
private fun IssueRow(issue: ValidationIssue, tag: String) {
    val isWarning = issue.level == "WARNING" || issue.level == "INFO"
    val icon: ImageVector = if (isWarning) Icons.Outlined.WarningAmber else Icons.Outlined.ErrorOutline
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(tag)) {
        Icon(
            icon,
            contentDescription = if (isWarning) "Warning" else "Error",
            tint = if (isWarning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.padding(start = 8.dp)) {
            issue.location?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Text(issue.message, style = MaterialTheme.typography.bodyMedium)
            issue.value?.let {
                Text("Value: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            issue.suggestion?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
