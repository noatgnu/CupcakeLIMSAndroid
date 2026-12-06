package info.proteo.cupcakelims.ontology.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyBucket
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.ontology.data.OntologyRepository
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val SEARCH_DEBOUNCE_MS = 300L

@HiltViewModel
class OntologyBrowserViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val ontologyRepository: OntologyRepository,
    private val offlineOntologySearch: OfflineOntologySearch,
    private val bundleStore: OntologyBundleStore,
    private val preferencesStore: OntologyPreferencesStore
) : ViewModel() {

    enum class Mode(val label: String) { OFFLINE("Offline"), ONLINE("Online") }

    var searchText by mutableStateOf("")
        private set
    var buckets by mutableStateOf<List<OntologyBucket>>(emptyList())
        private set
    var isSearching by mutableStateOf(false)
        private set
    var matchType by mutableStateOf(OntologyMatchType.CONTAINS)
        private set
    var enabledTypeKeys by mutableStateOf(OntologyRegistry.defaultEnabled)
        private set
    var selectedTerm by mutableStateOf<OntologyTerm?>(null)
        private set
    var isShowingDatabaseFilter by mutableStateOf(false)
        private set
    var mode by mutableStateOf(Mode.ONLINE)
        private set
    var importedTypeKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    val availableModes: List<Mode>
        get() = if (importedTypeKeys.isEmpty()) listOf(Mode.ONLINE) else Mode.entries

    private var searchJob: Job? = null

    val hasQuery: Boolean
        get() = searchText.length >= OntologyRegistry.MIN_QUERY_LENGTH

    init {
        viewModelScope.launch {
            withContext(Dispatchers.Main.immediate) {
                enabledTypeKeys = preferencesStore.enabledTypeKeys.first()
                matchType = preferencesStore.matchType.first()
            }
            refreshImportedBundles()
        }
    }

    fun refreshImportedBundles() {
        importedTypeKeys = bundleStore.importedTypeKeys()
        if (importedTypeKeys.isNotEmpty() && mode == Mode.ONLINE && !hasQuery) {
            mode = Mode.OFFLINE
        }
        if (mode == Mode.OFFLINE && importedTypeKeys.isEmpty()) {
            mode = Mode.ONLINE
        }
    }

    fun onModeChange(value: Mode) {
        mode = value
        scheduleSearch()
    }

    fun onSearchTextChange(value: String) {
        searchText = value
        scheduleSearch()
    }

    fun onMatchTypeChange(value: OntologyMatchType) {
        matchType = value
        viewModelScope.launch { preferencesStore.setMatchType(value) }
        scheduleSearch()
    }

    fun openDatabaseFilter() {
        isShowingDatabaseFilter = true
    }

    fun dismissDatabaseFilter() {
        isShowingDatabaseFilter = false
        scheduleSearch()
    }

    fun toggleTypeKey(typeKey: String, enabled: Boolean) {
        enabledTypeKeys = if (enabled) enabledTypeKeys + typeKey else enabledTypeKeys - typeKey
        viewModelScope.launch { preferencesStore.setEnabledTypeKeys(enabledTypeKeys) }
    }

    fun selectTerm(term: OntologyTerm?) {
        selectedTerm = term
    }

    private fun scheduleSearch() {
        searchJob?.cancel()
        if (!hasQuery) {
            buckets = emptyList()
            isSearching = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            isSearching = true
            val results = if (mode == Mode.OFFLINE) {
                offlineOntologySearch.search(searchText, enabledTypeKeys, matchType)
            } else {
                val instanceId = withContext(Dispatchers.Main.immediate) {
                    instanceRepository.activeContext.first().instanceIdOrNull()
                }
                ontologyRepository.search(instanceId, searchText, enabledTypeKeys, matchType)
            }
            buckets = results
            isSearching = false
        }
    }
}
