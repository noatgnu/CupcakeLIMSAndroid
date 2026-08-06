package info.proteo.cupcakelims.protocol.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.navigation.EditProtocolRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EditProtocolViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository
) : ViewModel() {

    private val clientId: String = savedStateHandle.toRoute<EditProtocolRoute>().clientId

    var title by mutableStateOf("")
        private set
    var description by mutableStateOf("")
        private set
    var enabled by mutableStateOf(false)
        private set
    var isLoaded by mutableStateOf(false)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSave: Boolean get() = title.isNotBlank()

    init {
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            protocolRepository.getProtocol(instanceId, clientId)?.let { entity ->
                title = entity.protocolTitle
                description = entity.protocolDescription.orEmpty()
                enabled = entity.enabled
            }
            isLoaded = true
        }
    }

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
            val result = protocolRepository.updateProtocol(
                instanceId = instanceId,
                clientId = clientId,
                title = title.trim(),
                description = description.trim().ifBlank { null },
                enabled = enabled
            )
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
