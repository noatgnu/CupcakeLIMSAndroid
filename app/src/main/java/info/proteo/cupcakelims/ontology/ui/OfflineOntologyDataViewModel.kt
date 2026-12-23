package info.proteo.cupcakelims.ontology.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.downloads.DeviceDownload
import info.proteo.cupcakelims.downloads.DeviceDownloadState
import info.proteo.cupcakelims.downloads.DownloadKind
import info.proteo.cupcakelims.downloads.DownloadQueue
import info.proteo.cupcakelims.ontology.data.OntologyBundleProgress
import info.proteo.cupcakelims.ontology.data.OntologyBundleState
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyManifestTable
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import info.proteo.cupcakelims.ontology.data.ontologyDownloadKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OfflineOntologyDataViewModel @Inject constructor(
    private val bundleStore: OntologyBundleStore,
    private val preferences: OntologyPreferencesStore,
    private val instanceRepository: InstanceRepository,
    private val downloadQueue: DownloadQueue
) : ViewModel() {

    var tables by mutableStateOf<List<OntologyManifestTable>>(emptyList())
        private set
    var isLoadingManifest by mutableStateOf(false)
        private set
    var importingTypeKey by mutableStateOf<String?>(null)
        private set
    var isImportingAll by mutableStateOf(false)
        private set
    var processedTables by mutableStateOf(0)
        private set
    var totalTables by mutableStateOf(0)
        private set
    private val importProgress = MutableStateFlow<OntologyBundleProgress?>(null)
    val progress = importProgress.asStateFlow()

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var showsPreloadPrompt by mutableStateOf(false)
        private set
    var isPreparingPreload by mutableStateOf(false)
        private set
    private var hasCheckedPreloadPrompt = false

    val states = mutableStateMapOf<String, OntologyBundleState>()

    val allImported: Boolean
        get() = tables.isNotEmpty() && tables.all { states[it.name]?.isImported == true }

    private val batch = mutableSetOf<String>()
    private val reportedFailures = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            downloadQueue.observe().collect { downloads ->
                applyDownloads(downloads.filter { it.request.kind == DownloadKind.ONTOLOGY_BUNDLE })
            }
        }
    }

    private fun applyDownloads(downloads: List<DeviceDownload>) {
        val active = downloads.filter { it.isActive }
        val activeKeys = active.map { it.request.target }.toSet()
        batch += activeKeys
        val failures = downloads.filter { it.state == DeviceDownloadState.FAILED && it.request.target in batch }
        batch.filter { it !in activeKeys }.forEach { states[it] = bundleStore.stateFor(it) }
        val current = active.firstOrNull { it.state == DeviceDownloadState.RUNNING } ?: active.firstOrNull()
        importingTypeKey = current?.request?.target
        importProgress.value = current?.let { OntologyBundleProgress.Downloading(it.receivedBytes, it.totalBytes) }
        totalTables = batch.size
        processedTables = batch.count { it !in activeKeys }
        isImportingAll = active.isNotEmpty() && batch.size > 1
        val newFailures = failures.filter { reportedFailures.add(it.key) }
        if (newFailures.isNotEmpty()) {
            errorMessage = "Couldn't import: " + newFailures.joinToString(", ") { it.request.label } +
                newFailures.firstNotNullOfOrNull { it.error }?.let { " ($it)" }.orEmpty()
        }
        if (active.isEmpty()) batch.clear()
    }

    fun cancelImports() {
        batch.forEach { downloadQueue.cancel(ontologyDownloadKey(it)) }
    }

    fun checkForPreloadPrompt() {
        if (hasCheckedPreloadPrompt || instanceRepository.isTutorialActive()) return
        hasCheckedPreloadPrompt = true
        viewModelScope.launch {
            if (instanceRepository.isTutorialActive()) {
                hasCheckedPreloadPrompt = false
                return@launch
            }
            showsPreloadPrompt = !preferences.preloadPromptAnswered.first()
        }
    }

    fun answerPreloadPrompt(preload: Boolean) {
        if (!showsPreloadPrompt) return
        showsPreloadPrompt = false
        viewModelScope.launch {
            preferences.markPreloadPromptAnswered()
            if (preload) {
                if (tables.isNotEmpty()) {
                    importAll()
                } else {
                    isPreparingPreload = true
                    loadManifest()
                }
            }
        }
    }

    fun dismissError() {
        errorMessage = null
    }

    fun loadManifest() {
        if (isLoadingManifest || tables.isNotEmpty()) return
        viewModelScope.launch {
            isLoadingManifest = true
            try {
                bundleStore.fetchManifest().fold(
                    onSuccess = { manifest ->
                        tables = manifest.tables
                        refreshStates()
                        if (isPreparingPreload) importAll()
                    },
                    onFailure = { errorMessage = it.message ?: "Couldn't load the ontology list." }
                )
            } finally {
                isLoadingManifest = false
                isPreparingPreload = false
            }
        }
    }

    private fun refreshStates() {
        tables.forEach { states[it.name] = bundleStore.stateFor(it.name) }
    }

    fun importTable(table: OntologyManifestTable) = importTables(listOf(table), all = false)

    fun importAll() = importTables(tables.filter { states[it.name]?.isImported != true }, all = true)

    private fun importTables(pending: List<OntologyManifestTable>, all: Boolean) {
        if (isImportingAll || importingTypeKey != null || pending.isEmpty()) return
        viewModelScope.launch {
            bundleStore.downloadRequests(pending).fold(
                onSuccess = { requests ->
                    batch += pending.map { it.name }
                    requests.forEach { request ->
                        reportedFailures.remove(request.key)
                        downloadQueue.enqueue(request)
                    }
                    importingTypeKey = pending.first().name
                    isImportingAll = all && pending.size > 1
                    totalTables = batch.size
                },
                onFailure = { errorMessage = it.message ?: "Couldn't start the download." }
            )
        }
    }

    fun removeTable(table: OntologyManifestTable) {
        if (isImportingAll || importingTypeKey != null) return
        viewModelScope.launch {
            bundleStore.deleteBundle(table.name)
            states[table.name] = bundleStore.stateFor(table.name)
        }
    }
}
