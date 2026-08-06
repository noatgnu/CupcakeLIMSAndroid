package info.proteo.cupcakelims.storage.ui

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
import info.proteo.cupcakelims.navigation.CreateStorageLocationRoute
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

val STORAGE_LOCATION_TYPE_OPTIONS = listOf("shelf", "box", "fridge", "freezer", "room", "building", "floor", "other")

@HiltViewModel
class CreateStorageLocationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val locationRepository: StorageLocationRepository
) : ViewModel() {

    private val route = savedStateHandle.toRoute<CreateStorageLocationRoute>()
    private val parentServerId: Long? = route.parentServerId
    private val editingServerId: Long? = route.editingServerId
    val isEditing: Boolean get() = editingServerId != null

    var name by mutableStateOf("")
        private set
    var objectType by mutableStateOf(STORAGE_LOCATION_TYPE_OPTIONS.first())
        private set
    var description by mutableStateOf("")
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
                locationRepository.getLocation(instanceId, id)?.let { entity ->
                    name = entity.name
                    objectType = entity.objectType
                    description = entity.description.orEmpty()
                }
                isLoaded = true
            }
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onObjectTypeChange(value: String) {
        objectType = value
    }

    fun onDescriptionChange(value: String) {
        description = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val id = editingServerId
            val result = if (id != null) {
                locationRepository.updateLocation(
                    instanceId, id, name.trim(), objectType, description.trim().ifBlank { null }, parentServerId
                )
            } else {
                locationRepository.createLocation(
                    instanceId, name.trim(), objectType, description.trim().ifBlank { null }, parentServerId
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
