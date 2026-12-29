package info.proteo.cupcakelims.metadata.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.metadata.data.MetadataCellCoord
import info.proteo.cupcakelims.metadata.data.MetadataCellEvaluation
import info.proteo.cupcakelims.metadata.data.MetadataCellRange
import info.proteo.cupcakelims.metadata.data.MetadataCellVisualState
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataEditorColumnRules
import info.proteo.cupcakelims.metadata.data.MetadataEditorEngine
import info.proteo.cupcakelims.metadata.data.MetadataKeyboardDirection
import info.proteo.cupcakelims.metadata.data.MetadataPendingColumnScope
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetEngine
import kotlinx.coroutines.launch

data class MetadataGridSelection(
    val columnId: Long,
    val sampleIndex: Int
)

fun MetadataCellVisualState.displayColor(): Color = when (this) {
    MetadataCellVisualState.FILLED -> Color(0xFF2E7D32)
    MetadataCellVisualState.EMPTY_OPTIONAL -> Color(0xFF757575)
    MetadataCellVisualState.EMPTY_REQUIRED -> Color(0xFFEF6C00)
    MetadataCellVisualState.INVALID -> Color(0xFFC62828)
    MetadataCellVisualState.NOT_APPLICABLE -> Color(0xFF616161)
    MetadataCellVisualState.LOCKED -> Color(0xFF3949AB)
    MetadataCellVisualState.WAITING_TO_SYNC -> Color(0xFF1565C0)
    MetadataCellVisualState.SYNC_CONFLICT -> Color(0xFFB71C1C)
}

fun MetadataCellVisualState.fillColor(): Color = when (this) {
    MetadataCellVisualState.FILLED -> Color(0xFF2E7D32).copy(alpha = 0.14f)
    MetadataCellVisualState.EMPTY_OPTIONAL -> Color.Transparent
    MetadataCellVisualState.EMPTY_REQUIRED -> Color(0xFFEF6C00).copy(alpha = 0.18f)
    MetadataCellVisualState.INVALID -> Color(0xFFC62828).copy(alpha = 0.18f)
    MetadataCellVisualState.NOT_APPLICABLE -> Color(0xFF616161).copy(alpha = 0.14f)
    MetadataCellVisualState.LOCKED -> Color(0xFF3949AB).copy(alpha = 0.12f)
    MetadataCellVisualState.WAITING_TO_SYNC -> Color(0xFF1565C0).copy(alpha = 0.16f)
    MetadataCellVisualState.SYNC_CONFLICT -> Color(0xFFB71C1C).copy(alpha = 0.24f)
}

fun MetadataCellVisualState.icon(): ImageVector = when (this) {
    MetadataCellVisualState.FILLED -> Icons.Outlined.CheckCircle
    MetadataCellVisualState.EMPTY_OPTIONAL -> Icons.Outlined.RadioButtonUnchecked
    MetadataCellVisualState.EMPTY_REQUIRED -> Icons.Outlined.Warning
    MetadataCellVisualState.INVALID -> Icons.Outlined.Error
    MetadataCellVisualState.NOT_APPLICABLE -> Icons.Outlined.RemoveCircleOutline
    MetadataCellVisualState.LOCKED -> Icons.Outlined.Lock
    MetadataCellVisualState.WAITING_TO_SYNC -> Icons.Outlined.Sync
    MetadataCellVisualState.SYNC_CONFLICT -> Icons.Outlined.Warning
}

fun MetadataCellVisualState.shortGlyph(): String = when (this) {
    MetadataCellVisualState.FILLED -> "✓"
    MetadataCellVisualState.EMPTY_OPTIONAL -> "·"
    MetadataCellVisualState.EMPTY_REQUIRED -> "!"
    MetadataCellVisualState.INVALID -> "×"
    MetadataCellVisualState.NOT_APPLICABLE -> "-"
    MetadataCellVisualState.LOCKED -> "L"
    MetadataCellVisualState.WAITING_TO_SYNC -> "↻"
    MetadataCellVisualState.SYNC_CONFLICT -> "▲"
}

fun MetadataCellVisualState.label(): String = when (this) {
    MetadataCellVisualState.FILLED -> "Filled"
    MetadataCellVisualState.EMPTY_OPTIONAL -> "Empty"
    MetadataCellVisualState.EMPTY_REQUIRED -> "Required"
    MetadataCellVisualState.INVALID -> "Invalid"
    MetadataCellVisualState.NOT_APPLICABLE -> "N/A"
    MetadataCellVisualState.LOCKED -> "Locked"
    MetadataCellVisualState.WAITING_TO_SYNC -> "Waiting to sync"
    MetadataCellVisualState.SYNC_CONFLICT -> "Sync conflict"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MetadataEditorGridView(
    columns: List<MetadataColumnDto>,
    sampleCount: Int,
    sampleLabels: Map<Int, String>,
    rulesByColumnId: Map<Long, MetadataEditorColumnRules>,
    pendingByColumnId: Map<Long, MetadataPendingColumnScope>,
    conflictColumnIds: Set<Long>,
    ontologyLookup: ((String, List<String>) -> Boolean)? = null,
    canEditColumn: (MetadataColumnDto) -> Boolean,
    selectedRange: MetadataCellRange?,
    isRangeSelectionMode: Boolean,
    onSelectRange: (MetadataCellRange?) -> Unit,
    onSetRangeSelectionMode: (Boolean) -> Unit,
    onEditCell: (MetadataColumnDto, Int) -> Unit,
    onFillDown: () -> Unit,
    onOpenFillSeries: () -> Unit,
    onClearRange: () -> Unit,
    onCopyTsv: () -> Unit,
    onOpenPastePreview: () -> Unit,
    onOpenTableFindReplace: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFindReplace: (MetadataColumnDto) -> Unit,
    onDeleteColumn: ((MetadataColumnDto) -> Unit)?,
    onOpenColumnSettings: ((MetadataColumnDto) -> Unit)? = null,
    canOpenColumnSettings: (MetadataColumnDto) -> Boolean = { true }
) {
    if (columns.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No columns match this filter.", color = MaterialTheme.colorScheme.secondary)
        }
        return
    }
    if (sampleCount <= 0) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No samples in this table.", color = MaterialTheme.colorScheme.secondary)
        }
        return
    }

    val horizontalScrollState = rememberScrollState()
    val sampleColWidth = 148.dp
    val dataColWidth = 156.dp
    val headerHeight = 52.dp
    val rowHeight = 48.dp
    val dividerColor = MaterialTheme.colorScheme.outlineVariant

    val evaluationsByColumn = remember(columns, sampleCount, rulesByColumnId, pendingByColumnId, conflictColumnIds, ontologyLookup) {
        columns.associate { column ->
            val editable = canEditColumn(column)
            val rules = rulesByColumnId[column.id] ?: MetadataEditorColumnRules.from(column)
            column.id to MetadataEditorEngine.evaluateColumn(
                column = column,
                sampleCount = sampleCount,
                canEdit = editable,
                pendingScope = pendingByColumnId[column.id],
                hasSyncConflict = column.id in conflictColumnIds,
                rules = rules,
                ontologyLookup = ontologyLookup
            )
        }
    }
    var menuTarget by remember { mutableStateOf<MetadataCellCoord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusable()
            .testTag("metadataEditorGridView")
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val primaryMod = event.isCtrlPressed || event.isMetaPressed
                val shift = event.isShiftPressed
                if (primaryMod) {
                    when (event.key) {
                        Key.C -> { onCopyTsv(); return@onPreviewKeyEvent true }
                        Key.V -> { onOpenPastePreview(); return@onPreviewKeyEvent true }
                        Key.D -> { onFillDown(); return@onPreviewKeyEvent true }
                        Key.F -> { onOpenTableFindReplace(); return@onPreviewKeyEvent true }
                        Key.Z -> {
                            if (shift) onRedo() else onUndo()
                            return@onPreviewKeyEvent true
                        }
                        Key.Y -> { onRedo(); return@onPreviewKeyEvent true }
                        else -> Unit
                    }
                }
                when (event.key) {
                    Key.DirectionUp -> {
                        onSelectRange(
                            MetadataSpreadsheetEngine.moveSelection(
                                selectedRange, MetadataKeyboardDirection.UP, shift, columns.size, sampleCount
                            )
                        )
                        true
                    }
                    Key.DirectionDown -> {
                        onSelectRange(
                            MetadataSpreadsheetEngine.moveSelection(
                                selectedRange, MetadataKeyboardDirection.DOWN, shift, columns.size, sampleCount
                            )
                        )
                        true
                    }
                    Key.DirectionLeft -> {
                        onSelectRange(
                            MetadataSpreadsheetEngine.moveSelection(
                                selectedRange, MetadataKeyboardDirection.LEFT, shift, columns.size, sampleCount
                            )
                        )
                        true
                    }
                    Key.DirectionRight -> {
                        onSelectRange(
                            MetadataSpreadsheetEngine.moveSelection(
                                selectedRange, MetadataKeyboardDirection.RIGHT, shift, columns.size, sampleCount
                            )
                        )
                        true
                    }
                    Key.Tab -> {
                        onSelectRange(
                            MetadataSpreadsheetEngine.moveSelection(
                                selectedRange,
                                if (shift) MetadataKeyboardDirection.TAB_BACKWARD else MetadataKeyboardDirection.TAB_FORWARD,
                                false,
                                columns.size,
                                sampleCount
                            )
                        )
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        val focus = selectedRange?.focus
                        val col = focus?.let { columns.getOrNull(it.columnIndex) }
                        if (focus != null && col != null && canEditColumn(col)) {
                            onEditCell(col, focus.sampleIndex)
                            true
                        } else {
                            false
                        }
                    }
                    Key.Delete, Key.Backspace -> {
                        if (selectedRange != null) {
                            onClearRange()
                            true
                        } else {
                            false
                        }
                    }
                    Key.Escape -> {
                        val focus = selectedRange?.focus
                        if (focus != null) {
                            onSelectRange(MetadataCellRange(focus, focus))
                            onSetRangeSelectionMode(false)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
    ) {
        Surface(tonalElevation = 2.dp) {
            Row(modifier = Modifier.fillMaxWidth().height(headerHeight)) {
                Box(
                    modifier = Modifier
                        .width(sampleColWidth)
                        .height(headerHeight)
                        .border(0.5.dp, dividerColor)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        "Sample",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(modifier = Modifier.horizontalScroll(horizontalScrollState)) {
                    columns.forEach { column ->
                        var menuOpen by remember(column.id) { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .width(dataColWidth)
                                .height(headerHeight)
                                .border(0.5.dp, dividerColor)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        column.displayName ?: column.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (column.mandatory) {
                                        Text(" *", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (column.staffOnly || column.readonly || column.hidden) {
                                        Icon(
                                            if (column.hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Lock,
                                            contentDescription = if (column.staffOnly) "Staff only" else "Read only",
                                            modifier = Modifier.padding(start = 2.dp).size(12.dp),
                                            tint = if (column.staffOnly) Color(0xFFEF6C00) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    column.type,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = "Column actions for ${column.displayName ?: column.name}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (onOpenColumnSettings != null && canOpenColumnSettings(column)) {
                                        DropdownMenuItem(
                                            text = { Text("Settings") },
                                            leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                            onClick = { menuOpen = false; onOpenColumnSettings(column) },
                                            modifier = Modifier.testTag("columnSettingsMenuItem_${column.name}")
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Find & Replace") },
                                        leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) },
                                        onClick = { menuOpen = false; onFindReplace(column) }
                                    )
                                    if (onDeleteColumn != null) {
                                        DropdownMenuItem(
                                            text = { Text("Delete Column", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = {
                                                Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                            },
                                            onClick = { menuOpen = false; onDeleteColumn(column) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()

        val sampleIndices = remember(sampleCount) { (1..sampleCount).toList() }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(sampleIndices, key = { it }) { sampleIndex ->
                val rowStripe = if (sampleIndex % 2 == 0) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                } else {
                    Color.Transparent
                }
                Row(modifier = Modifier.fillMaxWidth().height(rowHeight).background(rowStripe)) {
                    Box(
                        modifier = Modifier
                            .width(sampleColWidth)
                            .height(rowHeight)
                            .border(0.5.dp, dividerColor)
                            .padding(horizontal = 10.dp)
                            .testTag("metadataGridSampleHeader_$sampleIndex"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            sampleLabels[sampleIndex] ?: "Sample $sampleIndex",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(modifier = Modifier.horizontalScroll(horizontalScrollState)) {
                        columns.forEachIndexed { colIndex, column ->
                            val editable = canEditColumn(column)
                            val eval = evaluationsByColumn[column.id]?.get(sampleIndex) ?: MetadataCellEvaluation(
                                value = "",
                                state = MetadataCellVisualState.EMPTY_OPTIONAL,
                                validationError = null,
                                isLocked = !editable,
                                isPendingSync = false,
                                hasSyncConflict = false
                            )
                            val value = eval.value
                            val coord = MetadataCellCoord(colIndex, sampleIndex)
                            val isFocus = selectedRange?.focus == coord
                            val isInRange = selectedRange?.contains(colIndex, sampleIndex) == true
                            val cellBorderColor = when {
                                isFocus -> MaterialTheme.colorScheme.primary
                                isInRange -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                eval.state == MetadataCellVisualState.EMPTY_REQUIRED ||
                                    eval.state == MetadataCellVisualState.INVALID ||
                                    eval.state == MetadataCellVisualState.SYNC_CONFLICT -> eval.state.displayColor()
                                else -> dividerColor
                            }
                            val cellBorderWidth = when {
                                isFocus -> 2.dp
                                isInRange -> 1.dp
                                else -> 0.5.dp
                            }
                            val cellBg = when {
                                isInRange -> MaterialTheme.colorScheme.primary.copy(alpha = if (isFocus) 0.18f else 0.10f)
                                eval.state == MetadataCellVisualState.FILLED || eval.state == MetadataCellVisualState.EMPTY_OPTIONAL -> Color.Transparent
                                else -> eval.state.fillColor()
                            }
                            val columnTitle = column.displayName ?: column.name
                            val cellAccessibilityDescription = buildString {
                                append("$columnTitle, sample $sampleIndex, ")
                                append(value.trim().ifEmpty { "empty" })
                                append(", ${eval.state.label()}")
                                if (isFocus) append(", selected")
                                eval.validationError?.let { append(", $it") }
                            }
                            Box {
                                Row(
                                    modifier = Modifier
                                        .width(dataColWidth)
                                        .height(rowHeight)
                                        .background(cellBg)
                                        .border(cellBorderWidth, cellBorderColor)
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = cellAccessibilityDescription
                                        }
                                        .combinedClickable(
                                            onClickLabel = if (editable) "Edit $columnTitle sample $sampleIndex" else "Select $columnTitle sample $sampleIndex",
                                            onClick = {
                                                if (isRangeSelectionMode) {
                                                    val next = selectedRange?.extended(coord) ?: MetadataCellRange(coord, coord)
                                                    onSelectRange(next)
                                                } else {
                                                    onSelectRange(MetadataCellRange(coord, coord))
                                                    if (editable) {
                                                        onEditCell(column, sampleIndex)
                                                    }
                                                }
                                            },
                                            onLongClick = {
                                                if (selectedRange == null || !isInRange) {
                                                    onSelectRange(MetadataCellRange(coord, coord))
                                                }
                                                menuTarget = coord
                                            }
                                        )
                                        .padding(horizontal = 8.dp)
                                        .testTag("metadataTableCell_${column.name}_$sampleIndex"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (eval.state != MetadataCellVisualState.FILLED && eval.state != MetadataCellVisualState.EMPTY_OPTIONAL) {
                                        Icon(
                                            eval.state.icon(),
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = eval.state.displayColor()
                                        )
                                    }
                                    Text(
                                        value.trim().ifEmpty { "-" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (editable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (menuTarget == coord) {
                                    DropdownMenu(expanded = true, onDismissRequest = { menuTarget = null }) {
                                        if (editable) {
                                            DropdownMenuItem(
                                                text = { Text("Edit Value") },
                                                onClick = {
                                                    menuTarget = null
                                                    onSelectRange(MetadataCellRange(coord, coord))
                                                    onEditCell(column, sampleIndex)
                                                }
                                            )
                                        }
                                        if (selectedRange != null && selectedRange.anchor != coord) {
                                            DropdownMenuItem(
                                                text = { Text("Extend Selection to Here") },
                                                onClick = {
                                                    menuTarget = null
                                                    onSelectRange(selectedRange.extended(coord))
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Select Column Samples") },
                                            onClick = {
                                                menuTarget = null
                                                onSelectRange(
                                                    MetadataCellRange(
                                                        MetadataCellCoord(colIndex, 1),
                                                        MetadataCellCoord(colIndex, sampleCount)
                                                    )
                                                )
                                            }
                                        )
                                        if (editable) {
                                            DropdownMenuItem(
                                                text = { Text("Fill Down") },
                                                onClick = { menuTarget = null; onFillDown() }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Fill Series") },
                                                onClick = { menuTarget = null; onOpenFillSeries() }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Clear Selection") },
                                                onClick = { menuTarget = null; onClearRange() }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Copy TSV") },
                                            onClick = { menuTarget = null; onCopyTsv() }
                                        )
                                        if (editable) {
                                            DropdownMenuItem(
                                                text = { Text("Paste TSV") },
                                                onClick = { menuTarget = null; onOpenPastePreview() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MetadataEditorGroupedView(
    columns: List<MetadataColumnDto>,
    sampleCount: Int,
    rulesByColumnId: Map<Long, MetadataEditorColumnRules>,
    pendingByColumnId: Map<Long, MetadataPendingColumnScope>,
    conflictColumnIds: Set<Long>,
    ontologyLookup: ((String, List<String>) -> Boolean)? = null,
    needsAttentionOnly: Boolean,
    canEditColumn: (MetadataColumnDto) -> Boolean,
    expandedUniqueColumnIds: Set<Long>,
    onToggleExpandUnique: (Long) -> Unit,
    onEditGroup: (MetadataColumnDto, List<Int>?) -> Unit,
    onFindReplace: (MetadataColumnDto) -> Unit,
    onDeleteColumn: ((MetadataColumnDto) -> Unit)?,
    onOpenColumnSettings: ((MetadataColumnDto) -> Unit)? = null,
    canOpenColumnSettings: (MetadataColumnDto) -> Boolean = { true }
) {
    if (columns.isEmpty()) {
        Text(
            "No columns match this filter.",
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        return
    }

    val summariesByColumnId = remember(columns, sampleCount, rulesByColumnId, pendingByColumnId, conflictColumnIds, ontologyLookup) {
        columns.associate { column ->
            val editable = canEditColumn(column)
            val rules = rulesByColumnId[column.id] ?: MetadataEditorColumnRules.from(column)
            column.id to MetadataEditorEngine.buildGroups(
                column = column,
                sampleCount = sampleCount,
                canEdit = editable,
                pendingScope = pendingByColumnId[column.id],
                hasSyncConflict = column.id in conflictColumnIds,
                rules = rules,
                ontologyLookup = ontologyLookup
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("metadataEditorGroupedView"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        columns.forEach { column ->
            val editable = canEditColumn(column)
            val rules = rulesByColumnId[column.id] ?: MetadataEditorColumnRules.from(column)
            val summary = summariesByColumnId[column.id] ?: return@forEach
            val columnTitle = column.displayName ?: column.name
            val displayedGroups = if (needsAttentionOnly) {
                summary.groups.filter { it.needsAttention }
            } else {
                summary.groups
            }
            var menuOpen by remember(column.id) { mutableStateOf(false) }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    column.displayName ?: column.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (column.mandatory) {
                                    Text("*", color = MaterialTheme.colorScheme.error)
                                }
                                if (column.staffOnly) {
                                    Icon(
                                        Icons.Outlined.Lock,
                                        contentDescription = "Staff only",
                                        modifier = Modifier.size(14.dp),
                                        tint = Color(0xFFEF6C00)
                                    )
                                }
                                if (column.readonly) {
                                    Icon(
                                        Icons.Outlined.Lock,
                                        contentDescription = "Read only",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (rules.isOntologyColumn) {
                                    Icon(
                                        Icons.Outlined.List,
                                        contentDescription = "Ontology column",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(
                                buildString {
                                    append(column.type)
                                    if (column.displayName != null && column.displayName != column.name) {
                                        append(" · ")
                                        append(column.name)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Column actions for $columnTitle")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (onOpenColumnSettings != null && canOpenColumnSettings(column)) {
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                        onClick = { menuOpen = false; onOpenColumnSettings(column) },
                                        modifier = Modifier.testTag("columnSettingsMenuItem_${column.name}")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Find & Replace") },
                                    leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) },
                                    onClick = { menuOpen = false; onFindReplace(column) }
                                )
                                if (onDeleteColumn != null) {
                                    DropdownMenuItem(
                                        text = { Text("Delete Column", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                        },
                                        onClick = { menuOpen = false; onDeleteColumn(column) }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                    if (summary.isCollapsedUniquePerSample && column.id !in expandedUniqueColumnIds) {
                        val collapsedSummary = summary.accessibilitySummary(columnTitle, sampleCount)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {
                                    contentDescription = collapsedSummary
                                }
                                .clickable(onClickLabel = "Expand individual sample values for $columnTitle") { onToggleExpandUnique(column.id) }
                                .padding(vertical = 6.dp)
                                .testTag("metadataColumnCollapsedRow_${column.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(summary.collapsedLabel, style = MaterialTheme.typography.bodyMedium)
                                if (summary.emptyRequiredCount > 0 || summary.invalidCount > 0) {
                                    Text(
                                        "${summary.emptyRequiredCount} required empty, ${summary.invalidCount} invalid",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFEF6C00)
                                    )
                                }
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Expand")
                        }
                    } else {
                        if (summary.isCollapsedUniquePerSample) {
                            TextButton(onClick = { onToggleExpandUnique(column.id) }) {
                                Text("Collapse ${summary.collapsedLabel}")
                            }
                        }
                        displayedGroups.forEachIndexed { index, group ->
                            val targetIndices = if (group.sampleIndices.size == sampleCount && column.modifiers.isEmpty()) {
                                null
                            } else {
                                group.sampleIndices
                            }
                            val groupDescription = buildString {
                                append("$columnTitle, ${group.displayValue}, ${group.rangeLabel}, ${group.state.label()}")
                                group.validationError?.let { append(", $it") }
                                if (!editable) append(", locked")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (group.state == MetadataCellVisualState.FILLED || group.state == MetadataCellVisualState.EMPTY_OPTIONAL) {
                                            Color.Transparent
                                        } else {
                                            group.state.fillColor()
                                        }
                                    )
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = groupDescription
                                    }
                                    .clickable(
                                        enabled = editable,
                                        onClickLabel = "Edit $columnTitle for ${group.rangeLabel}"
                                    ) { onEditGroup(column, targetIndices) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag(if (index == 0) "metadataTableListRow_${column.name}" else "metadataGroupRow_${column.name}_$index"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    group.state.icon(),
                                    contentDescription = group.state.label(),
                                    modifier = Modifier.size(18.dp),
                                    tint = group.state.displayColor()
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        group.displayValue,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (editable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        group.rangeLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    group.validationError?.let { error ->
                                        Text(
                                            error,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                if (!editable) {
                                    Icon(
                                        Icons.Outlined.Lock,
                                        contentDescription = "Locked",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (index < displayedGroups.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MetadataEditorSampleCardView(
    columns: List<MetadataColumnDto>,
    sampleCount: Int,
    sampleLabels: Map<Int, String>,
    rulesByColumnId: Map<Long, MetadataEditorColumnRules>,
    pendingByColumnId: Map<Long, MetadataPendingColumnScope>,
    conflictColumnIds: Set<Long>,
    ontologyLookup: ((String, List<String>) -> Boolean)? = null,
    needsAttentionOnly: Boolean,
    canEditColumn: (MetadataColumnDto) -> Boolean,
    onEditCell: (MetadataColumnDto, Int) -> Unit
) {
    if (sampleCount <= 0) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No samples in this table.", color = MaterialTheme.colorScheme.secondary)
        }
        return
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { sampleCount })
    val scope = rememberCoroutineScope()
    val currentSampleIndex = pagerState.currentPage + 1

    Column(modifier = Modifier.fillMaxSize().testTag("metadataSampleCardView")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) } },
                enabled = pagerState.currentPage > 0,
                modifier = Modifier.testTag("sampleCardPreviousButton")
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous sample")
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    sampleLabels[currentSampleIndex] ?: "Sample $currentSampleIndex",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Sample $currentSampleIndex of $sampleCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { scope.launch { pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(sampleCount - 1)) } },
                enabled = pagerState.currentPage < sampleCount - 1,
                modifier = Modifier.testTag("sampleCardNextButton")
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next sample")
            }
        }
        HorizontalDivider()

        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val sampleIndex = page + 1
            val rows = columns.mapNotNull { column ->
                val values = MetadataEditorEngine.resolvedValues(column, sampleCount)
                val editable = canEditColumn(column)
                val rules = rulesByColumnId[column.id] ?: MetadataEditorColumnRules.from(column)
                val eval = MetadataEditorEngine.evaluateCell(
                    value = values[sampleIndex].orEmpty(),
                    mandatory = column.mandatory,
                    hidden = column.hidden,
                    canEdit = editable,
                    isPendingSync = pendingByColumnId[column.id]?.isPending(sampleIndex) == true,
                    hasSyncConflict = column.id in conflictColumnIds,
                    rules = rules,
                    ontologyLookup = ontologyLookup
                )
                if (needsAttentionOnly && !eval.needsAttention) null else Triple(column, eval, editable)
            }

            if (rows.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (needsAttentionOnly) "No issues on this sample." else "No columns match this filter.",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(rows, key = { it.first.id }) { (column, eval, editable) ->
                        val columnTitle = column.displayName ?: column.name
                        val rowDescription = buildString {
                            append("$columnTitle, ${eval.value.trim().ifEmpty { "empty" }}, ${eval.state.label()}")
                            eval.validationError?.let { append(", $it") }
                            if (!editable) append(", locked")
                        }
                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {
                                    contentDescription = rowDescription
                                }
                                .clickable(
                                    enabled = editable,
                                    onClickLabel = "Edit $columnTitle for sample $sampleIndex"
                                ) { onEditCell(column, sampleIndex) }
                                .testTag("sampleCardRow_${column.name}_$sampleIndex"),
                            border = BorderStroke(
                                1.dp,
                                if (eval.needsAttention) eval.state.displayColor() else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    eval.state.icon(),
                                    contentDescription = eval.state.label(),
                                    tint = eval.state.displayColor(),
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        column.displayName ?: column.name,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        eval.value.trim().ifEmpty { "(Empty)" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (editable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    eval.validationError?.let { error ->
                                        Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                if (!editable) {
                                    Icon(Icons.Outlined.Lock, contentDescription = "Locked", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MetadataEditorOverviewMapView(
    columns: List<MetadataColumnDto>,
    sampleCount: Int,
    rulesByColumnId: Map<Long, MetadataEditorColumnRules>,
    pendingByColumnId: Map<Long, MetadataPendingColumnScope>,
    conflictColumnIds: Set<Long>,
    ontologyLookup: ((String, List<String>) -> Boolean)? = null,
    canEditColumn: (MetadataColumnDto) -> Boolean,
    zoomStep: Int,
    onZoomStepChange: (Int) -> Unit,
    onSelectColumn: (MetadataColumnDto) -> Unit
) {
    var accumulatedZoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(zoomStep) { accumulatedZoom = 1f }

    val zoomLabel = when (zoomStep) {
        0 -> "Colours"
        1 -> "Short values"
        else -> "Full cells"
    }
    val cellWidth = when (zoomStep) {
        0 -> 24.dp
        1 -> 76.dp
        else -> 144.dp
    }
    val cellHeight = when (zoomStep) {
        0 -> 24.dp
        1 -> 30.dp
        else -> 38.dp
    }

    Column(modifier = Modifier.fillMaxSize().testTag("metadataOverviewMapView")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Zoom: $zoomLabel",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).testTag("overviewMapZoomLabel")
            )
            IconButton(
                onClick = { onZoomStepChange((zoomStep - 1).coerceAtLeast(0)) },
                enabled = zoomStep > 0,
                modifier = Modifier.testTag("overviewMapZoomOutButton")
            ) {
                Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out")
            }
            IconButton(
                onClick = { onZoomStepChange((zoomStep + 1).coerceAtMost(2)) },
                enabled = zoomStep < 2,
                modifier = Modifier.testTag("overviewMapZoomInButton")
            ) {
                Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(
                MetadataCellVisualState.FILLED,
                MetadataCellVisualState.EMPTY_REQUIRED,
                MetadataCellVisualState.INVALID,
                MetadataCellVisualState.NOT_APPLICABLE,
                MetadataCellVisualState.LOCKED,
                MetadataCellVisualState.WAITING_TO_SYNC,
                MetadataCellVisualState.SYNC_CONFLICT
            ).forEach { state ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(state.icon(), contentDescription = null, modifier = Modifier.size(13.dp), tint = state.displayColor())
                    Text(state.label(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider()

        if (columns.isEmpty() || sampleCount <= 0) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No matching columns or samples.", color = MaterialTheme.colorScheme.secondary)
            }
            return
        }

        val overviewData = remember(columns, sampleCount, rulesByColumnId, pendingByColumnId, conflictColumnIds, ontologyLookup) {
            columns.associate { column ->
                val editable = canEditColumn(column)
                val rules = rulesByColumnId[column.id] ?: MetadataEditorColumnRules.from(column)
                val pendingScope = pendingByColumnId[column.id]
                val summary = MetadataEditorEngine.buildGroups(
                    column = column,
                    sampleCount = sampleCount,
                    canEdit = editable,
                    pendingScope = pendingScope,
                    hasSyncConflict = column.id in conflictColumnIds,
                    rules = rules,
                    ontologyLookup = ontologyLookup
                )
                val evals = MetadataEditorEngine.evaluateColumn(
                    column = column,
                    sampleCount = sampleCount,
                    canEdit = editable,
                    pendingScope = pendingScope,
                    hasSyncConflict = column.id in conflictColumnIds,
                    rules = rules,
                    ontologyLookup = ontologyLookup
                )
                column.id to (summary to evals)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(zoomStep) {
                    detectTransformGestures { _, _, zoom, _ ->
                        accumulatedZoom *= zoom
                        if (accumulatedZoom > 1.25f) {
                            onZoomStepChange((zoomStep + 1).coerceAtMost(2))
                            accumulatedZoom = 1f
                        } else if (accumulatedZoom < 0.8f) {
                            onZoomStepChange((zoomStep - 1).coerceAtLeast(0))
                            accumulatedZoom = 1f
                        }
                    }
                }
        ) {
            val hScroll = rememberScrollState()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(columns, key = { it.id }) { column ->
                    val (summary, evals) = overviewData[column.id] ?: return@items
                    val title = column.displayName ?: column.name
                    val summaryText = summary.accessibilitySummary(title, sampleCount)

                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {
                                contentDescription = summaryText
                            }
                            .clickable(onClickLabel = "Open value groups for $title") { onSelectColumn(column) }
                            .testTag("overviewMapColumn_${column.name}")
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                if (summary.needsAttention) {
                                    Icon(
                                        Icons.Outlined.Warning,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = Color(0xFFEF6C00)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(hScroll),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (sampleIndex in 1..sampleCount) {
                                    val eval = evals[sampleIndex] ?: continue
                                    OverviewCellTile(
                                        sampleIndex = sampleIndex,
                                        evaluation = eval,
                                        zoomStep = zoomStep,
                                        cellWidth = cellWidth,
                                        cellHeight = cellHeight
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewCellTile(
    sampleIndex: Int,
    evaluation: MetadataCellEvaluation,
    zoomStep: Int,
    cellWidth: androidx.compose.ui.unit.Dp,
    cellHeight: androidx.compose.ui.unit.Dp
) {
    Row(
        modifier = Modifier
            .width(cellWidth)
            .height(cellHeight)
            .clip(RoundedCornerShape(4.dp))
            .background(evaluation.state.fillColor())
            .border(1.dp, evaluation.state.displayColor().copy(alpha = 0.75f), RoundedCornerShape(4.dp))
            .padding(horizontal = if (zoomStep == 0) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (zoomStep == 0) Arrangement.Center else Arrangement.Start
    ) {
        if (zoomStep == 0) {
            Text(
                evaluation.state.shortGlyph(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = evaluation.state.displayColor()
            )
        } else {
            Icon(
                evaluation.state.icon(),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = evaluation.state.displayColor()
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                evaluation.value.trim().ifEmpty { "$sampleIndex" },
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
