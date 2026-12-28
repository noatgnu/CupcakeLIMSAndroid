package info.proteo.cupcakelims.metadata.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachmentState
import info.proteo.cupcakelims.metadata.data.LocalSdrfBundledTemplate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalSdrfBrowserScreen(
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
    viewModel: LocalSdrfBrowserViewModel = hiltViewModel()
) {
    val documents by viewModel.documents.collectAsState()
    val context = LocalContext.current

    var showTemplateDialog by remember { mutableStateOf(false) }
    var showBlankDialog by remember { mutableStateOf(false) }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val imported = viewModel.importFromUri(uri)
            if (imported != null) {
                onOpenDocument(imported.id)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.reload()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SDRF Metadata Editor") },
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
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showTemplateDialog = true },
                    modifier = Modifier.weight(1f).testTag("newLocalSdrfFromTemplateButton")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text("From Template", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    onClick = { showBlankDialog = true },
                    modifier = Modifier.weight(1f).testTag("newBlankLocalSdrfButton")
                ) {
                    Icon(Icons.Outlined.TableChart, contentDescription = null)
                    Text("New Blank", modifier = Modifier.padding(start = 6.dp))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        openDocumentLauncher.launch(
                            arrayOf("text/tab-separated-values", "text/plain", "text/*", "*/*")
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("openLocalSdrfFileButton")
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                    Text("Open SDRF File", modifier = Modifier.padding(start = 6.dp))
                }
            }

            HorizontalDivider()

            if (documents.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "No Local SDRF Files Yet",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    Text(
                        "Create a table from a bundled sdrf-pipelines template or open an existing .sdrf.tsv file offline without signing in.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(documents, key = { it.id }) { doc ->
                        val statusColor = when (doc.attachmentState) {
                            is LocalSdrfAttachmentState.WaitingToAttach -> Color(0xFFEF6C00)
                            is LocalSdrfAttachmentState.Attached -> Color(0xFF2E7D32)
                            is LocalSdrfAttachmentState.Detached -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        ListItem(
                            headlineContent = { Text(doc.name) },
                            supportingContent = {
                                Column {
                                    val meta = buildList {
                                        add("${doc.sampleCount} sample${if (doc.sampleCount == 1) "" else "s"}")
                                        add("${doc.columns.count()} columns")
                                        doc.templateName?.let { add(it) }
                                    }.joinToString(" · ")
                                    Text(meta, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        doc.attachmentState.shortStatusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        modifier = Modifier.testTag("localSdrfStatus_${doc.name}")
                                    )
                                }
                            },
                            leadingContent = {
                                Icon(Icons.Outlined.TableChart, contentDescription = null)
                            },
                            trailingContent = {
                                IconButton(onClick = { viewModel.delete(doc.id) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("localSdrfDocRow_${doc.name}")
                                .clickable { onOpenDocument(doc.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (showTemplateDialog) {
        NewLocalSdrfTemplateDialog(
            templates = viewModel.bundledTemplates,
            onDismiss = { showTemplateDialog = false },
            onCreate = { template, name, sampleCount ->
                showTemplateDialog = false
                val created = viewModel.createFromTemplate(template, name, sampleCount)
                if (created != null) {
                    onOpenDocument(created.id)
                }
            }
        )
    }

    if (showBlankDialog) {
        var blankName by remember { mutableStateOf("Untitled SDRF") }
        var sampleCountText by remember { mutableStateOf("6") }
        AlertDialog(
            onDismissRequest = { showBlankDialog = false },
            title = { Text("New Blank SDRF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = blankName,
                        onValueChange = { blankName = it },
                        label = { Text("Document name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("blankSdrfNameField")
                    )
                    OutlinedTextField(
                        value = sampleCountText,
                        onValueChange = { sampleCountText = it.filter(Char::isDigit) },
                        label = { Text("Samples") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("blankSdrfSamplesField")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBlankDialog = false
                        val samples = (sampleCountText.toIntOrNull() ?: 6).coerceIn(1, 500)
                        val created = viewModel.createBlank(blankName, samples)
                        if (created != null) {
                            onOpenDocument(created.id)
                        }
                    },
                    enabled = blankName.isNotBlank(),
                    modifier = Modifier.testTag("confirmCreateBlankSdrfButton")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlankDialog = false }) { Text("Cancel") }
            }
        )
    }

    viewModel.errorMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("SDRF Error") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) { Text("OK") }
            }
        )
    }
}

@Composable
private fun NewLocalSdrfTemplateDialog(
    templates: List<LocalSdrfBundledTemplate>,
    onDismiss: () -> Unit,
    onCreate: (LocalSdrfBundledTemplate, String, Int) -> Unit
) {
    var docName by remember { mutableStateOf("New SDRF Table") }
    var sampleCountText by remember { mutableStateOf("6") }
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf(templates.firstOrNull()?.id) }

    val filtered = remember(templates, search) {
        val q = search.trim()
        if (q.isEmpty()) templates
        else templates.filter {
            it.name.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true)
        }
    }
    val selectedTemplate = templates.firstOrNull { it.id == selectedId } ?: filtered.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New from SDRF Template") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = docName,
                    onValueChange = { docName = it },
                    label = { Text("Document name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("templateSdrfNameField")
                )
                OutlinedTextField(
                    value = sampleCountText,
                    onValueChange = { sampleCountText = it.filter(Char::isDigit) },
                    label = { Text("Samples") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("templateSdrfSamplesField")
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search sdrf-pipelines templates (${filtered.size})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("templateSdrfSearchField")
                )
                filtered.forEach { template ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedId = template.id }
                            .padding(vertical = 4.dp)
                            .testTag("bundledSdrfTemplate_${template.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedTemplate?.id == template.id,
                            onClick = { selectedId = template.id }
                        )
                        Column(modifier = Modifier.padding(start = 6.dp)) {
                            Text(template.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${template.columns.size} columns · ${template.columns.count { it.mandatory }} required",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val tpl = selectedTemplate ?: return@TextButton
                    val samples = (sampleCountText.toIntOrNull() ?: 6).coerceIn(1, 500)
                    onCreate(tpl, docName.trim().ifEmpty { tpl.name }, samples)
                },
                enabled = selectedTemplate != null && docName.isNotBlank(),
                modifier = Modifier.testTag("confirmCreateTemplateSdrfButton")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
