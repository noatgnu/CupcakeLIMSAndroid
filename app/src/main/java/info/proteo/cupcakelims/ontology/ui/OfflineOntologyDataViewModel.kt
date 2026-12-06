package info.proteo.cupcakelims.ontology.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.ontology.data.OntologyBundleState
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyManifestTable
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OfflineOntologyDataViewModel @Inject constructor(
    private val bundleStore: OntologyBundleStore
) : ViewModel() {

    var tables by mutableStateOf<List<OntologyManifestTable>>(emptyList())
        private set
    var isLoadingManifest by mutableStateOf(false)
        private set
    var importingTypeKey by mutableStateOf<String?>(null)
        private set
    var isImportingAll by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val states = mutableStateMapOf<String, OntologyBundleState>()

    val allImported: Boolean
        get() = tables.isNotEmpty() && tables.all { states[it.name]?.isImported == true }

    init {
        loadManifest()
    }

    fun dismissError() {
        errorMessage = null
    }

    fun loadManifest() {
        viewModelScope.launch {
            isLoadingManifest = true
            val result = bundleStore.fetchManifest()
            isLoadingManifest = false
            result.fold(
                onSuccess = { manifest ->
                    tables = manifest.tables
                    refreshStates()
                },
                onFailure = { errorMessage = it.message ?: "Couldn't load the ontology list." }
            )
        }
    }

    private fun refreshStates() {
        tables.forEach { states[it.name] = bundleStore.stateFor(it.name) }
    }

    fun importTable(table: OntologyManifestTable) {
        if (importingTypeKey != null || isImportingAll) return
        viewModelScope.launch {
            importingTypeKey = table.name
            val result = bundleStore.downloadBundle(table)
            importingTypeKey = null
            result.fold(
                onSuccess = { states[table.name] = bundleStore.stateFor(table.name) },
                onFailure = { errorMessage = it.message ?: "Couldn't import ${table.name}." }
            )
        }
    }

    fun importAll() {
        if (isImportingAll || importingTypeKey != null) return
        viewModelScope.launch {
            isImportingAll = true
            val failed = mutableListOf<String>()
            tables.filter { states[it.name]?.isImported != true }.forEach { table ->
                importingTypeKey = table.name
                bundleStore.downloadBundle(table).fold(
                    onSuccess = { states[table.name] = bundleStore.stateFor(table.name) },
                    onFailure = { failed += OntologyRegistry.displayName(table.name) }
                )
            }
            importingTypeKey = null
            isImportingAll = false
            if (failed.isNotEmpty()) {
                errorMessage = "Couldn't import: ${failed.joinToString(", ")}"
            }
        }
    }

    fun removeTable(table: OntologyManifestTable) {
        viewModelScope.launch {
            bundleStore.deleteBundle(table.name)
            states[table.name] = bundleStore.stateFor(table.name)
        }
    }
}
