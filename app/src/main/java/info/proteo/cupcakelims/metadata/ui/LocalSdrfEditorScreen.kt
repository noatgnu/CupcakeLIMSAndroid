package info.proteo.cupcakelims.metadata.ui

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
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.South
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.window.core.layout.WindowWidthSizeClass
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import info.proteo.cupcakelims.metadata.data.LocalSdrfColumn
import info.proteo.cupcakelims.metadata.data.MetadataCellCoord
import info.proteo.cupcakelims.metadata.data.MetadataCellRange
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataEditorEngine
import info.proteo.cupcakelims.metadata.data.MetadataEditorWideLayout
import info.proteo.cupcakelims.metadata.data.MetadataFillSeriesConfig
import info.proteo.cupcakelims.metadata.data.MetadataFindReplaceScope
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetEngine
import info.proteo.cupcakelims.ontology.data.OntologyTerm

private enum class LocalPhoneTab(val label: String) {
    GROUPS("Groups"),
    SAMPLE("Sample"),
    MAP("Map")
}

private data class LocalCellEditRequest(
    val column: LocalSdrfColumn,
    val sampleIndices: List<Int>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalSdrfEditorScreen(
    documentId: String,
    isPendingJobTable: Boolean = false,
    onBack: () -> Unit,
    viewModel: LocalSdrfEditorViewModel = hiltViewModel<LocalSdrfEditorViewModel, LocalSdrfEditorViewModel.Factory>(
        key = "local_sdrf_editor_${documentId}_$isPendingJobTable",
        creationCallback = { factory -> factory.create(documentId, isPendingJobTable) }
    )
) {
    val doc by viewModel.document.collectAsState()
    val externalWriteFailed by viewModel.externalWriteFailed.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    val cachedJobs by viewModel.cachedJobs.collectAsState()
    val wideLayout by viewModel.wideLayout.collectAsState()
    val isWide = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass != WindowWidthSizeClass.COMPACT
    val clipboardManager = LocalClipboardManager.current

    var phoneTab by remember { mutableStateOf(LocalPhoneTab.GROUPS) }
    var columnFilter by remember { mutableStateOf("") }
    var needsAttentionOnly by remember { mutableStateOf(false) }
    var selectedRange by remember { mutableStateOf<MetadataCellRange?>(null) }
    var isRangeSelectionMode by remember { mutableStateOf(false) }
    var expandedUniqueIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var overviewZoomStep by remember { mutableIntStateOf(0) }
    var editingRequest by remember { mutableStateOf<LocalCellEditRequest?>(null) }
    var showAddColumnDialog by remember { mutableStateOf(false) }
    var showAttachDialog by remember { mutableStateOf(false) }
    var showSignInRequiredDialog by remember { mutableStateOf(false) }
    var showFillSeriesDialog by remember { mutableStateOf(false) }
    var fillSeriesInitialConfig by remember { mutableStateOf(MetadataFillSeriesConfig()) }
    var showPastePreviewDialog by remember { mutableStateOf(false) }
    var pasteInitialRawTsv by remember { mutableStateOf("") }
    var showFindReplaceDialog by remember { mutableStateOf(false) }
    var findReplaceScope by remember { mutableStateOf(MetadataFindReplaceScope.WHOLE_TABLE) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/tab-separated-values")
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(uri)
        }
    }

    LaunchedEffect(doc?.id, doc?.localVersion) {
        doc?.let { viewModel.refreshTableOntologyCache(it) }
    }

    val currentDoc = doc
    if (currentDoc == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("SDRF Document") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("This local SDRF document could not be opened.")
            }
        }
        return
    }

    val orderedCols = remember(currentDoc.columns) {
        currentDoc.columns.sortedBy { it.columnPosition }
    }
    val colPairs = remember(orderedCols) {
        orderedCols.mapIndexed { idx, col ->
            val syntheticId = (idx + 1).toLong()
            Triple(col, col.asDtoColumn(syntheticId), syntheticId)
        }
    }
    val rulesById = remember(colPairs) {
        colPairs.associate { (_, _, id) -> id to colPairs.first { it.third == id }.first.rules }
    }
    val tableOntologyCache = viewModel.tableOntologyCache
    val tableOntologyLookup: ((String, List<String>) -> Boolean)? = remember(tableOntologyCache) {
        if (tableOntologyCache.isEmpty()) null
        else { v, keys -> viewModel.lookupCachedOntology(v, keys, tableOntologyCache) }
    }
    val canEditDto: (MetadataColumnDto) -> Boolean = { col -> !col.readonly && !col.hidden }

    val attentionIds = remember(colPairs, currentDoc.sampleCount, rulesById, tableOntologyLookup) {
        colPairs.filter { (_, dto, id) ->
            MetadataEditorEngine.buildGroups(
                column = dto,
                sampleCount = currentDoc.sampleCount,
                canEdit = canEditDto(dto),
                pendingScope = null,
                hasSyncConflict = false,
                rules = rulesById[id] ?: dto.let { info.proteo.cupcakelims.metadata.data.MetadataEditorColumnRules.from(it) },
                ontologyLookup = tableOntologyLookup
            ).needsAttention
        }.map { it.third }.toSet()
    }

    val visiblePairs = remember(colPairs, columnFilter, needsAttentionOnly, attentionIds) {
        val q = columnFilter.trim()
        colPairs.filter { (local, _, id) ->
            if (needsAttentionOnly && id !in attentionIds) return@filter false
            if (q.isEmpty()) true
            else (local.displayName ?: local.name).contains(q, ignoreCase = true) || local.name.contains(q, ignoreCase = true)
        }
    }
    val visibleDtos = remember(visiblePairs) { visiblePairs.map { it.second } }
    val visibleEditableCols = remember(visiblePairs) { visiblePairs.map { it.first.asEditableColumn() } }
    val visibleColIds = remember(visiblePairs) { visiblePairs.map { it.first.id } }

    var lastVisibleIds by remember { mutableStateOf(visibleColIds) }
    LaunchedEffect(visibleColIds) {
        selectedRange = MetadataSpreadsheetEngine.remapRange(selectedRange, lastVisibleIds, visibleColIds)
        lastVisibleIds = visibleColIds
    }

    val sampleLabels = remember(colPairs, currentDoc.sampleCount) {
        MetadataEditorEngine.sampleLabels(colPairs.map { it.second }, currentDoc.sampleCount)
    }

    val activeColKey = selectedRange?.focus?.let { visibleEditableCols.getOrNull(it.columnIndex)?.id }
        ?: visibleEditableCols.firstOrNull()?.id

    val pasteStartCoord = selectedRange?.let { range ->
        MetadataCellCoord(
            columnIndex = range.columnRange.first.coerceIn(0, (visibleEditableCols.size - 1).coerceAtLeast(0)),
            sampleIndex = range.sampleRange.first.coerceIn(1, currentDoc.sampleCount.coerceAtLeast(1))
        )
    } ?: MetadataCellCoord(0, 1)

    fun localForDto(dto: MetadataColumnDto): LocalSdrfColumn? =
        colPairs.firstOrNull { it.third == dto.id }?.first

    fun copySelection() {
        val tsv = viewModel.exportSelectionTsv(selectedRange, visibleColIds) ?: return
        clipboardManager.setText(AnnotatedString(tsv))
    }

    fun openPaste() {
        pasteInitialRawTsv = clipboardManager.getText()?.text.orEmpty()
        showPastePreviewDialog = true
    }

    fun openFillSeries() {
        val range = selectedRange ?: return
        if (visibleEditableCols.isEmpty() || currentDoc.sampleCount <= 0) return
        val startCol = visibleEditableCols[range.columnRange.first.coerceIn(0, visibleEditableCols.lastIndex)]
        val startSample = range.sampleRange.first.coerceIn(1, currentDoc.sampleCount)
        val seed = startCol.resolvedValues(currentDoc.sampleCount)[startSample].orEmpty()
        fillSeriesInitialConfig = MetadataFillSeriesConfig.inferred(seed)
        showFillSeriesDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(currentDoc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!isPendingJobTable) {
                        IconButton(
                            onClick = {
                                if (isSignedIn) showAttachDialog = true
                                else showSignInRequiredDialog = true
                            },
                            modifier = Modifier.testTag("attachSdrfToJobButton")
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = "Attach to Job")
                        }
                    }
                    var exportMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { exportMenuOpen = true },
                            modifier = Modifier.testTag("localSdrfExportMenu")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = "Export")
                        }
                        DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Export TSV") },
                                onClick = {
                                    exportMenuOpen = false
                                    exportLauncher.launch(currentDoc.suggestedFileName)
                                },
                                modifier = Modifier.testTag("exportLocalSdrfButton")
                            )
                            AnnotationToolMenuItem(viewModel.includeAnnotationTool, viewModel::updateIncludeAnnotationTool)
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (externalWriteFailed) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Changes aren't in ${currentDoc.externalDisplayName ?: "the original file"}. Export to save them there.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("localSdrfExternalWriteFailedBanner")
                    )
                }
            }
            currentDoc.attachmentState.badgeText?.let { badge ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (currentDoc.attachmentState.isWaitingToAttach) Icons.Outlined.Schedule else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (currentDoc.attachmentState.isWaitingToAttach) Color(0xFFEF6C00) else Color(0xFF2E7D32),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            badge,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f).testTag("localSdrfAttachmentStatusBanner")
                        )
                        currentDoc.templateName?.let { tpl ->
                            Text(tpl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.testTag("metadataTableViewModePicker")) {
                        MetadataEditorWideLayout.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = wideLayout == mode,
                                onClick = { viewModel.setWideLayout(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, MetadataEditorWideLayout.entries.size),
                                label = { Text(if (mode == MetadataEditorWideLayout.GRID) "Grid" else "Grouped") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = columnFilter,
                        onValueChange = { columnFilter = it },
                        placeholder = { Text("Filter columns") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("metadataTableColumnFilterField")
                    )
                    FilterChip(
                        selected = needsAttentionOnly,
                        onClick = { needsAttentionOnly = !needsAttentionOnly },
                        label = { Text(if (attentionIds.isNotEmpty()) "Attention (${attentionIds.size})" else "Attention") },
                        modifier = Modifier.testTag("needsAttentionFilterButton")
                    )
                    OutlinedButton(
                        onClick = { showAddColumnDialog = true },
                        modifier = Modifier.testTag("addMetadataColumnButton")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text("Column")
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().testTag("metadataPhoneViewModePicker")
                    ) {
                        LocalPhoneTab.entries.forEachIndexed { idx, tab ->
                            SegmentedButton(
                                selected = phoneTab == tab,
                                onClick = { phoneTab = tab },
                                shape = SegmentedButtonDefaults.itemShape(idx, LocalPhoneTab.entries.size),
                                label = { Text(tab.label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = columnFilter,
                            onValueChange = { columnFilter = it },
                            placeholder = { Text("Filter columns") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("metadataTableColumnFilterField")
                        )
                        FilterChip(
                            selected = needsAttentionOnly,
                            onClick = { needsAttentionOnly = !needsAttentionOnly },
                            label = { Text(if (attentionIds.isNotEmpty()) "Attention (${attentionIds.size})" else "Attention") },
                            modifier = Modifier.testTag("needsAttentionFilterButton")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isWide) {
                    OutlinedButton(
                        onClick = { selectedRange?.let { viewModel.fillDown(it, visibleColIds) } },
                        enabled = selectedRange != null && !viewModel.sessionState.isApplying,
                        modifier = Modifier.testTag("fillDownButton")
                    ) {
                        Icon(Icons.Outlined.South, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Fill Down", modifier = Modifier.padding(start = 4.dp))
                    }
                    OutlinedButton(
                        onClick = { openFillSeries() },
                        enabled = selectedRange != null && !viewModel.sessionState.isApplying,
                        modifier = Modifier.testTag("fillSeriesButton")
                    ) {
                        Icon(Icons.Outlined.FormatListNumbered, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Fill Series", modifier = Modifier.padding(start = 4.dp))
                    }
                    OutlinedButton(
                        onClick = { selectedRange?.let { viewModel.clearRange(it, visibleColIds) } },
                        enabled = selectedRange != null && !viewModel.sessionState.isApplying,
                        modifier = Modifier.testTag("clearRangeButton")
                    ) {
                        Icon(Icons.Outlined.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Clear", modifier = Modifier.padding(start = 4.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            if (visibleDtos.isNotEmpty() && currentDoc.sampleCount > 0) {
                                selectedRange = MetadataCellRange(
                                    MetadataCellCoord(0, 1),
                                    MetadataCellCoord(visibleDtos.lastIndex, currentDoc.sampleCount)
                                )
                            }
                        },
                        enabled = visibleDtos.isNotEmpty() && currentDoc.sampleCount > 0
                    ) {
                        Icon(Icons.Outlined.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Select All", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                OutlinedButton(
                    onClick = { viewModel.undo(visibleColIds) },
                    enabled = viewModel.sessionState.canUndo && !viewModel.sessionState.isApplying,
                    modifier = Modifier.testTag("metadataUndoButton")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Undo", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = { viewModel.redo(visibleColIds) },
                    enabled = viewModel.sessionState.canRedo && !viewModel.sessionState.isApplying,
                    modifier = Modifier.testTag("metadataRedoButton")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Redo", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = {
                        findReplaceScope = MetadataFindReplaceScope.WHOLE_TABLE
                        showFindReplaceDialog = true
                    },
                    enabled = visibleDtos.isNotEmpty() && currentDoc.sampleCount > 0,
                    modifier = Modifier.testTag("tableFindReplaceButton")
                ) {
                    Icon(Icons.Outlined.FindReplace, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Find & Replace", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = { openPaste() },
                    enabled = visibleDtos.isNotEmpty() && currentDoc.sampleCount > 0,
                    modifier = Modifier.testTag("pasteTsvButton")
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Paste TSV", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = { copySelection() },
                    enabled = visibleDtos.isNotEmpty() && currentDoc.sampleCount > 0,
                    modifier = Modifier.testTag("copyTsvButton")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Copy TSV", modifier = Modifier.padding(start = 4.dp))
                }
                if (!isWide) {
                    OutlinedButton(
                        onClick = { showAddColumnDialog = true },
                        modifier = Modifier.testTag("addMetadataColumnButton")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Column", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            viewModel.sessionState.statusMessage?.let { status ->
                Text(
                    status,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("spreadsheetStatusLabel")
                )
            }

            HorizontalDivider()

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isWide && wideLayout == MetadataEditorWideLayout.GRID) {
                    MetadataEditorGridView(
                        columns = visibleDtos,
                        sampleCount = currentDoc.sampleCount,
                        sampleLabels = sampleLabels,
                        rulesByColumnId = rulesById,
                        pendingByColumnId = emptyMap(),
                        conflictColumnIds = emptySet(),
                        ontologyLookup = tableOntologyLookup,
                        canEditColumn = canEditDto,
                        selectedRange = selectedRange,
                        isRangeSelectionMode = isRangeSelectionMode,
                        onSelectRange = { selectedRange = it },
                        onSetRangeSelectionMode = { isRangeSelectionMode = it },
                        onEditCell = { dto, sampleIdx ->
                            localForDto(dto)?.let { editingRequest = LocalCellEditRequest(it, listOf(sampleIdx)) }
                        },
                        onFillDown = { selectedRange?.let { viewModel.fillDown(it, visibleColIds) } },
                        onOpenFillSeries = { openFillSeries() },
                        onClearRange = { selectedRange?.let { viewModel.clearRange(it, visibleColIds) } },
                        onCopyTsv = { copySelection() },
                        onOpenPastePreview = { openPaste() },
                        onOpenTableFindReplace = {
                            findReplaceScope = MetadataFindReplaceScope.WHOLE_TABLE
                            showFindReplaceDialog = true
                        },
                        onUndo = { viewModel.undo(visibleColIds) },
                        onRedo = { viewModel.redo(visibleColIds) },
                        onFindReplace = { dto ->
                            val idx = visibleDtos.indexOfFirst { it.id == dto.id }
                            if (idx >= 0) {
                                val coord = MetadataCellCoord(idx, 1)
                                selectedRange = MetadataCellRange(coord, coord)
                            }
                            findReplaceScope = MetadataFindReplaceScope.CURRENT_COLUMN
                            showFindReplaceDialog = true
                        },
                        onDeleteColumn = { dto ->
                            localForDto(dto)?.let { viewModel.deleteColumn(it.id) }
                        }
                    )
                } else if (!isWide && phoneTab == LocalPhoneTab.SAMPLE) {
                    MetadataEditorSampleCardView(
                        columns = visibleDtos,
                        sampleCount = currentDoc.sampleCount,
                        sampleLabels = sampleLabels,
                        rulesByColumnId = rulesById,
                        pendingByColumnId = emptyMap(),
                        conflictColumnIds = emptySet(),
                        ontologyLookup = tableOntologyLookup,
                        needsAttentionOnly = needsAttentionOnly,
                        canEditColumn = canEditDto,
                        onEditCell = { dto, sampleIdx ->
                            localForDto(dto)?.let { editingRequest = LocalCellEditRequest(it, listOf(sampleIdx)) }
                        }
                    )
                } else if (!isWide && phoneTab == LocalPhoneTab.MAP) {
                    MetadataEditorOverviewMapView(
                        columns = visibleDtos,
                        sampleCount = currentDoc.sampleCount,
                        rulesByColumnId = rulesById,
                        pendingByColumnId = emptyMap(),
                        conflictColumnIds = emptySet(),
                        ontologyLookup = tableOntologyLookup,
                        canEditColumn = canEditDto,
                        zoomStep = overviewZoomStep,
                        onZoomStepChange = { overviewZoomStep = it },
                        onSelectColumn = { dto ->
                            columnFilter = dto.displayName ?: dto.name
                            phoneTab = LocalPhoneTab.GROUPS
                        }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Samples: ${currentDoc.sampleCount}", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    onClick = { viewModel.updateSampleCount(currentDoc.sampleCount - 1) },
                                    enabled = currentDoc.sampleCount > 1
                                ) { Text("-") }
                                OutlinedButton(
                                    onClick = { viewModel.updateSampleCount(currentDoc.sampleCount + 1) },
                                    enabled = currentDoc.sampleCount < 500
                                ) { Text("+") }
                            }
                        }
                        MetadataEditorGroupedView(
                            columns = visibleDtos,
                            sampleCount = currentDoc.sampleCount,
                            rulesByColumnId = rulesById,
                            pendingByColumnId = emptyMap(),
                            conflictColumnIds = emptySet(),
                            ontologyLookup = tableOntologyLookup,
                            needsAttentionOnly = needsAttentionOnly,
                            canEditColumn = canEditDto,
                            expandedUniqueColumnIds = expandedUniqueIds,
                            onToggleExpandUnique = { id ->
                                expandedUniqueIds = if (id in expandedUniqueIds) expandedUniqueIds - id else expandedUniqueIds + id
                            },
                            onEditGroup = { dto, indices ->
                                localForDto(dto)?.let { col ->
                                    val target = indices ?: (1..currentDoc.sampleCount).toList()
                                    editingRequest = LocalCellEditRequest(col, target)
                                }
                            },
                            onFindReplace = { dto ->
                                val idx = visibleDtos.indexOfFirst { it.id == dto.id }
                                if (idx >= 0) {
                                    val coord = MetadataCellCoord(idx, 1)
                                    selectedRange = MetadataCellRange(coord, coord)
                                }
                                findReplaceScope = MetadataFindReplaceScope.CURRENT_COLUMN
                                showFindReplaceDialog = true
                            },
                            onDeleteColumn = { dto ->
                                localForDto(dto)?.let { viewModel.deleteColumn(it.id) }
                            }
                        )
                    }
                }
            }
        }
    }

    editingRequest?.let { req ->
        LocalSdrfValueEditDialog(
            column = req.column,
            sampleIndices = req.sampleIndices,
            sampleCount = currentDoc.sampleCount,
            onSearchOntology = viewModel::searchOfflineOntology,
            onDismiss = { editingRequest = null },
            onSave = { newVal ->
                editingRequest = null
                viewModel.applyCellEdit(req.column, req.sampleIndices, newVal, visibleColIds)
            }
        )
    }

    if (showAddColumnDialog) {
        LocalSdrfAddColumnDialog(
            onDismiss = { showAddColumnDialog = false },
            onAdd = { name, type, ontologyType, mandatory ->
                showAddColumnDialog = false
                viewModel.addColumn(name, type, ontologyType, mandatory)
            }
        )
    }

    if (showPastePreviewDialog) {
        val pasteCache = viewModel.pasteOntologyCache
        val pasteLookup: ((String, List<String>) -> Boolean)? = if (pasteCache.isEmpty()) null else {
            { v, keys -> viewModel.lookupCachedOntology(v, keys, pasteCache) }
        }
        MetadataTsvPastePreviewDialog(
            initialRawTsv = pasteInitialRawTsv,
            columns = visibleEditableCols,
            sampleCount = currentDoc.sampleCount,
            startCoord = pasteStartCoord,
            ontologyLookup = pasteLookup,
            onRefreshOntologyCache = { raw -> viewModel.refreshPasteOntologyCache(raw, visibleEditableCols, pasteStartCoord) },
            onDismiss = { showPastePreviewDialog = false },
            onApply = { patches ->
                showPastePreviewDialog = false
                viewModel.applyPatches("Paste TSV", patches, visibleColIds)
            }
        )
    }

    if (showFillSeriesDialog) {
        val range = selectedRange ?: MetadataCellRange(
            MetadataCellCoord(0, 1),
            MetadataCellCoord(0, currentDoc.sampleCount.coerceAtLeast(1))
        )
        MetadataFillSeriesDialog(
            rangeDescription = "${range.sampleRange.last - range.sampleRange.first + 1} sample(s)",
            firstSampleIndex = range.sampleRange.first,
            initialConfig = fillSeriesInitialConfig,
            onDismiss = { showFillSeriesDialog = false },
            onApply = { cfg ->
                showFillSeriesDialog = false
                viewModel.fillSeries(range, cfg, visibleColIds)
            }
        )
    }

    if (showFindReplaceDialog) {
        MetadataTableFindReplaceDialog(
            columns = visibleEditableCols,
            sampleCount = currentDoc.sampleCount,
            currentColumnKey = activeColKey,
            initialScope = findReplaceScope,
            onDismiss = { showFindReplaceDialog = false },
            onApply = { patches ->
                showFindReplaceDialog = false
                viewModel.applyPatches("Find & Replace", patches, visibleColIds)
            }
        )
    }

    if (showAttachDialog) {
        AttachLocalSdrfToJobDialog(
            fileName = currentDoc.suggestedFileName,
            sampleCount = currentDoc.sampleCount,
            columnCount = currentDoc.columns.size,
            jobs = cachedJobs,
            isAttaching = viewModel.isAttaching,
            onSelectJob = { job ->
                viewModel.selectJobForAttach(job) {
                    showAttachDialog = false
                }
            },
            onCreateJobAndAttach = { jobName, jobType ->
                viewModel.createJobAndAttach(jobName, jobType) {
                    showAttachDialog = false
                }
            },
            onDismiss = { showAttachDialog = false }
        )
    }

    viewModel.jobPendingReplaceConfirmation?.let { targetJob ->
        AlertDialog(
            onDismissRequest = viewModel::dismissReplaceConfirmation,
            title = { Text("Replace existing metadata table?") },
            text = {
                Text(
                    LocalSdrfAttachCoordinator.replacePromptMessage(
                        jobName = targetJob.jobName ?: "This job",
                        fileName = currentDoc.suggestedFileName,
                        skippedStaffColumns = viewModel.replaceSkippedStaffColumns
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmReplaceAttach {
                            showAttachDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirmReplaceJobMetadataButton")
                ) {
                    Text("Replace Table", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissReplaceConfirmation) { Text("Cancel") }
            }
        )
    }

    if (showSignInRequiredDialog) {
        AlertDialog(
            onDismissRequest = { showSignInRequiredDialog = false },
            title = { Text("Sign In Required") },
            text = {
                Text("Sign in to a Cupcake server first, then open this local SDRF file to attach it to a job.")
            },
            confirmButton = {
                TextButton(onClick = { showSignInRequiredDialog = false }) { Text("OK") }
            }
        )
    }

    viewModel.errorMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("Error") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) { Text("OK") }
            }
        )
    }
}

@Composable
private fun LocalSdrfValueEditDialog(
    column: LocalSdrfColumn,
    sampleIndices: List<Int>,
    sampleCount: Int,
    onSearchOntology: suspend (String, List<String>, String) -> List<OntologyTerm>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val initial = remember(column, sampleIndices, sampleCount) {
        val resolved = column.resolvedValues(sampleCount)
        resolved[sampleIndices.firstOrNull() ?: 1].orEmpty()
    }
    var valueText by remember(initial) { mutableStateOf(initial) }
    var suggestions by remember { mutableStateOf<List<OntologyTerm>>(emptyList()) }

    val validationError = remember(valueText, column.rules) {
        MetadataEditorEngine.validateValue(valueText, column.rules)
    }

    LaunchedEffect(valueText, column.id) {
        suggestions = if (column.rules.isOntologyColumn) {
            onSearchOntology(valueText, column.rules.effectiveOntologyKeys, column.name)
        } else {
            emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(column.displayName ?: column.name) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (sampleIndices.size == 1) "Sample ${sampleIndices[0]}" else "${sampleIndices.size} samples",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text("Value") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("metadataValueField")
                )
                validationError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { valueText = "not applicable" }) { Text("not applicable") }
                    OutlinedButton(onClick = { valueText = "not available" }) { Text("not available") }
                }
                if (column.possibleDefaultValues.isNotEmpty()) {
                    Text("Suggested values", style = MaterialTheme.typography.labelMedium)
                    column.possibleDefaultValues.take(8).forEach { opt ->
                        TextButton(onClick = { valueText = opt }) { Text(opt) }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Offline ontology matches", style = MaterialTheme.typography.labelMedium)
                    suggestions.forEach { term ->
                        ListItem(
                            headlineContent = { Text(term.title) },
                            supportingContent = { Text(term.accession ?: term.typeKey) },
                            modifier = Modifier.clickable { valueText = term.title }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(valueText) },
                modifier = Modifier.testTag("saveMetadataValueButton")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun LocalSdrfAddColumnDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, String?, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("characteristics") }
    var ontologyType by remember { mutableStateOf("") }
    var mandatory by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Column") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Header name (e.g. characteristics[treatment])") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("localSdrfNewColumnNameField")
                )
                OutlinedTextField(
                    value = type,
                    onValueChange = { type = it },
                    label = { Text("Type (characteristics / comment / factor value / special)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ontologyType,
                    onValueChange = { ontologyType = it },
                    label = { Text("Ontology key (optional, e.g. ncbitaxon)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = mandatory, onCheckedChange = { mandatory = it })
                    Text("Required column")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name, type, ontologyType.ifBlank { null }, mandatory) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirmAddLocalSdrfColumnButton")
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AttachLocalSdrfToJobDialog(
    fileName: String,
    sampleCount: Int,
    columnCount: Int,
    jobs: List<JobEntity>,
    isAttaching: Boolean,
    onSelectJob: (JobEntity) -> Unit,
    onCreateJobAndAttach: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var newJobName by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }

    val filtered = remember(jobs, search) {
        val q = search.trim()
        if (q.isEmpty()) jobs else jobs.filter { it.jobName.orEmpty().contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Attach to Job") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "$fileName · $sampleCount sample(s) · $columnCount columns",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                Text("Create New Job", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = newJobName,
                    onValueChange = { newJobName = it },
                    label = { Text("New job name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("attachNewJobNameField")
                )
                OutlinedButton(
                    onClick = { onCreateJobAndAttach(newJobName, "analysis") },
                    enabled = newJobName.isNotBlank() && !isAttaching,
                    modifier = Modifier.fillMaxWidth().testTag("createJobAndAttachSdrfButton")
                ) {
                    Text("Create Job & Attach")
                }
                HorizontalDivider()
                Text("Existing Jobs", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Filter jobs") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("attachJobSearchField")
                )
                if (filtered.isEmpty()) {
                    Text("No cached jobs found.", style = MaterialTheme.typography.bodySmall)
                } else {
                    filtered.forEach { job ->
                        ListItem(
                            headlineContent = { Text(job.jobName?.takeIf { it.isNotBlank() } ?: "Untitled Job") },
                            supportingContent = {
                                Text(
                                    when {
                                        job.metadataTableId != null -> "Has metadata table"
                                        job.serverId == null -> "Offline draft"
                                        else -> "No metadata table yet"
                                    }
                                )
                            },
                            trailingContent = {
                                if (job.metadataTableId != null) {
                                    Icon(Icons.Outlined.Warning, contentDescription = "Will replace", tint = Color(0xFFEF6C00))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("attachTargetJobRow_${job.jobName ?: job.clientId}")
                                .clickable(enabled = !isAttaching) { onSelectJob(job) }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
