package info.proteo.cupcakelims.metadata.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.South
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.window.core.layout.WindowWidthSizeClass
import info.proteo.cupcakelims.metadata.data.MetadataCellCoord
import info.proteo.cupcakelims.metadata.data.MetadataCellRange
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataEditorColumnRules
import info.proteo.cupcakelims.metadata.data.MetadataEditorEngine
import info.proteo.cupcakelims.metadata.data.MetadataEditorWideLayout
import info.proteo.cupcakelims.metadata.data.MetadataFillSeriesConfig
import info.proteo.cupcakelims.metadata.data.MetadataFindReplaceScope
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetEngine
import info.proteo.cupcakelims.metadata.data.StaffOnlyFilter
import info.proteo.cupcakelims.metadata.data.filterByStaffOnly
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext

private enum class PhoneEditorTab(val label: String) {
    GROUPS("Groups"),
    SAMPLE("Sample"),
    MAP("Map")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetadataTableEditorScreen(
    jobClientId: String,
    onBack: () -> Unit,
    viewModel: MetadataTableEditorViewModel = hiltViewModel<MetadataTableEditorViewModel, MetadataTableEditorViewModel.Factory>(
        key = "metadata_editor_$jobClientId",
        creationCallback = { factory -> factory.create(jobClientId) }
    ),
    findReplaceViewModel: FindReplaceViewModel = hiltViewModel()
) {
    val job by viewModel.job.collectAsState()
    val outboxSync by viewModel.outboxSyncStatus.collectAsState()
    val isWide = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass != WindowWidthSizeClass.COMPACT
    TutorialScreenEffect("metadataTableEditor:${jobClientId.lowercase()}")

    var phoneTab by remember { mutableStateOf(PhoneEditorTab.GROUPS) }
    var columnSearch by remember { mutableStateOf("") }
    var staffOnlyFilter by remember { mutableStateOf(StaffOnlyFilter.ALL) }
    var needsAttentionOnly by remember { mutableStateOf(false) }
    var selectedRange by remember { mutableStateOf<MetadataCellRange?>(null) }
    var isRangeSelectionMode by remember { mutableStateOf(false) }
    var showFillSeriesDialog by remember { mutableStateOf(false) }
    var fillSeriesInitialConfig by remember { mutableStateOf(MetadataFillSeriesConfig()) }
    var showPastePreviewDialog by remember { mutableStateOf(false) }
    var pasteInitialRawTsv by remember { mutableStateOf("") }
    var showTableFindReplaceDialog by remember { mutableStateOf(false) }
    var tableFindReplaceScope by remember { mutableStateOf(MetadataFindReplaceScope.CURRENT_COLUMN) }
    var expandedUniqueColumnIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var overviewZoomStep by remember { mutableIntStateOf(0) }
    var showSamplePoolsDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showValidationDialog by remember { mutableStateOf(false) }
    var showColumnOverrideDialog by remember { mutableStateOf(false) }
    var showReorderBySchemaDialog by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: "metadata.sdrf.tsv"
            viewModel.importSdrf(fileName) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        }
    }

    val currentJob = job
    val contextEditable = isEditableInContext(currentJob?.serverId)
    val tableEditable = viewModel.canEditMetadata && !viewModel.isTableLocked && contextEditable
    val canEditStaffOnly = currentJob?.canEditStaffOnlyColumns ?: false
    val columnSettingsAction: ((MetadataColumnDto) -> Unit)? = if (tableEditable) viewModel::openColumnSettings else null
    val canOpenColumnSettings: (MetadataColumnDto) -> Boolean = { column -> column.id > 0 && (canEditStaffOnly || !column.staffOnly) }

    val allSortedColumns = remember(viewModel.metadataColumns) {
        viewModel.metadataColumns.filter { !it.hidden }.sortedBy { it.columnPosition }
    }

    val canEditColumn: (MetadataColumnDto) -> Boolean = { col ->
        MetadataEditorEngine.canEditCell(
            tableCanEdit = viewModel.canEditMetadata,
            tableIsLocked = viewModel.isTableLocked,
            contextEditable = contextEditable,
            readonly = col.readonly,
            hidden = col.hidden,
            staffOnly = col.staffOnly,
            canEditStaffOnlyColumns = canEditStaffOnly
        )
    }

    val tableOntologyCache = viewModel.tableOntologyCache
    val tableOntologyLookup: ((String, List<String>) -> Boolean)? = remember(tableOntologyCache) {
        if (tableOntologyCache.isEmpty()) {
            null
        } else {
            { value: String, keys: List<String> -> viewModel.lookupCachedTableOntology(value, keys, tableOntologyCache) }
        }
    }

    val attentionCount = remember(
        allSortedColumns,
        viewModel.metadataTableSampleCount,
        viewModel.rulesByColumnId,
        outboxSync,
        tableOntologyLookup,
        tableEditable,
        canEditStaffOnly
    ) {
        allSortedColumns.count { col ->
            val rules = viewModel.rulesByColumnId[col.id] ?: MetadataEditorColumnRules.from(col)
            MetadataEditorEngine.buildGroups(
                column = col,
                sampleCount = viewModel.metadataTableSampleCount,
                canEdit = canEditColumn(col),
                pendingScope = outboxSync.pendingByColumnId[col.id],
                hasSyncConflict = col.id in outboxSync.conflictColumnIds,
                rules = rules,
                ontologyLookup = tableOntologyLookup
            ).needsAttention
        }
    }

    val filteredColumns = remember(
        allSortedColumns,
        staffOnlyFilter,
        columnSearch,
        needsAttentionOnly,
        viewModel.metadataTableSampleCount,
        viewModel.rulesByColumnId,
        outboxSync,
        tableOntologyLookup,
        tableEditable,
        canEditStaffOnly
    ) {
        val byStaff = filterByStaffOnly(allSortedColumns, staffOnlyFilter)
        val byQuery = if (columnSearch.isBlank()) {
            byStaff
        } else {
            byStaff.filter {
                (it.displayName ?: it.name).contains(columnSearch, ignoreCase = true) ||
                    it.name.contains(columnSearch, ignoreCase = true)
            }
        }
        if (!needsAttentionOnly) {
            byQuery
        } else {
            byQuery.filter { col ->
                val rules = viewModel.rulesByColumnId[col.id] ?: MetadataEditorColumnRules.from(col)
                MetadataEditorEngine.buildGroups(
                    column = col,
                    sampleCount = viewModel.metadataTableSampleCount,
                    canEdit = canEditColumn(col),
                    pendingScope = outboxSync.pendingByColumnId[col.id],
                    hasSyncConflict = col.id in outboxSync.conflictColumnIds,
                    rules = rules,
                    ontologyLookup = tableOntologyLookup
                ).needsAttention
            }
        }
    }

    val sampleLabels = remember(allSortedColumns, viewModel.metadataTableSampleCount) {
        MetadataEditorEngine.sampleLabels(allSortedColumns, viewModel.metadataTableSampleCount)
    }

    val editableColumns = remember(filteredColumns, viewModel.rulesByColumnId, tableEditable, canEditStaffOnly) {
        viewModel.toEditableColumns(filteredColumns, canEditColumn)
    }

    val visibleColumnIds = editableColumns.map { it.id }
    var lastVisibleColumnIds by remember { mutableStateOf(visibleColumnIds) }
    LaunchedEffect(visibleColumnIds) {
        selectedRange = MetadataSpreadsheetEngine.remapRange(selectedRange, lastVisibleColumnIds, visibleColumnIds)
        lastVisibleColumnIds = visibleColumnIds
    }

    val activeColumnKey = selectedRange?.focus?.let { editableColumns.getOrNull(it.columnIndex)?.id }
        ?: editableColumns.firstOrNull()?.id

    val pasteStartCoord = selectedRange?.let { range ->
        MetadataCellCoord(
            columnIndex = range.columnRange.first.coerceIn(0, (editableColumns.size - 1).coerceAtLeast(0)),
            sampleIndex = range.sampleRange.first.coerceIn(1, viewModel.metadataTableSampleCount.coerceAtLeast(1))
        )
    } ?: MetadataCellCoord(0, 1)

    val selectedRangeSummary = selectedRange?.takeIf { editableColumns.isNotEmpty() && viewModel.metadataTableSampleCount > 0 }?.let { range ->
        val startCol = editableColumns[range.columnRange.first.coerceIn(0, editableColumns.lastIndex)]
        val endCol = editableColumns[range.columnRange.last.coerceIn(0, editableColumns.lastIndex)]
        val colText = if (range.columnRange.first == range.columnRange.last) {
            startCol.title
        } else {
            "${startCol.title} to ${endCol.title}"
        }
        val sampleText = if (range.sampleRange.first == range.sampleRange.last) {
            "Sample ${range.sampleRange.first}"
        } else {
            "Samples ${range.sampleRange.first}-${range.sampleRange.last}"
        }
        "$colText · $sampleText"
    }

    fun copySelectionAsTsv() {
        val tsv = viewModel.exportSelectionTsv(editableColumns, selectedRange) ?: return
        clipboardManager.setText(AnnotatedString(tsv))
    }

    fun openPastePreview() {
        pasteInitialRawTsv = clipboardManager.getText()?.text.orEmpty()
        showPastePreviewDialog = true
    }

    fun performFillDown() {
        val range = selectedRange ?: return
        viewModel.performFillDown(editableColumns, range)
    }

    fun openFillSeries() {
        val range = selectedRange ?: return
        if (editableColumns.isEmpty() || viewModel.metadataTableSampleCount <= 0) return
        val startCol = editableColumns[range.columnRange.first.coerceIn(0, editableColumns.lastIndex)]
        val startSample = range.sampleRange.first.coerceIn(1, viewModel.metadataTableSampleCount)
        val seed = startCol.resolvedValues(viewModel.metadataTableSampleCount)[startSample].orEmpty()
        fillSeriesInitialConfig = MetadataFillSeriesConfig.inferred(seed)
        showFillSeriesDialog = true
    }

    fun performClearRange() {
        val range = selectedRange ?: return
        viewModel.performClearRange(editableColumns, range)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        currentJob?.metadataTableName?.takeIf { it.isNotBlank() } ?: "Metadata Table",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isWide && currentJob?.metadataTableId != null) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("metadataEditorLayoutPicker")
                        ) {
                            MetadataEditorWideLayout.entries.forEachIndexed { index, layout ->
                                SegmentedButton(
                                    selected = viewModel.wideLayout == layout,
                                    onClick = { viewModel.selectWideLayout(layout) },
                                    shape = SegmentedButtonDefaults.itemShape(index, MetadataEditorWideLayout.entries.size)
                                ) {
                                    Text(layout.label)
                                }
                            }
                        }
                    }
                    if (currentJob?.metadataTableId != null) {
                        if (!isWide) {
                            if (tableEditable) {
                                IconButton(
                                    onClick = { viewModel.undo(editableColumns) },
                                    enabled = viewModel.canUndo && !viewModel.isApplyingBulkEdit,
                                    modifier = Modifier.testTag("metadataUndoButton")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo")
                                }
                                IconButton(
                                    onClick = { viewModel.redo(editableColumns) },
                                    enabled = viewModel.canRedo && !viewModel.isApplyingBulkEdit,
                                    modifier = Modifier.testTag("metadataRedoButton")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo")
                                }
                            }
                            var toolsMenuOpen by remember { mutableStateOf(false) }
                            Box {
                                IconButton(
                                    onClick = { toolsMenuOpen = true },
                                    modifier = Modifier.testTag("phoneSpreadsheetToolsMenuButton")
                                ) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "Table tools")
                                }
                                DropdownMenu(expanded = toolsMenuOpen, onDismissRequest = { toolsMenuOpen = false }) {
                                    if (tableEditable) {
                                        DropdownMenuItem(
                                            text = { Text("Find & Replace") },
                                            leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) },
                                            onClick = {
                                                toolsMenuOpen = false
                                                tableFindReplaceScope = MetadataFindReplaceScope.WHOLE_TABLE
                                                showTableFindReplaceDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Paste TSV") },
                                            leadingIcon = { Icon(Icons.Outlined.ContentPaste, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; openPastePreview() }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Copy TSV") },
                                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                        onClick = { toolsMenuOpen = false; copySelectionAsTsv() }
                                    )
                                    if (tableEditable) {
                                        DropdownMenuItem(
                                            text = { Text("Advanced Autofill…") },
                                            leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; viewModel.openAdvancedAutofill() },
                                            modifier = Modifier.testTag("advancedAutofillMenuItem")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove Samples") },
                                            leadingIcon = { Icon(Icons.Outlined.PersonRemove, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; viewModel.openRemoveSamplesDialog() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Share Table") },
                                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; viewModel.openShareDialog() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Import SDRF File…") },
                                            enabled = !viewModel.isImporting,
                                            leadingIcon = { Icon(Icons.Outlined.Upload, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; showImportDialog = true },
                                            modifier = Modifier.testTag("importSdrfMenuItem")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Validate SDRF…") },
                                            leadingIcon = { Icon(Icons.Outlined.FactCheck, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; showValidationDialog = true },
                                            modifier = Modifier.testTag("validateSdrfMenuItem")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Override Columns from File…") },
                                            leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; showColumnOverrideDialog = true },
                                            modifier = Modifier.testTag("columnOverrideMenuItem")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Reorder by Schema…") },
                                            leadingIcon = { Icon(Icons.Outlined.Reorder, contentDescription = null) },
                                            onClick = { toolsMenuOpen = false; showReorderBySchemaDialog = true },
                                            modifier = Modifier.testTag("reorderBySchemaMenuItem")
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Export as Excel") },
                                        enabled = !viewModel.isExporting,
                                        leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                        onClick = { toolsMenuOpen = false; viewModel.exportAsExcel() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export as SDRF") },
                                        enabled = !viewModel.isExporting,
                                        leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                        onClick = { toolsMenuOpen = false; viewModel.exportAsSdrf() }
                                    )
                                    AnnotationToolMenuItem(viewModel.includeAnnotationTool, viewModel::updateIncludeAnnotationTool)
                                }
                            }
                        } else {
                            if (tableEditable) {
                                IconButton(
                                    onClick = viewModel::openAdvancedAutofill,
                                    modifier = Modifier.testTag("advancedAutofillButton")
                                ) {
                                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = "Advanced autofill")
                                }
                                IconButton(
                                    onClick = viewModel::openRemoveSamplesDialog,
                                    modifier = Modifier.testTag("removeSamplesButton")
                                ) {
                                    Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove samples")
                                }
                                IconButton(
                                    onClick = viewModel::openShareDialog,
                                    modifier = Modifier.testTag("shareMetadataTableButton")
                                ) {
                                    Icon(Icons.Outlined.Link, contentDescription = "Share table")
                                }
                                IconButton(
                                    onClick = { showImportDialog = true },
                                    enabled = !viewModel.isImporting,
                                    modifier = Modifier.testTag("importSdrfButton")
                                ) {
                                    Icon(Icons.Outlined.Upload, contentDescription = "Import")
                                }
                                IconButton(
                                    onClick = { showValidationDialog = true },
                                    modifier = Modifier.testTag("validateSdrfButton")
                                ) {
                                    Icon(Icons.Outlined.FactCheck, contentDescription = "Validate SDRF")
                                }
                                var wideToolsOpen by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(
                                        onClick = { wideToolsOpen = true },
                                        modifier = Modifier.testTag("wideTableToolsMenuButton")
                                    ) {
                                        Icon(Icons.Outlined.MoreVert, contentDescription = "More table tools")
                                    }
                                    DropdownMenu(expanded = wideToolsOpen, onDismissRequest = { wideToolsOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Override Columns from File…") },
                                            leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null) },
                                            onClick = { wideToolsOpen = false; showColumnOverrideDialog = true },
                                            modifier = Modifier.testTag("columnOverrideMenuItem")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Reorder by Schema…") },
                                            leadingIcon = { Icon(Icons.Outlined.Reorder, contentDescription = null) },
                                            onClick = { wideToolsOpen = false; showReorderBySchemaDialog = true },
                                            modifier = Modifier.testTag("reorderBySchemaMenuItem")
                                        )
                                    }
                                }
                            }
                            var exportMenuOpen by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { exportMenuOpen = true }, enabled = !viewModel.isExporting) {
                                    Icon(Icons.Outlined.Download, contentDescription = "Export")
                                }
                                DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Export as Excel") },
                                        enabled = !viewModel.isExporting,
                                        onClick = { exportMenuOpen = false; viewModel.exportAsExcel() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export as SDRF") },
                                        enabled = !viewModel.isExporting,
                                        onClick = { exportMenuOpen = false; viewModel.exportAsSdrf() }
                                    )
                                    AnnotationToolMenuItem(viewModel.includeAnnotationTool, viewModel::updateIncludeAnnotationTool)
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        val current = currentJob ?: return@Scaffold
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (current.serverId != null) {
                RestoredReadOnlyNotice(kind = "job", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            if (viewModel.isTableLocked) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().testTag("metadataTableLockedBanner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("This metadata table is locked and read-only.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (current.metadataTableId == null) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text("This job does not have a metadata table yet.", color = MaterialTheme.colorScheme.secondary)
                }
                return@Scaffold
            }

            viewModel.metadataErrorMessage?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (!isWide) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("metadataPhoneViewModePicker")
                ) {
                    PhoneEditorTab.entries.forEachIndexed { index, tab ->
                        SegmentedButton(
                            selected = phoneTab == tab,
                            onClick = { phoneTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(index, PhoneEditorTab.entries.size)
                        ) {
                            Text(tab.label)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = columnSearch,
                        onValueChange = { columnSearch = it },
                        placeholder = { Text("Search columns") },
                        singleLine = true,
                        trailingIcon = if (columnSearch.isNotEmpty()) {
                            {
                                IconButton(onClick = { columnSearch = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        } else null,
                        modifier = Modifier.weight(1f).testTag("metadataTableColumnFilterField")
                    )
                    FilterChip(
                        selected = needsAttentionOnly,
                        onClick = { needsAttentionOnly = !needsAttentionOnly },
                        label = {
                            Text(if (attentionCount > 0) "Attention ($attentionCount)" else "Attention")
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("needsAttentionFilterButton")
                    )
                }

                if (allSortedColumns.any { it.staffOnly }) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().testTag("staffOnlyFilterPicker")
                    ) {
                        StaffOnlyFilter.entries.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = staffOnlyFilter == option,
                                onClick = { staffOnlyFilter = option },
                                shape = SegmentedButtonDefaults.itemShape(index, StaffOnlyFilter.entries.size)
                            ) {
                                Text(
                                    when (option) {
                                        StaffOnlyFilter.ALL -> "All"
                                        StaffOnlyFilter.USER -> "User"
                                        StaffOnlyFilter.STAFF -> "Staff"
                                    }
                                )
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (tableEditable) {
                            Button(
                                onClick = viewModel::openAddFieldDialog,
                                modifier = Modifier.testTag("addMetadataColumnButton")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(" Add Metadata Field")
                            }
                        }
                        if (viewModel.wideLayout == MetadataEditorWideLayout.GRID) {
                            OutlinedButton(
                                onClick = { showSamplePoolsDialog = true },
                                modifier = Modifier.testTag("openSamplePoolsButton")
                            ) {
                                Text("Sample Pools (${viewModel.samplePools.size})")
                            }
                            FilterChip(
                                selected = isRangeSelectionMode,
                                onClick = { isRangeSelectionMode = !isRangeSelectionMode },
                                label = { Text("Select Range") },
                                leadingIcon = { Icon(Icons.Outlined.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("rangeSelectionModeButton")
                            )
                            if (tableEditable) {
                                OutlinedButton(
                                    onClick = { performFillDown() },
                                    enabled = selectedRange != null && !viewModel.isApplyingBulkEdit,
                                    modifier = Modifier.testTag("fillDownButton")
                                ) {
                                    Icon(Icons.Outlined.South, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Fill Down")
                                }
                                OutlinedButton(
                                    onClick = { openFillSeries() },
                                    enabled = selectedRange != null && !viewModel.isApplyingBulkEdit,
                                    modifier = Modifier.testTag("fillSeriesButton")
                                ) {
                                    Icon(Icons.Outlined.FormatListNumbered, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Fill Series")
                                }
                                OutlinedButton(
                                    onClick = { performClearRange() },
                                    enabled = selectedRange != null && !viewModel.isApplyingBulkEdit,
                                    modifier = Modifier.testTag("clearRangeButton")
                                ) {
                                    Icon(Icons.Outlined.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Clear")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { copySelectionAsTsv() },
                            enabled = filteredColumns.isNotEmpty() && viewModel.metadataTableSampleCount > 0,
                            modifier = Modifier.testTag("copyTsvButton")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Copy TSV")
                        }
                        if (tableEditable) {
                            OutlinedButton(
                                onClick = { openPastePreview() },
                                enabled = filteredColumns.isNotEmpty() && viewModel.metadataTableSampleCount > 0 && !viewModel.isApplyingBulkEdit,
                                modifier = Modifier.testTag("pasteTsvButton")
                            ) {
                                Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Paste TSV")
                            }
                            OutlinedButton(
                                onClick = {
                                    tableFindReplaceScope = if (viewModel.wideLayout == MetadataEditorWideLayout.GRID) {
                                        MetadataFindReplaceScope.CURRENT_COLUMN
                                    } else {
                                        MetadataFindReplaceScope.WHOLE_TABLE
                                    }
                                    showTableFindReplaceDialog = true
                                },
                                enabled = filteredColumns.isNotEmpty() && viewModel.metadataTableSampleCount > 0 && !viewModel.isApplyingBulkEdit,
                                modifier = Modifier.testTag("tableFindReplaceButton")
                            ) {
                                Icon(Icons.Outlined.FindReplace, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Find & Replace")
                            }
                            OutlinedButton(
                                onClick = { viewModel.undo(editableColumns) },
                                enabled = viewModel.canUndo && !viewModel.isApplyingBulkEdit,
                                modifier = Modifier.testTag("metadataUndoButton")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Undo")
                            }
                            OutlinedButton(
                                onClick = { viewModel.redo(editableColumns) },
                                enabled = viewModel.canRedo && !viewModel.isApplyingBulkEdit,
                                modifier = Modifier.testTag("metadataRedoButton")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Redo")
                            }
                        }
                        if (viewModel.isApplyingBulkEdit) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            val statusText = viewModel.spreadsheetStatusMessage ?: selectedRangeSummary
                            if (statusText != null) {
                                Text(
                                    statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("spreadsheetStatusLabel")
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider()

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                if (isWide) {
                    if (viewModel.wideLayout == MetadataEditorWideLayout.GRID) {
                        MetadataEditorGridView(
                            columns = filteredColumns,
                            sampleCount = viewModel.metadataTableSampleCount,
                            sampleLabels = sampleLabels,
                            rulesByColumnId = viewModel.rulesByColumnId,
                            pendingByColumnId = outboxSync.pendingByColumnId,
                            conflictColumnIds = outboxSync.conflictColumnIds,
                            ontologyLookup = tableOntologyLookup,
                            canEditColumn = canEditColumn,
                            selectedRange = selectedRange,
                            isRangeSelectionMode = isRangeSelectionMode,
                            onSelectRange = { selectedRange = it },
                            onSetRangeSelectionMode = { isRangeSelectionMode = it },
                            onEditCell = { col, sampleIdx -> viewModel.openEditFieldDialog(col, listOf(sampleIdx)) },
                            onFillDown = { performFillDown() },
                            onOpenFillSeries = { openFillSeries() },
                            onClearRange = { performClearRange() },
                            onCopyTsv = { copySelectionAsTsv() },
                            onOpenPastePreview = { openPastePreview() },
                            onOpenTableFindReplace = {
                                tableFindReplaceScope = MetadataFindReplaceScope.CURRENT_COLUMN
                                showTableFindReplaceDialog = true
                            },
                            onUndo = { viewModel.undo(editableColumns) },
                            onRedo = { viewModel.redo(editableColumns) },
                            onFindReplace = { findReplaceViewModel.open(it) },
                            onDeleteColumn = if (tableEditable) viewModel::deleteMetadataField else null,
                            onOpenColumnSettings = columnSettingsAction,
                            canOpenColumnSettings = canOpenColumnSettings
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetadataEditorGroupedView(
                                columns = filteredColumns,
                                sampleCount = viewModel.metadataTableSampleCount,
                                rulesByColumnId = viewModel.rulesByColumnId,
                                pendingByColumnId = outboxSync.pendingByColumnId,
                                conflictColumnIds = outboxSync.conflictColumnIds,
                                ontologyLookup = tableOntologyLookup,
                                needsAttentionOnly = needsAttentionOnly,
                                canEditColumn = canEditColumn,
                                expandedUniqueColumnIds = expandedUniqueColumnIds,
                                onToggleExpandUnique = { id ->
                                    expandedUniqueColumnIds = if (id in expandedUniqueColumnIds) {
                                        expandedUniqueColumnIds - id
                                    } else {
                                        expandedUniqueColumnIds + id
                                    }
                                },
                                onEditGroup = { col, indices -> viewModel.openEditFieldDialog(col, indices) },
                                onFindReplace = { findReplaceViewModel.open(it) },
                                onDeleteColumn = if (tableEditable) viewModel::deleteMetadataField else null,
                                onOpenColumnSettings = columnSettingsAction,
                                canOpenColumnSettings = canOpenColumnSettings
                            )
                            HorizontalDivider()
                            SamplePoolsSection(
                                sampleCount = viewModel.metadataTableSampleCount,
                                pools = viewModel.samplePools,
                                canEdit = tableEditable,
                                isLoading = viewModel.isLoadingSamplePools,
                                errorMessage = viewModel.samplePoolsErrorMessage,
                                onAddPool = viewModel::openAddPoolDialog,
                                onEditPool = viewModel::openEditPoolDialog,
                                onDeletePool = viewModel::deletePool
                            )
                        }
                    }
                } else {
                    when (phoneTab) {
                        PhoneEditorTab.GROUPS -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MetadataEditorGroupedView(
                                    columns = filteredColumns,
                                    sampleCount = viewModel.metadataTableSampleCount,
                                    rulesByColumnId = viewModel.rulesByColumnId,
                                    pendingByColumnId = outboxSync.pendingByColumnId,
                                    conflictColumnIds = outboxSync.conflictColumnIds,
                                    ontologyLookup = tableOntologyLookup,
                                    needsAttentionOnly = needsAttentionOnly,
                                    canEditColumn = canEditColumn,
                                    expandedUniqueColumnIds = expandedUniqueColumnIds,
                                    onToggleExpandUnique = { id ->
                                        expandedUniqueColumnIds = if (id in expandedUniqueColumnIds) {
                                            expandedUniqueColumnIds - id
                                        } else {
                                            expandedUniqueColumnIds + id
                                        }
                                    },
                                    onEditGroup = { col, indices -> viewModel.openEditFieldDialog(col, indices) },
                                    onFindReplace = { findReplaceViewModel.open(it) },
                                    onDeleteColumn = if (tableEditable) viewModel::deleteMetadataField else null,
                                    onOpenColumnSettings = columnSettingsAction,
                                    canOpenColumnSettings = canOpenColumnSettings
                                )
                                if (tableEditable) {
                                    Button(
                                        onClick = viewModel::openAddFieldDialog,
                                        modifier = Modifier.fillMaxWidth().testTag("addMetadataColumnButton")
                                    ) {
                                        Text("Add Metadata Field")
                                    }
                                }
                                HorizontalDivider()
                                SamplePoolsSection(
                                    sampleCount = viewModel.metadataTableSampleCount,
                                    pools = viewModel.samplePools,
                                    canEdit = tableEditable,
                                    isLoading = viewModel.isLoadingSamplePools,
                                    errorMessage = viewModel.samplePoolsErrorMessage,
                                    onAddPool = viewModel::openAddPoolDialog,
                                    onEditPool = viewModel::openEditPoolDialog,
                                    onDeletePool = viewModel::deletePool
                                )
                            }
                        }
                        PhoneEditorTab.SAMPLE -> {
                            MetadataEditorSampleCardView(
                                columns = filteredColumns,
                                sampleCount = viewModel.metadataTableSampleCount,
                                sampleLabels = sampleLabels,
                                rulesByColumnId = viewModel.rulesByColumnId,
                                pendingByColumnId = outboxSync.pendingByColumnId,
                                conflictColumnIds = outboxSync.conflictColumnIds,
                                ontologyLookup = tableOntologyLookup,
                                needsAttentionOnly = needsAttentionOnly,
                                canEditColumn = canEditColumn,
                                onEditCell = { col, sampleIdx -> viewModel.openEditFieldDialog(col, listOf(sampleIdx)) }
                            )
                        }
                        PhoneEditorTab.MAP -> {
                            MetadataEditorOverviewMapView(
                                columns = filteredColumns,
                                sampleCount = viewModel.metadataTableSampleCount,
                                rulesByColumnId = viewModel.rulesByColumnId,
                                pendingByColumnId = outboxSync.pendingByColumnId,
                                conflictColumnIds = outboxSync.conflictColumnIds,
                                ontologyLookup = tableOntologyLookup,
                                canEditColumn = canEditColumn,
                                zoomStep = overviewZoomStep,
                                onZoomStepChange = { overviewZoomStep = it },
                                onSelectColumn = { col ->
                                    columnSearch = col.displayName ?: col.name
                                    phoneTab = PhoneEditorTab.GROUPS
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    viewModel.columnSettingsDraft?.let { draft ->
        MetadataColumnSettingsDialog(
            draft = draft,
            isSaving = viewModel.isSavingColumnSettings,
            errorMessage = viewModel.columnSettingsError,
            onChange = viewModel::updateColumnSettings,
            onSave = viewModel::saveColumnSettings,
            onDismiss = viewModel::dismissColumnSettings
        )
    }
    viewModel.advancedAutofillDraft?.let { draft ->
        AdvancedAutofillDialog(
            draft = draft,
            columns = viewModel.metadataColumns.filter { !it.hidden && !it.readonly && (canEditStaffOnly || !it.staffOnly) }.sortedBy { it.columnPosition },
            sampleCount = viewModel.metadataTableSampleCount,
            isRunning = viewModel.isRunningAdvancedAutofill,
            errorMessage = viewModel.advancedAutofillError,
            onChange = viewModel::updateAdvancedAutofill,
            onApply = viewModel::runAdvancedAutofill,
            onDismiss = viewModel::dismissAdvancedAutofill
        )
    }
    viewModel.advancedAutofillResult?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAdvancedAutofillResult,
            title = { Text("Autofill Complete") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissAdvancedAutofillResult) { Text("OK") } }
        )
    }

    if (showFillSeriesDialog) {
        MetadataFillSeriesDialog(
            rangeDescription = selectedRangeSummary ?: "Selected cells",
            initialConfig = fillSeriesInitialConfig,
            onDismiss = { showFillSeriesDialog = false },
            onApply = { config ->
                showFillSeriesDialog = false
                val range = selectedRange ?: return@MetadataFillSeriesDialog
                viewModel.performFillSeries(editableColumns, range, config)
            },
            firstSampleIndex = selectedRange?.sampleRange?.first ?: 1
        )
    }

    if (showPastePreviewDialog) {
        MetadataTsvPastePreviewDialog(
            initialRawTsv = pasteInitialRawTsv,
            columns = editableColumns,
            sampleCount = viewModel.metadataTableSampleCount,
            startCoord = pasteStartCoord,
            ontologyLookup = if (viewModel.pasteOntologyCache.isEmpty()) null else viewModel::lookupCachedPasteOntology,
            onRefreshOntologyCache = { raw ->
                viewModel.refreshPasteOntologyCache(raw, editableColumns, pasteStartCoord)
            },
            onDismiss = { showPastePreviewDialog = false },
            onApply = { patches ->
                showPastePreviewDialog = false
                viewModel.applySpreadsheetPatches(editableColumns, patches, label = "Paste TSV", recordUndo = true)
            }
        )
    }

    if (showTableFindReplaceDialog) {
        MetadataTableFindReplaceDialog(
            columns = editableColumns,
            sampleCount = viewModel.metadataTableSampleCount,
            currentColumnKey = activeColumnKey,
            initialScope = tableFindReplaceScope,
            onDismiss = { showTableFindReplaceDialog = false },
            onApply = { patches ->
                showTableFindReplaceDialog = false
                viewModel.applySpreadsheetPatches(editableColumns, patches, label = "Find & Replace", recordUndo = true)
            }
        )
    }

    if (showSamplePoolsDialog) {
        AlertDialog(
            onDismissRequest = { showSamplePoolsDialog = false },
            title = { Text("Sample Pools") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    SamplePoolsSection(
                        sampleCount = viewModel.metadataTableSampleCount,
                        pools = viewModel.samplePools,
                        canEdit = tableEditable,
                        isLoading = viewModel.isLoadingSamplePools,
                        errorMessage = viewModel.samplePoolsErrorMessage,
                        onAddPool = viewModel::openAddPoolDialog,
                        onEditPool = viewModel::openEditPoolDialog,
                        onDeletePool = viewModel::deletePool
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSamplePoolsDialog = false }) { Text("Done") }
            }
        )
    }

    val findReplaceResult = findReplaceViewModel.resultMessage
    val findReplaceTarget = findReplaceViewModel.targetColumn
    if (findReplaceResult != null) {
        ReplaceCompleteDialog(
            message = findReplaceResult,
            onDismiss = findReplaceViewModel::dismissResult
        )
    } else if (findReplaceTarget != null) {
        FindReplaceDialog(
            columnLabel = findReplaceTarget.displayName ?: findReplaceTarget.name,
            oldValue = findReplaceViewModel.oldValue,
            newValue = findReplaceViewModel.newValue,
            updatePools = findReplaceViewModel.updatePools,
            canApply = findReplaceViewModel.canApply,
            isApplying = findReplaceViewModel.isApplying,
            errorMessage = findReplaceViewModel.errorMessage,
            onOldValueChange = findReplaceViewModel::onOldValueChange,
            onNewValueChange = findReplaceViewModel::onNewValueChange,
            onUpdatePoolsChange = findReplaceViewModel::onUpdatePoolsChange,
            onDismiss = findReplaceViewModel::dismiss,
            onApply = { findReplaceViewModel.apply(viewModel::refreshMetadata) }
        )
    }

    if (showColumnOverrideDialog) {
        job?.metadataTableId?.let { tableId ->
            ColumnOverrideDialog(
                tableId = tableId,
                onApplied = viewModel::refreshMetadata,
                onDismiss = { showColumnOverrideDialog = false }
            )
        }
    }

    if (showReorderBySchemaDialog) {
        job?.metadataTableId?.let { tableId ->
            ReorderBySchemaDialog(
                target = ReorderTarget.Table(tableId),
                onReordered = viewModel::refreshMetadata,
                onDismiss = { showReorderBySchemaDialog = false }
            )
        }
    }

    if (showValidationDialog) {
        job?.metadataTableId?.let { tableId ->
            TableValidationDialog(tableId = tableId, taskId = null, onDismiss = { showValidationDialog = false })
        }
    }

    if (showImportDialog) {
        ImportSdrfDialog(
            replaceExisting = viewModel.replaceExistingOnImport,
            onReplaceExistingChange = viewModel::updateReplaceExistingOnImport,
            canImportStaffColumns = canEditStaffOnly,
            scope = viewModel.importScope,
            onScopeChange = viewModel::updateImportScope,
            onChooseFile = {
                showImportDialog = false
                importLauncher.launch(arrayOf("text/tab-separated-values", "text/plain", "text/*", "application/octet-stream"))
            },
            onDismiss = { showImportDialog = false }
        )
    }

    viewModel.importMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportMessage,
            title = { Text("Import") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissImportMessage) { Text("OK") }
            }
        )
    }

    viewModel.exportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExportMessage,
            title = { Text("Export") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissExportMessage) { Text("OK") }
            }
        )
    }

    if (viewModel.showRemoveSamplesDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveSamplesDialog,
            title = { Text("Remove Samples") },
            text = {
                Column {
                    Text(
                        "Enter sample numbers or ranges to remove, e.g. 1-3, 5.",
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = viewModel.removeSamplesText,
                        onValueChange = viewModel::onRemoveSamplesTextChange,
                        label = { Text("Sample Indices") },
                        modifier = Modifier.fillMaxWidth().testTag("removeSamplesIndicesField")
                    )
                    viewModel.removeSamplesErrorMessage?.let { message ->
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::removeSamples,
                    enabled = !viewModel.isRemovingSamples
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRemoveSamplesDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.removeSamplesResultMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRemoveSamplesResult,
            title = { Text("Samples Removed") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissRemoveSamplesResult) { Text("OK") }
            }
        )
    }

    if (viewModel.showAddFieldDialog) {
        AddMetadataFieldDialog(
            name = viewModel.newFieldName,
            onNameChange = viewModel::onNewFieldNameChange,
            type = viewModel.newFieldType,
            onTypeChange = viewModel::onNewFieldTypeChange,
            value = viewModel.newFieldValue,
            onValueChange = viewModel::onNewFieldValueChange,
            isSaving = viewModel.isSavingField,
            errorMessage = viewModel.fieldDialogErrorMessage,
            onSave = viewModel::saveNewField,
            onDismiss = viewModel::dismissAddFieldDialog,
            mode = viewModel.addFieldMode,
            onModeChange = viewModel::onAddFieldModeChange,
            columnTemplates = viewModel.columnTemplates,
            isLoadingColumnTemplates = viewModel.isLoadingColumnTemplates,
            columnTemplateSearch = viewModel.columnTemplateSearch,
            onColumnTemplateSearchChange = viewModel::onColumnTemplateSearchChange,
            selectedColumnTemplateId = viewModel.selectedColumnTemplateId,
            onSelectColumnTemplate = viewModel::selectColumnTemplate,
            groupedColumnTemplates = viewModel.groupedColumnTemplates,
            isOfflineTemplateResults = viewModel.isOfflineTemplateResults,
            onSelectColumnTemplateGroup = viewModel::selectColumnTemplateGroup,
            valueSuggestions = viewModel.newFieldSuggestions,
            isLoadingValueSuggestions = viewModel.isLoadingNewFieldSuggestions,
            onSelectValueSuggestion = viewModel::selectNewFieldSuggestion
        )
    }

    viewModel.schemaPickerGroup?.let { group ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSchemaPicker,
            title = { Text("Choose a schema") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        group.columnName,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    viewModel.schemaPickerSchemas.forEach { schema ->
                        ListItem(
                            headlineContent = { Text(schema) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.chooseSchemaForGroup(schema) }
                                .testTag("addColumnSchemaOption_$schema")
                        )
                        HorizontalDivider()
                    }
                    if (viewModel.schemaPickerSchemas.size < group.schemas.size) {
                        TextButton(
                            onClick = viewModel::showAllSchemas,
                            modifier = Modifier.testTag("addColumnAnotherSchemaButton")
                        ) { Text("Another schema") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissSchemaPicker) { Text("Cancel") }
            }
        )
    }

    viewModel.editingColumn?.let { column ->
        EditMetadataValueDialog(
            column = column,
            value = viewModel.editFieldValue,
            onValueChange = viewModel::onEditFieldValueChange,
            isSaving = viewModel.isSavingField,
            errorMessage = viewModel.fieldDialogErrorMessage,
            onSave = viewModel::saveEditedFieldValue,
            onDismiss = viewModel::dismissEditFieldDialog,
            suggestions = viewModel.editFieldSuggestions,
            isLoadingSuggestions = viewModel.isLoadingEditFieldSuggestions,
            showMatchTypePicker = viewModel.editFieldHasOntology,
            matchType = viewModel.editFieldMatchType,
            onMatchTypeChange = viewModel::onEditFieldMatchTypeChange,
            projectSessionValues = viewModel.editFieldProjectHistory.sessionAnnotationValues,
            projectHistoryValues = viewModel.editFieldProjectHistory.values.filterNot {
                it in viewModel.editFieldProjectHistory.sessionAnnotationValues
            },
            editingRangeLabel = viewModel.editingRangeLabel,
            validationWarning = viewModel.editingValidationWarning,
            allowedValues = viewModel.editingAllowedValues,
            onSelectSuggestion = viewModel::selectEditFieldSuggestion
        )
    }

    if (viewModel.showPoolDialog) {
        AddOrEditSamplePoolDialog(
            sampleCount = viewModel.metadataTableSampleCount,
            isEditing = viewModel.editingPool != null,
            poolName = viewModel.poolName,
            onPoolNameChange = viewModel::onPoolNameChange,
            poolDescription = viewModel.poolDescription,
            onPoolDescriptionChange = viewModel::onPoolDescriptionChange,
            isReference = viewModel.poolIsReference,
            onIsReferenceChange = viewModel::onPoolIsReferenceChange,
            pooledOnlySamplesText = viewModel.pooledOnlySamplesText,
            onPooledOnlySamplesTextChange = viewModel::onPooledOnlySamplesTextChange,
            pooledAndIndependentSamplesText = viewModel.pooledAndIndependentSamplesText,
            onPooledAndIndependentSamplesTextChange = viewModel::onPooledAndIndependentSamplesTextChange,
            isSaving = viewModel.isSavingPool,
            canSave = viewModel.canSavePool,
            errorMessage = viewModel.poolDialogErrorMessage,
            onSave = viewModel::savePool,
            onDismiss = viewModel::dismissPoolDialog
        )
    }

    if (viewModel.isShowingShareDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissShareDialog,
            title = { Text("Share Table") },
            text = {
                Column {
                    when {
                        viewModel.isLoadingShareToken -> CircularProgressIndicator()
                        viewModel.shareToken != null -> {
                            Text(
                                viewModel.shareLink ?: viewModel.shareToken.orEmpty(),
                                modifier = Modifier
                                    .clickable(onClickLabel = "Copy share link") {
                                        clipboardManager.setText(AnnotatedString(viewModel.shareLink ?: viewModel.shareToken.orEmpty()))
                                    }
                                    .testTag("copyShareLinkButton")
                            )
                            Text(
                                "Anyone with this link can view this table without signing in. They can't edit it. Tap the link to copy it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        else -> Text("Generate a read-only link anyone can open to view this table, without needing an account.")
                    }
                    viewModel.shareTokenErrorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                if (viewModel.shareToken != null) {
                    TextButton(
                        onClick = viewModel::revokeShareToken,
                        enabled = !viewModel.isRevokingShareToken
                    ) { Text("Revoke Link", color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(
                        onClick = viewModel::generateShareToken,
                        enabled = !viewModel.isGeneratingShareToken && !viewModel.isLoadingShareToken
                    ) { Text("Generate Link") }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissShareDialog) { Text("Done") }
            }
        )
    }
}
