package info.proteo.cupcakelims.metadata.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemorySdrfSpreadsheetBackend(
    initialColumns: List<MetadataEditableColumn>,
    override val sampleCount: Int
) : MetadataSpreadsheetEditBackend {
    private val storedColumns = initialColumns.toMutableList()
    var saveCallCount = 0
        private set
    var failAll = false

    override fun loadColumns(): List<MetadataEditableColumn> = storedColumns.toList()

    override suspend fun applySampleChanges(
        columnKey: String,
        changes: List<MetadataSampleCellChange>
    ): MetadataColumnApplyOutcome {
        if (failAll) return MetadataColumnApplyOutcome.Failed("Offline store unavailable")
        val idx = storedColumns.indexOfFirst { it.id == columnKey }
        if (idx < 0) return MetadataColumnApplyOutcome.Failed("Unknown column")
        val col = storedColumns[idx]
        if (!col.canEdit) return MetadataColumnApplyOutcome.Failed("Locked column")
        val updatedModifiers = MetadataSpreadsheetEngine.applyChangesToModifiers(col.modifiers, changes)
        storedColumns[idx] = col.copy(modifiers = updatedModifiers)
        return MetadataColumnApplyOutcome.Applied(queuedOffline = false)
    }

    override suspend fun save(): String? {
        saveCallCount += 1
        return null
    }
}

class MetadataSpreadsheetEngineTest {
    @Test
    fun fillDownFillSeriesAndClearRangeRespectEditableColumns() {
        val organism = MetadataEditableColumn(
            id = "col-organism",
            name = "characteristics[organism]",
            value = "",
            modifiers = listOf(MetadataEditableModifier(samples = "1", value = "Homo sapiens")),
            canEdit = true
        )
        val sampleName = MetadataEditableColumn(
            id = "col-sample",
            name = "source name",
            value = "",
            modifiers = listOf(MetadataEditableModifier(samples = "1", value = "sample 01")),
            canEdit = true
        )
        val locked = MetadataEditableColumn(
            id = "col-locked",
            name = "comment[instrument]",
            value = "Orbitrap",
            canEdit = false
        )
        val columns = listOf(organism, sampleName, locked)

        val fillDownPatches = MetadataSpreadsheetEngine.computeFillDown(
            columns = columns,
            sampleCount = 4,
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(2, 4))
        )
        assertEquals(listOf("col-organism", "col-sample"), fillDownPatches.map { it.columnKey })
        assertEquals(
            listOf(
                MetadataSampleCellChange(2, "Homo sapiens"),
                MetadataSampleCellChange(3, "Homo sapiens"),
                MetadataSampleCellChange(4, "Homo sapiens")
            ),
            fillDownPatches[0].after
        )

        val singleRowOne = MetadataSpreadsheetEngine.computeFillDown(
            columns = columns,
            sampleCount = 4,
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(0, 1))
        )
        assertTrue(singleRowOne.isEmpty())

        val singleRowTwo = MetadataSpreadsheetEngine.computeFillDown(
            columns = columns,
            sampleCount = 4,
            range = MetadataCellRange(MetadataCellCoord(0, 2), MetadataCellCoord(0, 2))
        )
        assertEquals(1, singleRowTwo.size)
        assertEquals(listOf(MetadataSampleCellChange(2, "Homo sapiens")), singleRowTwo[0].after)

        val inferred = MetadataFillSeriesConfig.inferred("sample 01")
        assertEquals("sample {n}", inferred.template)
        assertEquals(1, inferred.startNumber)
        assertEquals(2, inferred.zeroPadWidth)

        val seriesPatches = MetadataSpreadsheetEngine.computeFillSeries(
            columns = columns,
            sampleCount = 4,
            range = MetadataCellRange(MetadataCellCoord(1, 1), MetadataCellCoord(1, 3)),
            config = inferred
        )
        assertEquals(1, seriesPatches.size)
        assertEquals(
            listOf(
                MetadataSampleCellChange(2, "sample 02"),
                MetadataSampleCellChange(3, "sample 03")
            ),
            seriesPatches[0].after
        )

        val clearPatches = MetadataSpreadsheetEngine.computeClearRange(
            columns = columns,
            sampleCount = 4,
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(2, 2))
        )
        assertEquals(listOf("col-organism", "col-sample"), clearPatches.map { it.columnKey })
        assertEquals(listOf(MetadataSampleCellChange(1, "")), clearPatches[0].after)
    }

    @Test
    fun copyAndPasteTsvFlagsInvalidValuesAndSkipsLockedCells() {
        val organism = MetadataEditableColumn(
            id = "col-organism",
            name = "characteristics[organism]",
            value = "Homo sapiens",
            canEdit = true,
            rules = MetadataEditorColumnRules(ontologyType = "species")
        )
        val temp = MetadataEditableColumn(
            id = "col-temp",
            name = "characteristics[temperature]",
            value = "37 C",
            canEdit = true,
            rules = MetadataEditorColumnRules(inputType = "number_with_unit", units = listOf("C", "K"))
        )
        val locked = MetadataEditableColumn(
            id = "col-locked",
            name = "comment[instrument]",
            value = "Orbitrap",
            canEdit = false
        )
        val columns = listOf(organism, temp, locked)

        val exported = MetadataSpreadsheetEngine.exportTsv(
            columns = columns,
            sampleCount = 2,
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(1, 2))
        )
        assertEquals("Homo sapiens\t37 C\nHomo sapiens\t37 C", exported)

        val pasted = "Mus musculus\t25 C\tIgnoredLocked\nUnknownBeast\t99 F\tIgnoredLocked\nExtraRow\t10 C\tExtra"
        val preview = MetadataSpreadsheetEngine.previewTsvPaste(
            rawTsv = pasted,
            columns = columns,
            sampleCount = 2,
            startCoord = MetadataCellCoord(0, 1),
            ontologyLookup = { value, _ -> value == "Mus musculus" || value == "Homo sapiens" }
        )

        assertEquals(1, preview.truncatedRowCount)
        assertEquals(0, preview.truncatedColumnCount)
        assertEquals(4, preview.editableCellCount)
        assertEquals(2, preview.skippedLockedCount)
        assertEquals(2, preview.flaggedCellCount)
        assertEquals(2, preview.validEditableCellCount)

        val validOnly = preview.patches(includeFlagged = false)
        assertEquals(2, validOnly.size)
        assertEquals(listOf(MetadataSampleCellChange(1, "Mus musculus")), validOnly[0].after)
        assertEquals(listOf(MetadataSampleCellChange(1, "25 C")), validOnly[1].after)

        val all = preview.patches(includeFlagged = true)
        assertEquals(2, all.size)
        assertEquals(2, all[0].after.size)
        assertEquals(2, all[1].after.size)
    }

    @Test
    fun findReplaceUndoRedoAndKeyboardNavigationWorkCleanly() {
        val colA = MetadataEditableColumn(
            id = "col-a",
            name = "characteristics[tissue]",
            value = "liver control",
            modifiers = listOf(MetadataEditableModifier(samples = "2", value = "brain control")),
            canEdit = true
        )
        val colB = MetadataEditableColumn(
            id = "col-b",
            name = "comment[note]",
            value = "control batch",
            canEdit = true
        )
        val locked = MetadataEditableColumn(
            id = "col-locked",
            name = "comment[staff]",
            value = "control secret",
            canEdit = false
        )
        val columns = listOf(colA, colB, locked)

        val columnOnly = MetadataSpreadsheetEngine.previewFindReplace(
            columns = columns,
            sampleCount = 2,
            scope = MetadataFindReplaceScope.CURRENT_COLUMN,
            currentColumnKey = "col-a",
            findText = "control",
            replaceText = "treated",
            caseSensitive = false,
            wholeCell = false
        )
        assertEquals(2, columnOnly.matches.size)
        assertEquals(1, columnOnly.affectedColumnCount)

        val wholeTable = MetadataSpreadsheetEngine.previewFindReplace(
            columns = columns,
            sampleCount = 2,
            scope = MetadataFindReplaceScope.WHOLE_TABLE,
            currentColumnKey = "col-a",
            findText = "control",
            replaceText = "treated",
            caseSensitive = false,
            wholeCell = false
        )
        assertEquals(4, wholeTable.matches.size)
        assertEquals(2, wholeTable.affectedColumnCount)
        assertEquals(2, wholeTable.skippedLockedCount)

        val stack = MetadataEditorUndoStack(maxEntries = 2)
        val p1 = MetadataColumnPatch("col-a", listOf(MetadataSampleCellChange(1, "a")), listOf(MetadataSampleCellChange(1, "b")))
        val p2 = MetadataColumnPatch("col-a", listOf(MetadataSampleCellChange(1, "b")), listOf(MetadataSampleCellChange(1, "c")))
        val p3 = MetadataColumnPatch("col-a", listOf(MetadataSampleCellChange(1, "c")), listOf(MetadataSampleCellChange(1, "d")))
        stack.record(MetadataEditTransaction("Edit 1", listOf(p1)))
        stack.record(MetadataEditTransaction("Edit 2", listOf(p2)))
        stack.record(MetadataEditTransaction("Edit 3", listOf(p3)))
        assertEquals("Edit 3", stack.undoLabel)
        assertEquals("Edit 3", stack.popUndo()?.label)
        assertTrue(stack.canRedo)
        assertEquals("Edit 3", stack.popRedo()?.label)
        assertFalse(stack.canRedo)

        val r0 = MetadataSpreadsheetEngine.moveSelection(null, MetadataKeyboardDirection.DOWN, false, 3, 4)
        assertEquals(MetadataCellRange(MetadataCellCoord(0, 2), MetadataCellCoord(0, 2)), r0)
        val ext = MetadataSpreadsheetEngine.moveSelection(r0, MetadataKeyboardDirection.RIGHT, true, 3, 4)
        assertEquals(MetadataCellCoord(0, 2), ext?.anchor)
        assertEquals(MetadataCellCoord(1, 2), ext?.focus)
        val tab = MetadataSpreadsheetEngine.moveSelection(
            MetadataCellRange(MetadataCellCoord(2, 1), MetadataCellCoord(2, 1)),
            MetadataKeyboardDirection.TAB_FORWARD,
            false,
            3,
            4
        )
        assertEquals(MetadataCellCoord(0, 2), tab?.focus)
    }

    @Test
    fun sessionRunsEndToEndAgainstLocalBackendWithoutServerIds() = runBlocking {
        val backend = InMemorySdrfSpreadsheetBackend(
            initialColumns = listOf(
                MetadataEditableColumn(
                    id = "local-source",
                    name = "source name",
                    value = "",
                    modifiers = listOf(MetadataEditableModifier(samples = "1", value = "sample 1")),
                    canEdit = true
                ),
                MetadataEditableColumn(
                    id = "local-organism",
                    name = "characteristics[organism]",
                    value = "Homo sapiens",
                    canEdit = true
                )
            ),
            sampleCount = 3
        )
        val session = MetadataSpreadsheetSession()

        val fillSeriesOk = session.fillSeries(
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(0, 3)),
            config = MetadataFillSeriesConfig(template = "sample {n}", startNumber = 1, step = 1, zeroPadWidth = 0),
            backend = backend
        )
        assertTrue(fillSeriesOk)
        assertEquals(1, backend.saveCallCount)
        assertEquals(mapOf(1 to "sample 1", 2 to "sample 2", 3 to "sample 3"), backend.loadColumns()[0].resolvedValues(3))
        assertTrue(session.state.canUndo)

        val pastePreview = MetadataSpreadsheetEngine.previewTsvPaste(
            rawTsv = "Mus musculus\nRattus norvegicus",
            columns = backend.loadColumns(),
            sampleCount = backend.sampleCount,
            startCoord = MetadataCellCoord(1, 1)
        )
        val pasteOk = session.applyPatches(pastePreview.patches(includeFlagged = true), label = "Paste TSV", recordUndo = true, backend = backend)
        assertTrue(pasteOk)
        assertEquals(2, backend.saveCallCount)
        assertEquals(mapOf(1 to "Mus musculus", 2 to "Rattus norvegicus", 3 to "Homo sapiens"), backend.loadColumns()[1].resolvedValues(3))

        val undoOk = session.undo(backend)
        assertTrue(undoOk)
        assertEquals(3, backend.saveCallCount)
        assertEquals(mapOf(1 to "Homo sapiens", 2 to "Homo sapiens", 3 to "Homo sapiens"), backend.loadColumns()[1].resolvedValues(3))
        assertTrue(session.state.canRedo)

        val redoOk = session.redo(backend)
        assertTrue(redoOk)
        assertEquals(4, backend.saveCallCount)
        assertEquals(mapOf(1 to "Mus musculus", 2 to "Rattus norvegicus", 3 to "Homo sapiens"), backend.loadColumns()[1].resolvedValues(3))
    }

    @Test
    fun failedUndoStaysOnTheStackAndCanBeRetried() = runBlocking {
        val backend = InMemorySdrfSpreadsheetBackend(
            listOf(MetadataEditableColumn(id = "organism", name = "characteristics[organism]", value = "Homo sapiens")),
            sampleCount = 2
        )
        val session = MetadataSpreadsheetSession()
        val range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(0, 2))
        assertTrue(session.clearRange(range, backend))

        backend.failAll = true
        assertFalse(session.undo(backend))
        assertTrue(session.state.canUndo)
        assertFalse(session.state.canRedo)

        backend.failAll = false
        assertTrue(session.undo(backend))
        assertFalse(session.state.canUndo)
        assertTrue(session.state.canRedo)
        assertEquals(mapOf(1 to "Homo sapiens", 2 to "Homo sapiens"), backend.loadColumns()[0].resolvedValues(2))
    }

    @Test
    fun selectionFollowsColumnsWhenTheVisibleListChanges() {
        val range = MetadataCellRange(MetadataCellCoord(1, 2), MetadataCellCoord(2, 5))
        assertEquals(
            MetadataCellRange(MetadataCellCoord(0, 2), MetadataCellCoord(1, 5)),
            MetadataSpreadsheetEngine.remapRange(range, listOf("a", "b", "c", "d"), listOf("b", "c", "d"))
        )
        assertEquals(null, MetadataSpreadsheetEngine.remapRange(range, listOf("a", "b", "c", "d"), listOf("a", "c", "d")))
        assertEquals(null, MetadataSpreadsheetEngine.remapRange(range, listOf("a", "b", "c", "d"), listOf("a", "b", "x", "c", "d")))
        assertEquals(range, MetadataSpreadsheetEngine.remapRange(range, listOf("a", "b", "c"), listOf("a", "b", "c")))
    }

    @Test
    fun largeTableHEp3ScaleHandles48SamplesBy40ColumnsQuickly() = runBlocking {
        val sampleCount = 48
        val columnCount = 40
        val columns = (0 until columnCount).map { colIdx ->
            MetadataEditableColumn(
                id = "hep3-col-$colIdx",
                name = if (colIdx == 0) "source name" else "characteristics[field_$colIdx]",
                value = if (colIdx % 3 == 0) "" else "baseline_$colIdx",
                modifiers = if (colIdx == 0) listOf(MetadataEditableModifier("1", "HEp3_01")) else emptyList(),
                mandatory = colIdx < 5,
                canEdit = colIdx < 35
            )
        }
        val backend = InMemorySdrfSpreadsheetBackend(columns, sampleCount = sampleCount)
        val session = MetadataSpreadsheetSession()

        val startMs = System.currentTimeMillis()
        val seriesOk = session.fillSeries(
            range = MetadataCellRange(MetadataCellCoord(0, 1), MetadataCellCoord(0, sampleCount)),
            config = MetadataFillSeriesConfig(template = "HEp3_{n}", startNumber = 1, step = 1, zeroPadWidth = 2),
            backend = backend
        )
        assertTrue(seriesOk)
        assertEquals("HEp3_48", backend.loadColumns()[0].resolvedValues(sampleCount)[48])

        val exported = session.exportTsv(null, backend)
        assertEquals(sampleCount * columnCount, exported?.second)
        assertEquals(sampleCount, exported?.first?.lines()?.size)

        val findPreview = MetadataSpreadsheetEngine.previewFindReplace(
            columns = backend.loadColumns(),
            sampleCount = sampleCount,
            scope = MetadataFindReplaceScope.WHOLE_TABLE,
            currentColumnKey = null,
            findText = "baseline_",
            replaceText = "updated_",
            caseSensitive = false,
            wholeCell = false
        )
        assertTrue(findPreview.matches.isNotEmpty())
        assertTrue(findPreview.skippedLockedCount > 0)

        assertTrue(session.applyPatches(findPreview.patches(), label = "Replace All", recordUndo = true, backend = backend))
        assertTrue(session.undo(backend))
        assertTrue(System.currentTimeMillis() - startMs < 2000L)
    }
}
