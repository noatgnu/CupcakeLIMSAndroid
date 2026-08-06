package info.proteo.cupcakelims.instrument.ui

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
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.navigation.CreateInstrumentRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CreateInstrumentViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val instrumentRepository: InstrumentRepository
) : ViewModel() {

    private val editingServerId: Long? = savedStateHandle.toRoute<CreateInstrumentRoute>().editingServerId
    val isEditing: Boolean get() = editingServerId != null

    var name by mutableStateOf("")
        private set
    var description by mutableStateOf("")
        private set
    var enabled by mutableStateOf(true)
        private set
    var acceptsBookings by mutableStateOf(true)
        private set
    var allowOverlappingBookings by mutableStateOf(false)
        private set
    var isLoaded by mutableStateOf(editingServerId == null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSave: Boolean get() = name.isNotBlank()

    init {
        val id = editingServerId
        if (id != null) {
            viewModelScope.launch {
                val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
                instrumentRepository.getInstrument(instanceId, id)?.let { entity ->
                    name = entity.name
                    description = entity.description.orEmpty()
                    enabled = entity.enabled
                    acceptsBookings = entity.acceptsBookings
                    allowOverlappingBookings = entity.allowOverlappingBookings
                }
                isLoaded = true
            }
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onDescriptionChange(value: String) {
        description = value
    }

    fun onEnabledChange(value: Boolean) {
        enabled = value
    }

    fun onAcceptsBookingsChange(value: Boolean) {
        acceptsBookings = value
        if (!value) allowOverlappingBookings = false
    }

    fun onAllowOverlappingBookingsChange(value: Boolean) {
        allowOverlappingBookings = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val id = editingServerId
            val result = if (id != null) {
                instrumentRepository.updateInstrument(
                    instanceId, id, name.trim(), description.trim().ifBlank { null }, enabled, acceptsBookings, allowOverlappingBookings
                )
            } else {
                instrumentRepository.createInstrument(
                    instanceId, name.trim(), description.trim().ifBlank { null }, enabled, acceptsBookings, allowOverlappingBookings
                )
            }
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
