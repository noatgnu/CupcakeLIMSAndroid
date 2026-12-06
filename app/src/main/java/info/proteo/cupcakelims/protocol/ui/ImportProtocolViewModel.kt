package info.proteo.cupcakelims.protocol.ui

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
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ImportProtocolViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository
) : ViewModel() {

    var url by mutableStateOf("")
        private set
    var isImporting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var importedClientId by mutableStateOf<String?>(null)
        private set

    val canImport: Boolean
        get() = url.isNotBlank() && !isImporting

    fun onUrlChange(value: String) {
        url = value
    }

    fun dismissError() {
        errorMessage = null
    }

    fun import() {
        if (!canImport) return
        viewModelScope.launch {
            isImporting = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = protocolRepository.importFromProtocolsIo(instanceId, url)
            isImporting = false
            result.fold(
                onSuccess = { clientId -> importedClientId = clientId },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage
                        ?: error.message
                        ?: "Couldn't import that protocol."
                }
            )
        }
    }
}
