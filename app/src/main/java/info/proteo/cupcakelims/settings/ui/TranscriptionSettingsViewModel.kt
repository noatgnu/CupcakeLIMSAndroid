package info.proteo.cupcakelims.settings.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchSLMModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.downloads.DeviceDownload
import info.proteo.cupcakelims.downloads.DeviceDownloadState
import info.proteo.cupcakelims.downloads.DownloadQueue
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
    private val whisperModelStore: WhisperModelStore,
    private val wakeWordModelStore: BenchWakeWordModelStore,
    private val slmModelStore: BenchSLMModelStore,
    private val slmEngine: OnDeviceLanguageModel,
    private val wakeWordDetector: WakeWordDetector,
    private val downloadQueue: DownloadQueue
) : ViewModel() {

    val wakeWordAvailable: Boolean
        get() = wakeWordDetector.isAvailable

    val slmAvailable: Boolean
        get() = slmEngine.isAvailable

    data class ModelRow(
        val variant: WhisperModelVariant,
        val downloaded: Boolean,
        val progress: Float?
    )

    var modelRows by mutableStateOf<List<ModelRow>>(emptyList())
        private set
    var modelError by mutableStateOf<String?>(null)
        private set

    var wakeWordDownloaded by mutableStateOf(wakeWordModelStore.isDownloaded())
        private set
    var wakeWordDownloadProgress by mutableStateOf<Float?>(null)
        private set
    var wakeWordError by mutableStateOf<String?>(null)
        private set

    val wakeWordEnabled: StateFlow<Boolean> = transcriptionStore.wakeWordEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val wakeWordPhrase: StateFlow<String> = transcriptionStore.wakeWordPhrase
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchWakeWordModelStore.DEFAULT_PHRASE)

    val wakeWordSensitivity: StateFlow<BenchWakeWordSensitivity> = transcriptionStore.wakeWordSensitivity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchWakeWordSensitivity.NORMAL_LAB)

    val benchSlmEnabled: StateFlow<Boolean> = transcriptionStore.benchSlmEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var slmModelReady by mutableStateOf(slmModelStore.isModelReady())
        private set
    var slmModelSummary by mutableStateOf(slmModelStore.activeModelSummary())
        private set
    var slmDownloadProgress by mutableStateOf<Float?>(null)
        private set
    var slmImporting by mutableStateOf(false)
        private set
    var slmError by mutableStateOf<String?>(null)
        private set

    private var activeDownloadKeys = emptySet<String>()
    private val reportedFailures = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            downloadQueue.observe().collect { applyDownloads(it) }
        }
    }

    private fun applyDownloads(downloads: List<DeviceDownload>) {
        val byKey = downloads.associateBy { it.key }
        fun progressOf(key: String): Float? = byKey[key]?.takeIf { it.isActive }?.let { it.fraction ?: 0f }
        val nowActive = downloads.filter { it.isActive }.map { it.key }.toSet()
        val finished = activeDownloadKeys - nowActive
        activeDownloadKeys = nowActive
        modelRows = modelRows.map { row -> row.copy(progress = progressOf(whisperModelStore.downloadRequest(row.variant).key)) }
        slmDownloadProgress = progressOf(BenchSLMModelStore.DOWNLOAD_KEY)
        wakeWordDownloadProgress = progressOf(BenchWakeWordModelStore.DOWNLOAD_KEY)
        downloads.filter { it.state == DeviceDownloadState.FAILED && reportedFailures.add(it.key) }.forEach { failed ->
            val message = "Couldn't download ${failed.request.label}: ${failed.error ?: "unknown error"}"
            when (failed.key) {
                BenchSLMModelStore.DOWNLOAD_KEY -> slmError = message
                BenchWakeWordModelStore.DOWNLOAD_KEY -> wakeWordError = message
                else -> if (failed.key.startsWith("whisper:")) modelError = message
            }
        }
        if (finished.isNotEmpty()) {
            refreshModels()
            refreshAvailability()
        }
    }

    fun refreshModels() {
        modelRows = whisperModelStore.variants.map { variant ->
            val existing = modelRows.firstOrNull { it.variant.id == variant.id }
            ModelRow(variant, whisperModelStore.isDownloaded(variant), existing?.progress)
        }
        wakeWordDownloaded = wakeWordModelStore.isDownloaded()
        viewModelScope.launch {
            val customPath = transcriptionStore.benchSlmModelPath.first()
            slmModelReady = slmModelStore.isModelReady(customPath)
            slmModelSummary = slmModelStore.activeModelSummary(customPath)
        }
    }

    fun setBenchSlmEnabled(enabled: Boolean) {
        viewModelScope.launch { transcriptionStore.setBenchSlmEnabled(enabled) }
    }

    fun isMeteredNetwork(): Boolean = slmModelStore.isActiveNetworkMetered()

    fun downloadSlmModel() {
        slmError = null
        slmDownloadProgress = 0f
        reportedFailures.remove(BenchSLMModelStore.DOWNLOAD_KEY)
        viewModelScope.launch {
            slmEngine.unloadModel()
            downloadQueue.enqueue(slmModelStore.downloadRequest())
        }
    }

    fun importSlmModel(uri: Uri) {
        slmError = null
        slmImporting = true
        viewModelScope.launch {
            slmEngine.unloadModel()
            val result = slmModelStore.importLocalModel(uri)
            slmImporting = false
            result.onFailure { slmError = "Couldn't import model: ${it.message}" }
            val customPath = transcriptionStore.benchSlmModelPath.first()
            slmModelReady = slmModelStore.isModelReady(customPath)
            slmModelSummary = slmModelStore.activeModelSummary(customPath)
        }
    }

    fun deleteSlmModel() {
        slmError = null
        viewModelScope.launch {
            slmEngine.unloadModel()
            slmModelStore.deleteModels()
            slmModelReady = false
            slmModelSummary = slmModelStore.activeModelSummary(null)
        }
    }

    fun downloadWakeWordModel() {
        wakeWordError = null
        wakeWordDownloadProgress = 0f
        reportedFailures.remove(BenchWakeWordModelStore.DOWNLOAD_KEY)
        downloadQueue.enqueue(wakeWordModelStore.downloadRequest())
    }

    fun deleteWakeWordModel() {
        wakeWordModelStore.deleteModel()
        wakeWordDownloaded = false
        viewModelScope.launch { transcriptionStore.setWakeWordEnabled(false) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch { transcriptionStore.setWakeWordEnabled(enabled) }
    }

    fun setWakeWordPhrase(phrase: String) {
        viewModelScope.launch { transcriptionStore.setWakeWordPhrase(phrase) }
    }

    fun setWakeWordSensitivity(sensitivity: BenchWakeWordSensitivity) {
        viewModelScope.launch { transcriptionStore.setWakeWordSensitivity(sensitivity) }
    }

    private fun setProgress(variantId: String, progress: Float?) {
        modelRows = modelRows.map { if (it.variant.id == variantId) it.copy(progress = progress) else it }
    }

    fun downloadModel(variant: WhisperModelVariant) {
        modelError = null
        setProgress(variant.id, 0f)
        val request = whisperModelStore.downloadRequest(variant)
        reportedFailures.remove(request.key)
        downloadQueue.enqueue(request)
    }

    fun deleteModel(variant: WhisperModelVariant) {
        whisperModelStore.delete(variant)
        refreshModels()
        refreshAvailability()
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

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

    var onDeviceAvailable by mutableStateOf<Boolean?>(null)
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
}
