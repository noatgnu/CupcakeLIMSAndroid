package info.proteo.cupcakelims.settings.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.transcription.data.DeviceSpeechTranscriptionEngine
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import info.proteo.cupcakelims.transcription.data.WhisperModelVariant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TranscriptionSettingsViewModel @Inject constructor(
    private val transcriptionStore: TranscriptionStore,
    instanceRepository: InstanceRepository,
    private val deviceEngine: DeviceSpeechTranscriptionEngine,
    private val whisperModelStore: WhisperModelStore
) : ViewModel() {

    data class ModelRow(
        val variant: WhisperModelVariant,
        val downloaded: Boolean,
        val progress: Float?
    )

    var modelRows by mutableStateOf<List<ModelRow>>(emptyList())
        private set
    var modelError by mutableStateOf<String?>(null)
        private set

    fun refreshModels() {
        modelRows = whisperModelStore.variants.map { variant ->
            val existing = modelRows.firstOrNull { it.variant.id == variant.id }
            ModelRow(variant, whisperModelStore.isDownloaded(variant), existing?.progress)
        }
    }

    private fun setProgress(variantId: String, progress: Float?) {
        modelRows = modelRows.map { if (it.variant.id == variantId) it.copy(progress = progress) else it }
    }

    fun downloadModel(variant: WhisperModelVariant) {
        modelError = null
        setProgress(variant.id, 0f)
        viewModelScope.launch {
            val result = whisperModelStore.download(variant) { fraction -> setProgress(variant.id, fraction) }
            setProgress(variant.id, null)
            result.onFailure { modelError = "Couldn't download ${variant.label}: ${it.message}" }
            refreshModels()
            refreshAvailability()
        }
    }

    fun deleteModel(variant: WhisperModelVariant) {
        whisperModelStore.delete(variant)
        refreshModels()
        refreshAvailability()
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val activeInstanceId: StateFlow<String?> = activeContext
        .map { it.instanceIdOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val instanceOverrideEnabled: StateFlow<Boolean> = activeContext
        .flatMapLatest { ctx ->
            ctx.instanceIdOrNull()?.let { transcriptionStore.instanceOverrideEnabled(it) } ?: flowOf(false)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val instanceEngineKind: StateFlow<TranscriptionEngineKind> = activeContext
        .flatMapLatest { ctx ->
            ctx.instanceIdOrNull()?.let { transcriptionStore.instanceEngineKind(it) }
                ?: flowOf(TranscriptionEngineKind.DEVICE)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TranscriptionEngineKind.DEVICE)

    fun setInstanceOverrideEnabled(enabled: Boolean) {
        val instanceId = activeInstanceId.value ?: return
        viewModelScope.launch { transcriptionStore.setInstanceOverrideEnabled(instanceId, enabled) }
    }

    fun setInstanceEngineKind(kind: TranscriptionEngineKind) {
        val instanceId = activeInstanceId.value ?: return
        viewModelScope.launch { transcriptionStore.setInstanceEngineKind(instanceId, kind) }
    }

    val engineKind: StateFlow<TranscriptionEngineKind> = transcriptionStore.engineKind
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TranscriptionEngineKind.DEVICE)

    val spokenLanguage: StateFlow<String> = transcriptionStore.spokenLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "en-US")

    val customVocabulary: StateFlow<List<String>> = transcriptionStore.customVocabulary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var onDeviceAvailable by mutableStateOf<Boolean?>(null)
        private set
    var newTerm by mutableStateOf("")
        private set

    fun refreshAvailability() {
        viewModelScope.launch {
            val kind = transcriptionStore.engineKind.first()
            val language = transcriptionStore.spokenLanguage.first()
            onDeviceAvailable = when (kind) {
                TranscriptionEngineKind.WHISPER -> whisperModelStore.firstDownloadedFor(language) != null
                TranscriptionEngineKind.SERVER -> false
                TranscriptionEngineKind.DEVICE -> deviceEngine.supportsOnDeviceRecognition(language)
            }
        }
    }

    fun setEngineKind(kind: TranscriptionEngineKind) {
        viewModelScope.launch {
            transcriptionStore.setEngineKind(kind)
            refreshAvailability()
        }
    }

    fun setSpokenLanguage(code: String) {
        viewModelScope.launch {
            transcriptionStore.setSpokenLanguage(code)
            onDeviceAvailable = deviceEngine.supportsOnDeviceRecognition(code)
        }
    }

    fun onNewTermChange(value: String) {
        newTerm = value
    }

    fun addTerm() {
        val term = newTerm.trim()
        if (term.isEmpty()) return
        viewModelScope.launch {
            transcriptionStore.addVocabularyTerm(term)
            newTerm = ""
        }
    }

    fun removeTerm(term: String) {
        viewModelScope.launch { transcriptionStore.removeVocabularyTerm(term) }
    }
}
