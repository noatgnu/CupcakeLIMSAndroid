package info.proteo.cupcakelims.session.ui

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
import info.proteo.cupcakelims.navigation.EditSessionRoute
import info.proteo.cupcakelims.session.data.SessionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EditSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository
) : ViewModel() {

    private val clientId: String = savedStateHandle.toRoute<EditSessionRoute>().clientId

    var name by mutableStateOf("")
        private set
    var enabled by mutableStateOf(false)
        private set
    var isLoaded by mutableStateOf(false)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            sessionRepository.getSession(instanceId, clientId)?.let { entity ->
                name = entity.name.orEmpty()
                enabled = entity.enabled
            }
            isLoaded = true
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onEnabledChange(value: Boolean) {
        enabled = value
    }

    fun save(onSaved: () -> Unit) {
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = sessionRepository.updateSession(
                instanceId = instanceId,
                clientId = clientId,
                name = name.trim().ifBlank { null },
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
