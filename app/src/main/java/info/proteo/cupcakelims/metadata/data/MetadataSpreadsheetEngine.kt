package info.proteo.cupcakelims.metadata.data

data class MetadataEditableModifier(
    val samples: String,
    val value: String
)

data class MetadataEditableColumn(
    val id: String,
    val name: String,
    val displayName: String? = null,
    val type: String = "characteristics",
    val value: String? = null,
    val notApplicable: Boolean = false,
    val notAvailable: Boolean = false,
    val modifiers: List<MetadataEditableModifier> = emptyList(),
    val mandatory: Boolean = false,
    val canEdit: Boolean = true,
    val rules: MetadataEditorColumnRules = MetadataEditorColumnRules()
) {
    val title: String get() = displayName ?: name

    fun resolvedValues(sampleCount: Int): Map<Int, String> {
        if (sampleCount <= 0) return emptyMap()
        val defaultValue = when {
            !value.isNullOrEmpty() -> value
            notApplicable -> "not applicable"
            notAvailable -> "not available"
            else -> ""
        }
        val overrides = mutableMapOf<Int, String>()
        for (modifier in modifiers) {
            for (index in MetadataSpreadsheetEngine.parseSampleRangeText(modifier.samples)) {
                overrides.putIfAbsent(index, modifier.value)
            }
        }
        return (1..sampleCount).associateWith { overrides[it] ?: defaultValue }
    }
}

data class MetadataCellCoord(
    val columnIndex: Int,
    val sampleIndex: Int
)

data class MetadataCellRange(
    val anchor: MetadataCellCoord,
    val focus: MetadataCellCoord
) {
    val columnRange: IntRange
        get() = minOf(anchor.columnIndex, focus.columnIndex)..maxOf(anchor.columnIndex, focus.columnIndex)

    val sampleRange: IntRange
        get() = minOf(anchor.sampleIndex, focus.sampleIndex)..maxOf(anchor.sampleIndex, focus.sampleIndex)

    val isSingleCell: Boolean
        get() = anchor == focus

    val cellCount: Int
        get() = (columnRange.last - columnRange.first + 1) * (sampleRange.last - sampleRange.first + 1)

    fun contains(columnIndex: Int, sampleIndex: Int): Boolean =
        columnIndex in columnRange && sampleIndex in sampleRange

    fun extended(to: MetadataCellCoord): MetadataCellRange = MetadataCellRange(anchor = anchor, focus = to)
}

data class MetadataSampleCellChange(
    val sampleIndex: Int,
    val value: String
)

data class MetadataColumnPatch(
    val columnKey: String,
    val before: List<MetadataSampleCellChange>,
    val after: List<MetadataSampleCellChange>
) {
    val hasChanges: Boolean
        get() = before != after
}

data class MetadataEditTransaction(
    val label: String,
    val patches: List<MetadataColumnPatch>
)

sealed interface MetadataColumnApplyOutcome {
    data class Applied(val queuedOffline: Boolean = false) : MetadataColumnApplyOutcome
    data class Failed(val message: String) : MetadataColumnApplyOutcome
}

interface MetadataSpreadsheetEditBackend {
    fun loadColumns(): List<MetadataEditableColumn>
    val sampleCount: Int
    suspend fun applySampleChanges(
        columnKey: String,
        changes: List<MetadataSampleCellChange>
    ): MetadataColumnApplyOutcome
    suspend fun save(): String?
}

data class MetadataSpreadsheetSessionState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val isApplying: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class MetadataSpreadsheetSession(
    private val maxUndoEntries: Int = 50,
    private val onStateChanged: ((MetadataSpreadsheetSessionState) -> Unit)? = null
) {
    private val undoStack = MetadataEditorUndoStack(maxUndoEntries)
    var state: MetadataSpreadsheetSessionState = MetadataSpreadsheetSessionState()
        private set

    private fun updateState(transform: (MetadataSpreadsheetSessionState) -> MetadataSpreadsheetSessionState) {
        state = transform(state).copy(
            canUndo = undoStack.canUndo,
            canRedo = undoStack.canRedo,
            undoLabel = undoStack.undoLabel,
            redoLabel = undoStack.redoLabel
        )
        onStateChanged?.invoke(state)
    }

    fun setStatusMessage(message: String?) {
        updateState { it.copy(statusMessage = message) }
    }

    fun clearErrorMessage() {
        updateState { it.copy(errorMessage = null) }
    }

    fun recordExternalEdit(label: String, patches: List<MetadataColumnPatch>) {
        undoStack.record(MetadataEditTransaction(label = label, patches = patches))
        updateState { it }
    }

    fun exportTsv(range: MetadataCellRange?, backend: MetadataSpreadsheetEditBackend): Pair<String, Int>? {
        val cols = backend.loadColumns()
        val count = backend.sampleCount
        if (cols.isEmpty() || count <= 0) return null
        val targetRange = range ?: MetadataCellRange(
            MetadataCellCoord(0, 1),
            MetadataCellCoord(cols.lastIndex, count)
        )
        val tsv = MetadataSpreadsheetEngine.exportTsv(cols, count, targetRange)
        updateState { it.copy(statusMessage = "Copied ${targetRange.cellCount} cell(s) as TSV") }
        return tsv to targetRange.cellCount
    }

    suspend fun fillDown(range: MetadataCellRange, backend: MetadataSpreadsheetEditBackend): Boolean {
        val patches = MetadataSpreadsheetEngine.computeFillDown(
            columns = backend.loadColumns(),
            sampleCount = backend.sampleCount,
            range = range
        )
        if (patches.isEmpty()) {
            val msg = if (range.sampleRange.first == range.sampleRange.last && range.sampleRange.first <= 1) {
                "Nothing above to fill down"
            } else {
                "Nothing to fill down"
            }
            updateState { it.copy(statusMessage = msg) }
            return false
        }
        return applyPatches(patches, label = "Fill Down", recordUndo = true, backend = backend)
    }

    suspend fun fillSeries(
        range: MetadataCellRange,
        config: MetadataFillSeriesConfig,
        backend: MetadataSpreadsheetEditBackend
    ): Boolean {
        val patches = MetadataSpreadsheetEngine.computeFillSeries(
            columns = backend.loadColumns(),
            sampleCount = backend.sampleCount,
            range = range,
            config = config
        )
        if (patches.isEmpty()) {
            updateState { it.copy(statusMessage = "No cells changed") }
            return false
        }
        return applyPatches(patches, label = "Fill Series", recordUndo = true, backend = backend)
    }

    suspend fun clearRange(range: MetadataCellRange, backend: MetadataSpreadsheetEditBackend): Boolean {
        val patches = MetadataSpreadsheetEngine.computeClearRange(
            columns = backend.loadColumns(),
            sampleCount = backend.sampleCount,
            range = range
        )
        if (patches.isEmpty()) {
            updateState { it.copy(statusMessage = "Selected cells already empty") }
            return false
        }
        return applyPatches(patches, label = "Clear Range", recordUndo = true, backend = backend)
    }

    suspend fun undo(backend: MetadataSpreadsheetEditBackend): Boolean {
        val tx = undoStack.peekUndo() ?: return false
        val reversed = tx.patches.map { MetadataColumnPatch(it.columnKey, before = it.after, after = it.before) }
        val applied = applyPatches(reversed, label = "Undo ${tx.label}", recordUndo = false, backend = backend)
        if (applied) {
            undoStack.popUndo()
            updateState { it }
        }
        return applied
    }

    suspend fun redo(backend: MetadataSpreadsheetEditBackend): Boolean {
        val tx = undoStack.peekRedo() ?: return false
        val applied = applyPatches(tx.patches, label = "Redo ${tx.label}", recordUndo = false, backend = backend)
        if (applied) {
            undoStack.popRedo()
            updateState { it }
        }
        return applied
    }

    suspend fun applyPatches(
        patches: List<MetadataColumnPatch>,
        label: String,
        recordUndo: Boolean,
        backend: MetadataSpreadsheetEditBackend
    ): Boolean {
        val nonEmpty = patches.filter { it.hasChanges }
        if (nonEmpty.isEmpty()) return false
        updateState { it.copy(isApplying = true, errorMessage = null) }

        val applied = mutableListOf<MetadataColumnPatch>()
        var changedCells = 0
        var queuedOffline = false
        var lastError: String? = null

        for (patch in nonEmpty) {
            when (val outcome = backend.applySampleChanges(patch.columnKey, patch.after)) {
                is MetadataColumnApplyOutcome.Applied -> {
                    applied += patch
                    changedCells += patch.after.size
                    if (outcome.queuedOffline) queuedOffline = true
                }
                is MetadataColumnApplyOutcome.Failed -> {
                    lastError = outcome.message
                }
            }
        }

        if (applied.isNotEmpty()) {
            val saveError = backend.save()
            if (saveError != null) lastError = saveError
            if (recordUndo) {
                undoStack.record(MetadataEditTransaction(label = label, patches = applied))
            }
        }

        val status = if (changedCells > 0) {
            if (queuedOffline) "$label: $changedCells cell(s) queued for sync"
            else "$label: $changedCells cell(s) updated"
        } else {
            state.statusMessage
        }

        updateState {
            it.copy(
                isApplying = false,
                statusMessage = status,
                errorMessage = lastError
            )
        }
        return applied.isNotEmpty()
    }
}

class MetadataEditorUndoStack(private val maxEntries: Int = 50) {
    private val undoList = ArrayDeque<MetadataEditTransaction>()
    private val redoList = ArrayDeque<MetadataEditTransaction>()

    val canUndo: Boolean get() = undoList.isNotEmpty()
    val canRedo: Boolean get() = redoList.isNotEmpty()
    val undoLabel: String? get() = undoList.lastOrNull()?.label
    val redoLabel: String? get() = redoList.lastOrNull()?.label
    val undoCount: Int get() = undoList.size

    fun record(transaction: MetadataEditTransaction) {
        val nonEmpty = transaction.patches.filter { it.hasChanges }
        if (nonEmpty.isEmpty()) return
        undoList.addLast(MetadataEditTransaction(transaction.label, nonEmpty))
        while (undoList.size > maxEntries) {
            undoList.removeFirst()
        }
        redoList.clear()
    }

    fun peekUndo(): MetadataEditTransaction? = undoList.lastOrNull()

    fun peekRedo(): MetadataEditTransaction? = redoList.lastOrNull()

    fun popUndo(): MetadataEditTransaction? {
        val last = undoList.removeLastOrNull() ?: return null
        redoList.addLast(last)
        return last
    }

    fun popRedo(): MetadataEditTransaction? {
        val last = redoList.removeLastOrNull() ?: return null
        undoList.addLast(last)
        return last
    }
}

data class MetadataFillSeriesConfig(
    val template: String = "sample {n}",
    val startNumber: Int = 1,
    val step: Int = 1,
    val zeroPadWidth: Int = 0
) {
    val usesSampleIndex: Boolean get() = SAMPLE_INDEX_TOKENS.any { it in template }

    fun valueAtOffset(offset: Int, sampleIndex: Int = offset + 1): String {
        val formatted = pad(startNumber + offset * step)
        if (usesSampleIndex) {
            val sample = pad(sampleIndex)
            return SAMPLE_INDEX_TOKENS.fold(template) { text, token -> text.replace(token, sample) }.replace("{n}", formatted)
        }
        if ("{n}" in template) return template.replace("{n}", formatted)
        if (template.isEmpty()) return formatted
        return "$template$formatted"
    }

    private fun pad(number: Int): String =
        if (zeroPadWidth > 1) number.toString().padStart(zeroPadWidth, '0') else number.toString()

    companion object {
        val SAMPLE_INDEX_TOKENS = listOf("{sample_index}", "{index}")
        private val trailingNumberRegex = Regex("""^(.*?)(\d+)$""")

        fun inferred(seedValue: String): MetadataFillSeriesConfig {
            val trimmed = seedValue.trim()
            if (trimmed.isEmpty()) return MetadataFillSeriesConfig()
            val match = trailingNumberRegex.matchEntire(trimmed)
            if (match != null) {
                val prefix = match.groupValues[1]
                val digits = match.groupValues[2]
                val start = digits.toIntOrNull() ?: 1
                val pad = if (digits.startsWith("0") && digits.length > 1) digits.length else 0
                return MetadataFillSeriesConfig(template = "$prefix{n}", startNumber = start, step = 1, zeroPadWidth = pad)
            }
            return MetadataFillSeriesConfig(template = "$trimmed {n}", startNumber = 1, step = 1, zeroPadWidth = 0)
        }
    }
}

data class TsvPastePreviewCell(
    val id: String,
    val columnKey: String,
    val columnName: String,
    val sampleIndex: Int,
    val oldValue: String,
    val newValue: String,
    val isLocked: Boolean,
    val validationError: String?
) {
    val isFlagged: Boolean
        get() = !isLocked && validationError != null
}

data class TsvPastePreview(
    val cells: List<TsvPastePreviewCell>,
    val truncatedRowCount: Int,
    val truncatedColumnCount: Int
) {
    val editableCellCount: Int get() = cells.count { !it.isLocked }
    val flaggedCellCount: Int get() = cells.count { it.isFlagged }
    val validEditableCellCount: Int get() = cells.count { !it.isLocked && it.validationError == null }
    val skippedLockedCount: Int get() = cells.count { it.isLocked }

    fun patches(includeFlagged: Boolean): List<MetadataColumnPatch> {
        val order = mutableListOf<String>()
        val beforeByCol = mutableMapOf<String, MutableList<MetadataSampleCellChange>>()
        val afterByCol = mutableMapOf<String, MutableList<MetadataSampleCellChange>>()

        for (cell in cells) {
            if (cell.isLocked) continue
            if (!includeFlagged && cell.validationError != null) continue
            val before = beforeByCol.getOrPut(cell.columnKey) {
                order += cell.columnKey
                mutableListOf()
            }
            val after = afterByCol.getOrPut(cell.columnKey) { mutableListOf() }
            before += MetadataSampleCellChange(cell.sampleIndex, cell.oldValue)
            after += MetadataSampleCellChange(cell.sampleIndex, cell.newValue)
        }

        return order.mapNotNull { colKey ->
            val patch = MetadataColumnPatch(
                columnKey = colKey,
                before = beforeByCol[colKey].orEmpty(),
                after = afterByCol[colKey].orEmpty()
            )
            if (patch.hasChanges) patch else null
        }
    }
}

enum class MetadataFindReplaceScope(val label: String) {
    CURRENT_COLUMN("Current Column"),
    WHOLE_TABLE("Whole Table")
}

data class MetadataFindReplaceMatch(
    val id: String,
    val columnKey: String,
    val columnName: String,
    val sampleIndex: Int,
    val oldValue: String,
    val newValue: String
)

data class MetadataFindReplacePreview(
    val matches: List<MetadataFindReplaceMatch>,
    val skippedLockedCount: Int
) {
    val affectedColumnCount: Int get() = matches.map { it.columnKey }.distinct().size

    fun patches(): List<MetadataColumnPatch> {
        val order = mutableListOf<String>()
        val beforeByCol = mutableMapOf<String, MutableList<MetadataSampleCellChange>>()
        val afterByCol = mutableMapOf<String, MutableList<MetadataSampleCellChange>>()

        for (match in matches) {
            val before = beforeByCol.getOrPut(match.columnKey) {
                order += match.columnKey
                mutableListOf()
            }
            val after = afterByCol.getOrPut(match.columnKey) { mutableListOf() }
            before += MetadataSampleCellChange(match.sampleIndex, match.oldValue)
            after += MetadataSampleCellChange(match.sampleIndex, match.newValue)
        }

        return order.mapNotNull { colKey ->
            val patch = MetadataColumnPatch(
                columnKey = colKey,
                before = beforeByCol[colKey].orEmpty(),
                after = afterByCol[colKey].orEmpty()
            )
            if (patch.hasChanges) patch else null
        }
    }
}

enum class MetadataKeyboardDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    TAB_FORWARD,
    TAB_BACKWARD
}

object MetadataSpreadsheetEngine {
    fun <T> remapRange(range: MetadataCellRange?, oldIds: List<T>, newIds: List<T>): MetadataCellRange? {
        if (range == null || oldIds == newIds) return range
        fun remap(coord: MetadataCellCoord): MetadataCellCoord? {
            val id = oldIds.getOrNull(coord.columnIndex) ?: return null
            val newIndex = newIds.indexOf(id).takeIf { it >= 0 } ?: return null
            return coord.copy(columnIndex = newIndex)
        }
        val anchor = remap(range.anchor) ?: return null
        val focus = remap(range.focus) ?: return null
        val remapped = range.copy(anchor = anchor, focus = focus)
        val oldSpan = range.columnRange.last - range.columnRange.first
        val newSpan = remapped.columnRange.last - remapped.columnRange.first
        return if (oldSpan == newSpan) remapped else null
    }

    fun parseSampleRangeText(raw: String): List<Int> {
        val indices = mutableListOf<Int>()
        val seen = mutableSetOf<Int>()
        for (part in raw.split(",")) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val dashIdx = trimmed.indexOf('-')
            if (dashIdx >= 0) {
                val start = trimmed.substring(0, dashIdx).trim().toIntOrNull()
                val end = trimmed.substring(dashIdx + 1).trim().toIntOrNull()
                if (start != null && end != null && start <= end) {
                    for (idx in start..end) {
                        if (seen.add(idx)) indices += idx
                    }
                }
            } else {
                val idx = trimmed.toIntOrNull()
                if (idx != null && seen.add(idx)) indices += idx
            }
        }
        return indices
    }

    fun compactSampleRangeText(indices: List<Int>): String {
        val sorted = indices.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val segments = mutableListOf<String>()
        var start = sorted[0]
        var prev = sorted[0]
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            if (current == prev + 1) {
                prev = current
            } else {
                segments += if (start == prev) "$start" else "$start-$prev"
                start = current
                prev = current
            }
        }
        segments += if (start == prev) "$start" else "$start-$prev"
        return segments.joinToString(",")
    }

    fun applyChangesToModifiers(
        existing: List<MetadataEditableModifier>,
        changes: List<MetadataSampleCellChange>
    ): List<MetadataEditableModifier> {
        val targetSet = changes.map { it.sampleIndex }.toSet()
        val byValue = linkedMapOf<String, MutableList<Int>>()

        for (modifier in existing) {
            val remaining = parseSampleRangeText(modifier.samples).filterNot { it in targetSet }
            if (remaining.isNotEmpty()) {
                byValue.getOrPut(modifier.value) { mutableListOf() }.addAll(remaining)
            }
        }

        for (change in changes) {
            byValue.getOrPut(change.value) { mutableListOf() }.add(change.sampleIndex)
        }

        return byValue.entries.mapNotNull { (value, indices) ->
            if (indices.isEmpty()) null else MetadataEditableModifier(compactSampleRangeText(indices), value)
        }
    }

    fun moveSelection(
        current: MetadataCellRange?,
        direction: MetadataKeyboardDirection,
        extendSelection: Boolean,
        columnCount: Int,
        sampleCount: Int
    ): MetadataCellRange? {
        if (columnCount <= 0 || sampleCount <= 0) return null
        val start = current ?: MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(0, 1))
        val f = start.focus
        val next = when (direction) {
            MetadataKeyboardDirection.UP -> MetadataCellCoord(f.columnIndex, (f.sampleIndex - 1).coerceAtLeast(1))
            MetadataKeyboardDirection.DOWN -> MetadataCellCoord(f.columnIndex, (f.sampleIndex + 1).coerceAtMost(sampleCount))
            MetadataKeyboardDirection.LEFT -> MetadataCellCoord((f.columnIndex - 1).coerceAtLeast(0), f.sampleIndex)
            MetadataKeyboardDirection.RIGHT -> MetadataCellCoord((f.columnIndex + 1).coerceAtMost(columnCount - 1), f.sampleIndex)
            MetadataKeyboardDirection.TAB_FORWARD -> when {
                f.columnIndex + 1 < columnCount -> MetadataCellCoord(f.columnIndex + 1, f.sampleIndex)
                f.sampleIndex + 1 <= sampleCount -> MetadataCellCoord(0, f.sampleIndex + 1)
                else -> f
            }
            MetadataKeyboardDirection.TAB_BACKWARD -> when {
                f.columnIndex > 0 -> MetadataCellCoord(f.columnIndex - 1, f.sampleIndex)
                f.sampleIndex > 1 -> MetadataCellCoord(columnCount - 1, f.sampleIndex - 1)
                else -> f
            }
        }
        return if (extendSelection && direction != MetadataKeyboardDirection.TAB_FORWARD && direction != MetadataKeyboardDirection.TAB_BACKWARD) {
            MetadataCellRange(start.anchor, next)
        } else {
            MetadataCellRange(next, next)
        }
    }

    fun computeFillDown(
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        range: MetadataCellRange
    ): List<MetadataColumnPatch> {
        if (sampleCount <= 0) return emptyList()
        val startSample = range.sampleRange.first.coerceIn(1, sampleCount)
        val endSample = range.sampleRange.last.coerceIn(startSample, sampleCount)
        val isSingleRow = startSample == endSample
        if (isSingleRow && startSample <= 1) return emptyList()

        val patches = mutableListOf<MetadataColumnPatch>()
        for (colIdx in range.columnRange) {
            val column = columns.getOrNull(colIdx) ?: continue
            if (!column.canEdit) continue
            val resolved = column.resolvedValues(sampleCount)
            val before = mutableListOf<MetadataSampleCellChange>()
            val after = mutableListOf<MetadataSampleCellChange>()
            if (isSingleRow) {
                val sourceVal = resolved[startSample - 1].orEmpty()
                val oldVal = resolved[startSample].orEmpty()
                if (oldVal != sourceVal) {
                    before += MetadataSampleCellChange(startSample, oldVal)
                    after += MetadataSampleCellChange(startSample, sourceVal)
                }
            } else {
                val seed = resolved[startSample].orEmpty()
                for (sampleIdx in (startSample + 1)..endSample) {
                    val oldVal = resolved[sampleIdx].orEmpty()
                    if (oldVal != seed) {
                        before += MetadataSampleCellChange(sampleIdx, oldVal)
                        after += MetadataSampleCellChange(sampleIdx, seed)
                    }
                }
            }
            if (after.isNotEmpty()) {
                patches += MetadataColumnPatch(column.id, before, after)
            }
        }
        return patches
    }

    fun computeFillSeries(
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        range: MetadataCellRange,
        config: MetadataFillSeriesConfig
    ): List<MetadataColumnPatch> {
        if (sampleCount <= 0) return emptyList()
        val startSample = range.sampleRange.first.coerceIn(1, sampleCount)
        val endSample = if (range.sampleRange.first == range.sampleRange.last) {
            sampleCount
        } else {
            range.sampleRange.last.coerceIn(startSample, sampleCount)
        }

        val patches = mutableListOf<MetadataColumnPatch>()
        for (colIdx in range.columnRange) {
            val column = columns.getOrNull(colIdx) ?: continue
            if (!column.canEdit) continue
            val resolved = column.resolvedValues(sampleCount)
            val before = mutableListOf<MetadataSampleCellChange>()
            val after = mutableListOf<MetadataSampleCellChange>()
            var offset = 0
            for (sampleIdx in startSample..endSample) {
                val newVal = config.valueAtOffset(offset++, sampleIdx)
                val oldVal = resolved[sampleIdx].orEmpty()
                if (oldVal != newVal) {
                    before += MetadataSampleCellChange(sampleIdx, oldVal)
                    after += MetadataSampleCellChange(sampleIdx, newVal)
                }
            }
            if (after.isNotEmpty()) {
                patches += MetadataColumnPatch(column.id, before, after)
            }
        }
        return patches
    }

    fun computeClearRange(
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        range: MetadataCellRange
    ): List<MetadataColumnPatch> {
        if (sampleCount <= 0) return emptyList()
        val startSample = range.sampleRange.first.coerceIn(1, sampleCount)
        val endSample = range.sampleRange.last.coerceIn(startSample, sampleCount)

        val patches = mutableListOf<MetadataColumnPatch>()
        for (colIdx in range.columnRange) {
            val column = columns.getOrNull(colIdx) ?: continue
            if (!column.canEdit) continue
            val resolved = column.resolvedValues(sampleCount)
            val before = mutableListOf<MetadataSampleCellChange>()
            val after = mutableListOf<MetadataSampleCellChange>()
            for (sampleIdx in startSample..endSample) {
                val oldVal = resolved[sampleIdx].orEmpty()
                if (oldVal.isNotEmpty()) {
                    before += MetadataSampleCellChange(sampleIdx, oldVal)
                    after += MetadataSampleCellChange(sampleIdx, "")
                }
            }
            if (after.isNotEmpty()) {
                patches += MetadataColumnPatch(column.id, before, after)
            }
        }
        return patches
    }

    fun exportTsv(
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        range: MetadataCellRange
    ): String {
        if (sampleCount <= 0 || columns.isEmpty()) return ""
        val colIndices = range.columnRange.filter { it in columns.indices }
        if (colIndices.isEmpty()) return ""
        val startSample = range.sampleRange.first.coerceIn(1, sampleCount)
        val endSample = range.sampleRange.last.coerceIn(startSample, sampleCount)
        val resolvedByCol = colIndices.associateWith { idx ->
            columns[idx].resolvedValues(sampleCount)
        }
        return (startSample..endSample).joinToString("\n") { sampleIdx ->
            colIndices.joinToString("\t") { colIdx ->
                escapeTsvField(resolvedByCol[colIdx]?.get(sampleIdx).orEmpty())
            }
        }
    }

    fun parseTsv(raw: String): List<List<String>> {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        if (normalized.isEmpty()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < normalized.length && normalized[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when {
                    ch == '"' && field.isEmpty() -> inQuotes = true
                    ch == '\t' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                    }
                    ch == '\n' -> {
                        currentRow += field.toString()
                        rows += currentRow
                        currentRow = mutableListOf()
                        field.setLength(0)
                    }
                    else -> field.append(ch)
                }
            }
            i += 1
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow
        }
        return rows
    }

    fun previewTsvPaste(
        rawTsv: String,
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        startCoord: MetadataCellCoord,
        ontologyLookup: ((String, List<String>) -> Boolean)? = null
    ): TsvPastePreview {
        val matrix = parseTsv(rawTsv)
        if (matrix.isEmpty() || sampleCount <= 0 || columns.isEmpty()) {
            return TsvPastePreview(emptyList(), 0, 0)
        }
        val maxCols = matrix.maxOfOrNull { it.size } ?: 0
        val truncatedRows = ((startCoord.sampleIndex + matrix.size - 1) - sampleCount).coerceAtLeast(0)
        val truncatedCols = ((startCoord.columnIndex + maxCols) - columns.size).coerceAtLeast(0)
        val resolvedCache = columns.associate { it.id to it.resolvedValues(sampleCount) }

        val cells = mutableListOf<TsvPastePreviewCell>()
        for ((rowOffset, row) in matrix.withIndex()) {
            val targetSample = startCoord.sampleIndex + rowOffset
            if (targetSample !in 1..sampleCount) continue
            for ((colOffset, newValue) in row.withIndex()) {
                val targetColIdx = startCoord.columnIndex + colOffset
                val column = columns.getOrNull(targetColIdx) ?: continue
                val oldValue = resolvedCache[column.id]?.get(targetSample).orEmpty()
                val validationError = if (column.canEdit) {
                    MetadataEditorEngine.validateValue(newValue, column.rules, ontologyLookup)
                } else {
                    null
                }
                cells += TsvPastePreviewCell(
                    id = "${column.id}_$targetSample",
                    columnKey = column.id,
                    columnName = column.title,
                    sampleIndex = targetSample,
                    oldValue = oldValue,
                    newValue = newValue,
                    isLocked = !column.canEdit,
                    validationError = validationError
                )
            }
        }
        return TsvPastePreview(cells, truncatedRows, truncatedCols)
    }

    fun previewFindReplace(
        columns: List<MetadataEditableColumn>,
        sampleCount: Int,
        scope: MetadataFindReplaceScope,
        currentColumnKey: String?,
        findText: String,
        replaceText: String,
        caseSensitive: Boolean,
        wholeCell: Boolean
    ): MetadataFindReplacePreview {
        if (findText.isEmpty() || sampleCount <= 0) {
            return MetadataFindReplacePreview(emptyList(), 0)
        }
        val targetColumns = when (scope) {
            MetadataFindReplaceScope.CURRENT_COLUMN ->
                columns.filter { it.id == currentColumnKey }
            MetadataFindReplaceScope.WHOLE_TABLE ->
                columns
        }

        val matches = mutableListOf<MetadataFindReplaceMatch>()
        var skippedLocked = 0

        for (column in targetColumns) {
            val resolved = column.resolvedValues(sampleCount)
            for (sampleIdx in 1..sampleCount) {
                val oldVal = resolved[sampleIdx].orEmpty()
                val newVal = if (wholeCell) {
                    val matched = oldVal.equals(findText, ignoreCase = !caseSensitive)
                    if (matched) replaceText else null
                } else {
                    if (oldVal.contains(findText, ignoreCase = !caseSensitive)) {
                        oldVal.replace(findText, replaceText, ignoreCase = !caseSensitive)
                    } else {
                        null
                    }
                }
                if (newVal != null && newVal != oldVal) {
                    if (column.canEdit) {
                        matches += MetadataFindReplaceMatch(
                            id = "${column.id}_$sampleIdx",
                            columnKey = column.id,
                            columnName = column.title,
                            sampleIndex = sampleIdx,
                            oldValue = oldVal,
                            newValue = newVal
                        )
                    } else {
                        skippedLocked += 1
                    }
                }
            }
        }
        return MetadataFindReplacePreview(matches, skippedLocked)
    }

    private fun escapeTsvField(value: String): String =
        if ('\t' in value || '\n' in value || '\r' in value || '"' in value) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
}
