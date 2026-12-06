package info.proteo.cupcakelims.vocabulary.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.vocabulary.data.VocabularyDto
import info.proteo.cupcakelims.vocabulary.data.VocabularyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val SEARCH_DEBOUNCE_MS = 300L

@HiltViewModel
class VocabularyBrowserViewModel @Inject constructor(
    private val repository: VocabularyRepository,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    private suspend fun currentInstanceId(): String? = withContext(Dispatchers.Main.immediate) {
        instanceRepository.activeContext.first().instanceIdOrNull()
    }

    var searchText by mutableStateOf("")
        private set
    var vocabularies by mutableStateOf<List<VocabularyDto>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var searchJob: Job? = null

    init {
        load()
    }

    fun onSearchTextChange(value: String) {
        searchText = value
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            load()
        }
    }

    fun load() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = currentInstanceId()
            repository.listVocabularies(instanceId, search = searchText.ifBlank { null }).fold(
                onSuccess = { vocabularies = it.results },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }
}
