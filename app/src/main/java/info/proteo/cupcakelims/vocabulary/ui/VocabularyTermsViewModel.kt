package info.proteo.cupcakelims.vocabulary.ui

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
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.vocabulary.data.VocabularyRepository
import info.proteo.cupcakelims.vocabulary.data.VocabularyTermDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val SEARCH_DEBOUNCE_MS = 300L

@HiltViewModel(assistedFactory = VocabularyTermsViewModel.Factory::class)
class VocabularyTermsViewModel @AssistedInject constructor(
    @Assisted private val vocabularyKey: String,
    private val repository: VocabularyRepository,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(vocabularyKey: String): VocabularyTermsViewModel
    }

    private suspend fun currentInstanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    var searchText by mutableStateOf("")
        private set
    var terms by mutableStateOf<List<VocabularyTermDto>>(emptyList())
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
            repository.listVocabularyTerms(instanceId, vocabularyKey, search = searchText.ifBlank { null }).fold(
                onSuccess = { terms = it.results },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }
}
