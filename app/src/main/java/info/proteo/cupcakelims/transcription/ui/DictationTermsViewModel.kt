package info.proteo.cupcakelims.transcription.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.transcription.data.DictationTermParent
import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DictationTermsViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: TranscriptionTermRepository
) : ViewModel() {
    private val parent = MutableStateFlow<DictationTermParent?>(null)

    val terms: StateFlow<List<TranscriptionTermEntity>> = combine(instanceRepository.activeContext, parent) { context, parent ->
        context.instanceIdOrNull() to parent
    }.flatMapLatest { (instanceId, parent) ->
        if (parent == null) flowOf(emptyList()) else repository.observeTerms(instanceId, parent)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var newText by mutableStateOf("")
        private set
    var newSpokenForm by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var editing by mutableStateOf<TranscriptionTermEntity?>(null)
        private set
    var editText by mutableStateOf("")
        private set
    var editSpokenForm by mutableStateOf("")
        private set

    fun bind(parent: DictationTermParent) {
        if (this.parent.value == parent) return
        this.parent.value = parent
        if (parent == DictationTermParent.Global) {
            viewModelScope.launch { repository.importDeviceListIfNeeded(instanceId()) }
        }
    }

    fun onNewTextChange(value: String) { newText = value }
    fun onNewSpokenFormChange(value: String) { newSpokenForm = value }
    fun onEditTextChange(value: String) { editText = value }
    fun onEditSpokenFormChange(value: String) { editSpokenForm = value }

    fun add() {
        val parent = parent.value ?: return
        val text = newText
        val spoken = newSpokenForm
        if (text.isBlank()) return
        viewModelScope.launch {
            repository.addTerm(instanceId(), parent, text, spoken).fold(
                onSuccess = {
                    newText = ""
                    newSpokenForm = ""
                    errorMessage = null
                },
                onFailure = { errorMessage = it.message }
            )
        }
    }

    fun startEditing(term: TranscriptionTermEntity) {
        editing = term
        editText = term.text
        editSpokenForm = term.spokenForm
    }

    fun dismissEditing() { editing = null }

    fun saveEditing() {
        val term = editing ?: return
        editing = null
        viewModelScope.launch {
            repository.updateTerm(instanceId(), term.clientId, editText, editSpokenForm)
                .onFailure { errorMessage = it.message }
        }
    }

    fun remove(term: TranscriptionTermEntity) {
        viewModelScope.launch {
            repository.deleteTerm(instanceId(), term.clientId).onFailure { errorMessage = it.message }
        }
    }

    private suspend fun instanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()
}
