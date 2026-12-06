package info.proteo.cupcakelims.protocolsio.ui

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
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOSessionExportStatusEntryDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ProtocolsIOSessionExportViewModel.Factory::class)
class ProtocolsIOSessionExportViewModel @AssistedInject constructor(
    @Assisted private val sessionServerId: Long,
    private val repository: ProtocolsIORepository,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(sessionServerId: Long): ProtocolsIOSessionExportViewModel
    }

    private suspend fun currentInstanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    var entries by mutableStateOf<List<ProtocolsIOSessionExportStatusEntryDto>>(emptyList())
        private set
    var selectedProtocolIds by mutableStateOf<Set<Long>>(emptySet())
        private set
    var newRuns by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(true)
        private set
    var isExporting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var queuedMessage by mutableStateOf<String?>(null)
        private set

    init {
        loadStatus()
    }

    fun toggleProtocolSelected(protocolId: Long) {
        selectedProtocolIds = if (protocolId in selectedProtocolIds) {
            selectedProtocolIds - protocolId
        } else {
            selectedProtocolIds + protocolId
        }
    }

    fun onNewRunsChange(value: Boolean) {
        newRuns = value
    }

    fun loadStatus() {
        viewModelScope.launch {
            isLoading = true
            val instanceId = currentInstanceId()
            repository.sessionStatus(instanceId, sessionServerId).fold(
                onSuccess = { result ->
                    entries = result
                    selectedProtocolIds = result.filter { it.protocolExport != null || it.run != null }
                        .map { it.protocol }
                        .toSet()
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }

    fun export() {
        if (selectedProtocolIds.isEmpty()) return
        viewModelScope.launch {
            isExporting = true
            errorMessage = null
            val instanceId = currentInstanceId()
            repository.exportSession(
                instanceId,
                sessionServerId,
                protocolIds = selectedProtocolIds.toList(),
                newRuns = newRuns
            ).fold(
                onSuccess = { taskId ->
                    queuedMessage = "Export queued (task ${taskId.take(8)}…). Check Async Tasks for progress."
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isExporting = false
        }
    }
}
