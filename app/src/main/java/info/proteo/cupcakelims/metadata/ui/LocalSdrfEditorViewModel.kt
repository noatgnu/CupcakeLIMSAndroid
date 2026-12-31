package info.proteo.cupcakelims.metadata.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import info.proteo.cupcakelims.metadata.data.LocalSdrfColumn
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocument
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocumentStore
import info.proteo.cupcakelims.metadata.data.LocalSdrfSpreadsheetBackend
import info.proteo.cupcakelims.metadata.data.LocalSdrfTsvCodec
import info.proteo.cupcakelims.metadata.data.MetadataCellCoord
import info.proteo.cupcakelims.metadata.data.MetadataCellRange
import info.proteo.cupcakelims.metadata.data.MetadataColumnPatch
import info.proteo.cupcakelims.metadata.data.MetadataEditableColumn
import info.proteo.cupcakelims.metadata.data.MetadataEditorPreferences
import info.proteo.cupcakelims.metadata.data.SdrfAnnotationTool
import info.proteo.cupcakelims.metadata.data.MetadataEditorWideLayout
import info.proteo.cupcakelims.metadata.data.MetadataFillSeriesConfig
import info.proteo.cupcakelims.metadata.data.MetadataSampleCellChange
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetEngine
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetSession
import info.proteo.cupcakelims.metadata.data.MetadataSpreadsheetSessionState
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import info.proteo.cupcakelims.ontology.data.SdrfOntologyMapping
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = LocalSdrfEditorViewModel.Factory::class)
class LocalSdrfEditorViewModel @AssistedInject constructor(
    @Assisted val documentId: String,
    @Assisted val isPendingJobTable: Boolean,
    private val store: LocalSdrfDocumentStore,
    private val attachCoordinator: LocalSdrfAttachCoordinator,
    private val instanceRepository: InstanceRepository,
    private val jobRepository: JobRepository,
    private val syncTrigger: SyncTrigger,
    private val preferences: MetadataEditorPreferences,
    private val offlineOntologySearch: OfflineOntologySearch,
    private val ontologyBundleStore: OntologyBundleStore
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(documentId: String, isPendingJobTable: Boolean): LocalSdrfEditorViewModel
    }

    val document: StateFlow<LocalSdrfDocument?> = store.documents
        .map { list -> list.firstOrNull { it.id == documentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), store.document(documentId))

    val externalWriteFailed: StateFlow<Boolean> = store.externalWriteFailures
        .map { documentId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), documentId in store.externalWriteFailures.value)

    private val activeContext: StateFlow<ActiveContext> = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext() is ActiveContext.Instance)

    val cachedJobs: StateFlow<List<JobEntity>> = activeContext
        .flatMapLatest { ctx ->
            val instanceId = ctx.instanceIdOrNull()
            if (ctx is ActiveContext.Instance && instanceId != null) {
                jobRepository.observeJobs(instanceId)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _wideLayout = MutableStateFlow(preferences.loadWideLayout())
    val wideLayout: StateFlow<MetadataEditorWideLayout> = _wideLayout.asStateFlow()

    var sessionState by mutableStateOf(MetadataSpreadsheetSessionState())
        private set

    var tableOntologyCache by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set

    var pasteOntologyCache by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var jobPendingReplaceConfirmation by mutableStateOf<JobEntity?>(null)
        private set

    var replaceSkippedStaffColumns by mutableStateOf<List<String>>(emptyList())
        private set

    var isAttaching by mutableStateOf(false)
        private set

    private val spreadsheetSession = MetadataSpreadsheetSession(
        onStateChanged = { sessionState = it }
    )

    private fun makeBackend(visibleColumnIds: List<String>): LocalSdrfSpreadsheetBackend {
        val instanceId = activeContext.value.instanceIdOrNull()
        return LocalSdrfSpreadsheetBackend(
            getDocument = { store.document(documentId) ?: LocalSdrfDocument(id = documentId, name = "SDRF", sampleCount = 0, columns = emptyList()) },
            setDocument = { },
            visibleColumnIds = { visibleColumnIds },
            store = store,
            onDocumentSaved = { saved ->
                if ((isPendingJobTable || saved.attachmentState.isWaitingToAttach) && instanceId != null) {
                    attachCoordinator.syncPendingJobEdits(instanceId, saved)
                }
            }
        )
    }

    fun setWideLayout(layout: MetadataEditorWideLayout) {
        preferences.saveWideLayout(layout)
        _wideLayout.value = layout
    }

    fun clearError() {
        errorMessage = null
        spreadsheetSession.clearErrorMessage()
    }

    fun applyCellEdit(
        column: LocalSdrfColumn,
        sampleIndices: List<Int>,
        newValue: String,
        visibleColumnIds: List<String>
    ) {
        val doc = store.document(documentId) ?: return
        val resolved = column.resolvedValues(doc.sampleCount)
        val before = sampleIndices.map { MetadataSampleCellChange(it, resolved[it].orEmpty()) }
        val after = sampleIndices.map { MetadataSampleCellChange(it, newValue) }
        val patch = MetadataColumnPatch(column.id, before, after)
        if (!patch.hasChanges) return
        viewModelScope.launch {
            spreadsheetSession.applyPatches(
                patches = listOf(patch),
                label = "Edit ${column.displayName ?: column.name}",
                recordUndo = true,
                backend = makeBackend(visibleColumnIds)
            )
            surfaceError()
        }
    }

    fun applyPatches(label: String, patches: List<MetadataColumnPatch>, visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.applyPatches(patches, label, recordUndo = true, backend = makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun fillDown(range: MetadataCellRange, visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.fillDown(range, makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun fillSeries(range: MetadataCellRange, config: MetadataFillSeriesConfig, visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.fillSeries(range, config, makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun clearRange(range: MetadataCellRange, visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.clearRange(range, makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun undo(visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.undo(makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun redo(visibleColumnIds: List<String>) {
        viewModelScope.launch {
            spreadsheetSession.redo(makeBackend(visibleColumnIds))
            surfaceError()
        }
    }

    fun exportSelectionTsv(range: MetadataCellRange?, visibleColumnIds: List<String>): String? =
        spreadsheetSession.exportTsv(range, makeBackend(visibleColumnIds))?.first

    var includeAnnotationTool by mutableStateOf(preferences.loadIncludeAnnotationTool())
        private set

    fun updateIncludeAnnotationTool(include: Boolean) {
        includeAnnotationTool = include
        preferences.saveIncludeAnnotationTool(include)
    }

    fun exportToUri(uri: Uri) {
        val annotationTool = if (includeAnnotationTool) SdrfAnnotationTool.current else null
        runCatching { store.exportToUri(documentId, uri, annotationTool) }
            .onSuccess { spreadsheetSession.setStatusMessage("Saved SDRF file") }
            .onFailure { errorMessage = it.message ?: "Failed to save SDRF file" }
    }

    fun addColumn(name: String, type: String, ontologyType: String?, mandatory: Boolean) {
        val doc = store.document(documentId) ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val nextPos = (doc.columns.maxOfOrNull { it.columnPosition } ?: -1) + 1
        val ont = ontologyType?.trim()?.takeIf { it.isNotEmpty() }
        val newCol = LocalSdrfColumn(
            name = trimmed,
            displayName = LocalSdrfTsvCodec.inferDisplayName(trimmed),
            type = type,
            columnPosition = nextPos,
            mandatory = mandatory,
            ontologyType = ont,
            ontologyOptions = listOfNotNull(ont)
        )
        persistDirectChange(doc.copy(columns = doc.columns + newCol))
    }

    fun deleteColumn(columnId: String) {
        val doc = store.document(documentId) ?: return
        val remaining = doc.columns
            .filterNot { it.id == columnId }
            .mapIndexed { idx, col -> col.copy(columnPosition = idx) }
        persistDirectChange(doc.copy(columns = remaining))
    }

    fun updateSampleCount(newCount: Int) {
        val doc = store.document(documentId) ?: return
        val clamped = newCount.coerceIn(1, 500)
        if (clamped == doc.sampleCount) return
        persistDirectChange(doc.resizingSamples(clamped))
    }

    private fun persistDirectChange(updated: LocalSdrfDocument) {
        viewModelScope.launch {
            runCatching {
                val saved = store.save(updated, bumpVersion = true, writeExternal = true)
                val instanceId = activeContext.value.instanceIdOrNull()
                if ((isPendingJobTable || saved.attachmentState.isWaitingToAttach) && instanceId != null) {
                    attachCoordinator.syncPendingJobEdits(instanceId, saved)
                }
            }.onFailure { errorMessage = it.message ?: "Failed to save SDRF changes" }
        }
    }

    fun selectJobForAttach(job: JobEntity, onCompleted: () -> Unit) {
        val instanceId = activeContext.value.instanceIdOrNull() ?: return
        viewModelScope.launch {
            if (attachCoordinator.jobHasExistingMetadataData(instanceId, job)) {
                replaceSkippedStaffColumns = document.value
                    ?.let { attachCoordinator.skippedStaffColumnNames(instanceId, it, job) }
                    .orEmpty()
                jobPendingReplaceConfirmation = job
            } else {
                performAttach(job, onCompleted)
            }
        }
    }

    fun confirmReplaceAttach(onCompleted: () -> Unit) {
        val job = jobPendingReplaceConfirmation ?: return
        jobPendingReplaceConfirmation = null
        viewModelScope.launch { performAttach(job, onCompleted) }
    }

    fun dismissReplaceConfirmation() {
        jobPendingReplaceConfirmation = null
    }

    fun createJobAndAttach(jobName: String, jobType: String, onCompleted: () -> Unit) {
        val instanceId = activeContext.value.instanceIdOrNull() ?: return
        val trimmed = jobName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            isAttaching = true
            try {
                val existingIds = cachedJobs.value.map { it.clientId }.toSet()
                val createResult = jobRepository.createJob(instanceId, trimmed, jobType, null)
                if (createResult.isFailure) {
                    errorMessage = createResult.exceptionOrNull()?.message ?: "Failed to create job"
                    return@launch
                }
                val newJob = jobRepository.observeJobs(instanceId)
                    .map { list -> list.firstOrNull { it.clientId !in existingIds && it.jobName == trimmed } }
                    .let { flow ->
                        var found: JobEntity? = null
                        val currentList = cachedJobs.value
                        found = currentList.firstOrNull { it.clientId !in existingIds && it.jobName == trimmed }
                        if (found == null) {
                            flow.collect { candidate ->
                                if (candidate != null) {
                                    found = candidate
                                    throw JobFoundSignal()
                                }
                            }
                        }
                        found
                    }
                if (newJob != null) {
                    performAttach(newJob, onCompleted)
                }
            } catch (_: JobFoundSignal) {
                val latest = cachedJobs.value.firstOrNull { it.jobName == trimmed }
                if (latest != null) {
                    performAttach(latest, onCompleted)
                }
            } catch (e: Exception) {
                errorMessage = e.message ?: "Failed to create job and attach"
            } finally {
                isAttaching = false
            }
        }
    }

    private class JobFoundSignal : RuntimeException()

    private suspend fun performAttach(job: JobEntity, onCompleted: () -> Unit) {
        val instanceId = activeContext.value.instanceIdOrNull() ?: return
        val doc = store.document(documentId) ?: return
        isAttaching = true
        try {
            attachCoordinator.attach(instanceId, doc, job)
            syncTrigger.enqueue(pullAll = false)
            spreadsheetSession.setStatusMessage("Waiting to attach to ${job.jobName ?: "job"}")
            onCompleted()
        } catch (e: Exception) {
            errorMessage = e.message ?: "Failed to attach SDRF file"
        } finally {
            isAttaching = false
        }
    }

    fun refreshTableOntologyCache(doc: LocalSdrfDocument) {
        viewModelScope.launch {
            val candidates = mutableListOf<OntologyCandidate>()
            val seen = hashSetOf<String>()
            val sentinels = setOf("not applicable", "not available", "anonymized", "pooled")
            for (col in doc.columns) {
                val keys = col.rules.effectiveOntologyKeys
                if (!col.rules.isOntologyColumn || keys.isEmpty()) continue
                val values = linkedSetOf<String>()
                col.value?.let { values += it }
                col.modifiers.forEach { values += it.value }
                for (raw in values) {
                    val trimmed = raw.trim()
                    if (trimmed.length < 2 || trimmed.lowercase() in sentinels || "NT=" in trimmed || "AC=" in trimmed) continue
                    val cacheKey = ontologyCacheKey(trimmed, keys)
                    if (seen.add("$cacheKey::${col.name.lowercase()}")) {
                        candidates += OntologyCandidate(trimmed, keys, col.name)
                    }
                    if (candidates.size >= 200) break
                }
                if (candidates.size >= 200) break
            }
            tableOntologyCache = if (candidates.isEmpty()) emptyMap() else lookupOfflineCandidates(candidates)
        }
    }

    fun refreshPasteOntologyCache(rawTsv: String, columns: List<MetadataEditableColumn>, startCoord: MetadataCellCoord) {
        viewModelScope.launch {
            val doc = store.document(documentId) ?: return@launch
            val matrix = MetadataSpreadsheetEngine.parseTsv(rawTsv)
            if (matrix.isEmpty()) {
                pasteOntologyCache = emptyMap()
                return@launch
            }
            val candidates = mutableListOf<OntologyCandidate>()
            val seen = hashSetOf<String>()
            val sentinels = setOf("not applicable", "not available", "anonymized", "pooled")
            for ((rowOffset, row) in matrix.withIndex()) {
                val targetSample = startCoord.sampleIndex + rowOffset
                if (targetSample !in 1..doc.sampleCount) continue
                for ((colOffset, raw) in row.withIndex()) {
                    val col = columns.getOrNull(startCoord.columnIndex + colOffset) ?: continue
                    if (!col.canEdit || !col.rules.isOntologyColumn) continue
                    val keys = col.rules.effectiveOntologyKeys
                    if (keys.isEmpty()) continue
                    val trimmed = raw.trim()
                    if (trimmed.length < 2 || trimmed.lowercase() in sentinels || "NT=" in trimmed || "AC=" in trimmed) continue
                    val cacheKey = ontologyCacheKey(trimmed, keys)
                    if (seen.add("$cacheKey::${col.name.lowercase()}")) {
                        candidates += OntologyCandidate(trimmed, keys, col.name)
                    }
                    if (candidates.size >= 120) break
                }
                if (candidates.size >= 120) break
            }
            pasteOntologyCache = if (candidates.isEmpty()) emptyMap() else lookupOfflineCandidates(candidates)
        }
    }

    fun lookupCachedOntology(value: String, keys: List<String>, cache: Map<String, Boolean>): Boolean =
        cache[ontologyCacheKey(value, keys)] ?: true

    suspend fun searchOfflineOntology(query: String, keys: List<String>, columnName: String): List<OntologyTerm> {
        val trimmed = query.trim()
        if (trimmed.length < 2 || keys.isEmpty()) return emptyList()
        val queries = keys.flatMap { SdrfOntologyMapping.queries(it, columnName) }
        return offlineOntologySearch.search(trimmed, queries, OntologyMatchType.CONTAINS, limitPerQuery = 8)
            .values.flatten().take(12)
    }

    private suspend fun lookupOfflineCandidates(candidates: List<OntologyCandidate>): Map<String, Boolean> {
        val resolved = linkedMapOf<String, Boolean>()
        val searchLimit = 50
        for (candidate in candidates) {
            val perName = candidate.keys.map { name ->
                SdrfOntologyMapping.queries(name, candidate.columnName).filter { offlineOntologySearch.isImported(it.typeKey) }
            }
            val active = perName.flatten()
            if (active.isEmpty()) continue
            val everyNameSearchable = perName.all { it.isNotEmpty() }
            val buckets = offlineOntologySearch.search(candidate.value, active, OntologyMatchType.STARTS_WITH, limitPerQuery = searchLimit)
            val searchedAll = everyNameSearchable && active.all { (buckets[it]?.size ?: 0) < searchLimit }
            val matched = buckets.values.flatten().any { term ->
                term.title.equals(candidate.value, ignoreCase = true) || term.accession.equals(candidate.value, ignoreCase = true)
            }
            val key = ontologyCacheKey(candidate.value, candidate.keys)
            if (matched) {
                resolved[key] = true
            } else if (searchedAll && key !in resolved) {
                resolved[key] = false
            }
        }
        return resolved
    }

    private fun ontologyCacheKey(value: String, keys: List<String>): String =
        "${keys.joinToString("|")}::${value.trim().lowercase()}"

    private fun surfaceError() {
        val msg = sessionState.errorMessage
        if (!msg.isNullOrBlank()) {
            errorMessage = msg
            spreadsheetSession.clearErrorMessage()
        }
    }
}

data class OntologyCandidate(val value: String, val keys: List<String>, val columnName: String)
