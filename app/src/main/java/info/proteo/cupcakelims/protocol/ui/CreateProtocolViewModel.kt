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
class CreateProtocolViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository
) : ViewModel() {

    var title by mutableStateOf("")
        private set
    var description by mutableStateOf("")
        private set
    var enabled by mutableStateOf(false)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSave: Boolean get() = title.isNotBlank()

    fun onTitleChange(value: String) {
        title = value
    }

    fun onDescriptionChange(value: String) {
        description = value
    }

    fun onEnabledChange(value: Boolean) {
        enabled = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = protocolRepository.createProtocol(
                instanceId = instanceId,
                title = title.trim(),
                description = description.trim().ifBlank { null },
                enabled = enabled
            )
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error ->
                    val message = (error as? ApiError)?.userFacingMessage ?: error.message
                    errorMessage = "Saved locally, but couldn't sync: $message"
                }
            )
        }
    }
}
