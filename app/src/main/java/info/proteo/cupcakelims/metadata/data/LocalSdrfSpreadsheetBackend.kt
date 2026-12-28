package info.proteo.cupcakelims.metadata.data

class LocalSdrfSpreadsheetBackend(
    private val getDocument: () -> LocalSdrfDocument,
    private val setDocument: (LocalSdrfDocument) -> Unit,
    private val visibleColumnIds: () -> List<String>,
    private val store: LocalSdrfDocumentStore,
    private val onDocumentSaved: (suspend (LocalSdrfDocument) -> Unit)? = null
) : MetadataSpreadsheetEditBackend {
    private var pendingDoc: LocalSdrfDocument? = null

    override val sampleCount: Int
        get() = (pendingDoc ?: getDocument()).sampleCount

    override fun loadColumns(): List<MetadataEditableColumn> {
        val doc = pendingDoc ?: getDocument()
        val visible = visibleColumnIds().toSet()
        val ordered = doc.columns.sortedBy { it.columnPosition }
        val filtered = if (visible.isEmpty()) ordered else ordered.filter { it.id in visible }
        return filtered.map { it.asEditableColumn() }
    }

    override suspend fun applySampleChanges(
        columnKey: String,
        changes: List<MetadataSampleCellChange>
    ): MetadataColumnApplyOutcome {
        val doc = pendingDoc ?: getDocument()
        val idx = doc.columns.indexOfFirst { it.id == columnKey }
        if (idx < 0) return MetadataColumnApplyOutcome.Failed("Column not found")
        val col = doc.columns[idx]
        if (col.readonly || col.hidden) return MetadataColumnApplyOutcome.Failed("Column is locked")
        if (changes.isEmpty()) return MetadataColumnApplyOutcome.Applied(queuedOffline = false)

        val resolved = col.resolvedValues(doc.sampleCount).toMutableMap()
        for (change in changes) {
            if (change.sampleIndex in 1..doc.sampleCount) {
                resolved[change.sampleIndex] = change.value
            }
        }

        val frequency = linkedMapOf<String, Int>()
        for (s in 1..doc.sampleCount) {
            val v = resolved[s].orEmpty()
            frequency[v] = (frequency[v] ?: 0) + 1
        }
        var dominant = ""
        var bestCount = -1
        for ((v, c) in frequency) {
            if (c > bestCount) {
                bestCount = c
                dominant = v
            }
        }

        var notApplicable = false
        var notAvailable = false
        var storedDefault: String? = dominant.ifEmpty { null }
        var modifiers: List<MetadataColumnModifierDto> = emptyList()

        if (doc.sampleCount > 0) {
            val allSame = frequency.size == 1
            if (allSame && dominant.equals("not applicable", ignoreCase = true)) {
                notApplicable = true
                storedDefault = null
            } else if (allSame && dominant.equals("not available", ignoreCase = true)) {
                notAvailable = true
                storedDefault = null
            } else {
                val nonDefault = mutableListOf<MetadataSampleCellChange>()
                for (s in 1..doc.sampleCount) {
                    val v = resolved[s].orEmpty()
                    if (v != dominant) {
                        nonDefault += MetadataSampleCellChange(s, v)
                    }
                }
                modifiers = MetadataSpreadsheetEngine
                    .applyChangesToModifiers(emptyList(), nonDefault)
                    .map { MetadataColumnModifierDto(it.samples, it.value) }
            }
        }

        val updatedColumns = doc.columns.toMutableList()
        updatedColumns[idx] = col.copy(
            value = storedDefault,
            notApplicable = notApplicable,
            notAvailable = notAvailable,
            modifiers = modifiers
        )
        pendingDoc = doc.copy(columns = updatedColumns)
        return MetadataColumnApplyOutcome.Applied(queuedOffline = false)
    }

    override suspend fun save(): String? {
        val docToSave = pendingDoc ?: return null
        return runCatching {
            val saved = store.save(docToSave, bumpVersion = true, writeExternal = true)
            pendingDoc = null
            setDocument(saved)
            onDocumentSaved?.invoke(saved)
            null
        }.getOrElse { error ->
            pendingDoc = null
            error.message ?: "Failed to save SDRF document"
        }
    }
}
