package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.metadata.data.ColumnOverrideAlgorithm
import info.proteo.cupcakelims.metadata.data.ColumnOverrideChoice
import info.proteo.cupcakelims.metadata.data.ColumnOverrideCommitResult
import info.proteo.cupcakelims.metadata.data.ColumnOverrideMapping
import info.proteo.cupcakelims.metadata.data.ColumnOverrideOptions
import info.proteo.cupcakelims.metadata.data.ColumnOverridePreview
import info.proteo.cupcakelims.metadata.data.MetadataToolsRepository
import info.proteo.cupcakelims.metadata.data.OverrideFile
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ColumnOverrideStep { PickFile, Mapping, Preview, Done }

@HiltViewModel
class ColumnOverrideViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: MetadataToolsRepository
) : ViewModel() {
    var step by mutableStateOf(ColumnOverrideStep.PickFile)
        private set
    var file by mutableStateOf<OverrideFile?>(null)
        private set
    var algorithm by mutableStateOf(ColumnOverrideAlgorithm.Name)
        private set
    var options by mutableStateOf(ColumnOverrideOptions())
    var mapping by mutableStateOf<ColumnOverrideMapping?>(null)
        private set
    var fileRowCount by mutableIntStateOf(0)
        private set
    var tableSampleCount by mutableIntStateOf(0)
        private set
    var preview by mutableStateOf<ColumnOverridePreview?>(null)
        private set
    var result by mutableStateOf<ColumnOverrideCommitResult?>(null)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    fun chooseFile(tableId: Long, name: String, read: () -> ByteArray?) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
            if (bytes == null || bytes.isEmpty()) {
                errorMessage = "Could not read $name."
                return@launch
            }
            file = OverrideFile(name, bytes)
            suggest(tableId)
        }
    }

    fun changeAlgorithm(tableId: Long, value: ColumnOverrideAlgorithm) {
        algorithm = value
        if (file != null) viewModelScope.launch { suggest(tableId) }
    }

    private suspend fun suggest(tableId: Long) {
        val current = file ?: return
        isBusy = true
        errorMessage = null
        repository.suggestColumnMapping(instanceId(), tableId, current, algorithm).fold(
            onSuccess = {
                mapping = ColumnOverrideMapping.from(it)
                fileRowCount = it.fileRowCount
                tableSampleCount = it.tableSampleCount
                step = ColumnOverrideStep.Mapping
            },
            onFailure = { errorMessage = message(it) }
        )
        isBusy = false
    }

    fun choose(fileColIndex: Int, choice: ColumnOverrideChoice) {
        mapping = mapping?.with(fileColIndex, choice)
    }

    fun preview(tableId: Long) {
        val current = file ?: return
        val currentMapping = mapping ?: return
        viewModelScope.launch {
            isBusy = true
            errorMessage = null
            repository.previewColumnOverride(instanceId(), tableId, current, currentMapping, options).fold(
                onSuccess = {
                    preview = it
                    step = ColumnOverrideStep.Preview
                },
                onFailure = { errorMessage = message(it) }
            )
            isBusy = false
        }
    }

    fun commit(tableId: Long, onApplied: () -> Unit) {
        val current = file ?: return
        val currentMapping = mapping ?: return
        viewModelScope.launch {
            isBusy = true
            errorMessage = null
            repository.commitColumnOverride(instanceId(), tableId, current, currentMapping, options).fold(
                onSuccess = {
                    result = it
                    step = ColumnOverrideStep.Done
                    onApplied()
                },
                onFailure = { errorMessage = message(it) }
            )
            isBusy = false
        }
    }

    fun back() {
        step = when (step) {
            ColumnOverrideStep.Preview -> ColumnOverrideStep.Mapping
            ColumnOverrideStep.Mapping -> ColumnOverrideStep.PickFile
            else -> step
        }
    }

    fun dismissError() {
        errorMessage = null
    }

    private fun message(error: Throwable): String = (error as? ApiError)?.userFacingMessage ?: error.message ?: "Request failed"
}
