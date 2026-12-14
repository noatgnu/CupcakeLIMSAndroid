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
import info.proteo.cupcakelims.ontology.data.OntologyBundleProgress
import info.proteo.cupcakelims.ontology.data.OntologyBundleState
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyManifestTable
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OfflineOntologyDataViewModel @Inject constructor(
    private val bundleStore: OntologyBundleStore,
    private val preferences: OntologyPreferencesStore,
    private val instanceRepository: InstanceRepository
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
            isImportingAll = all
            processedTables = 0
            totalTables = pending.size
            val failed = mutableListOf<String>()
            try {
                pending.forEach { table ->
                    importingTypeKey = table.name
                    importProgress.value = null
                    bundleStore.downloadBundle(table) { importProgress.value = it }.fold(
                        onSuccess = { states[table.name] = bundleStore.stateFor(table.name) },
                        onFailure = {
                            if (all) failed += OntologyRegistry.displayName(table.name)
                            else errorMessage = it.message ?: "Couldn't import ${OntologyRegistry.displayName(table.name)}."
                        }
                    )
                    processedTables++
                }
                if (failed.isNotEmpty()) {
                    errorMessage = "Couldn't import: ${failed.joinToString(", ")}"
                }
            } finally {
                importProgress.value = null
                importingTypeKey = null
                isImportingAll = false
            }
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
