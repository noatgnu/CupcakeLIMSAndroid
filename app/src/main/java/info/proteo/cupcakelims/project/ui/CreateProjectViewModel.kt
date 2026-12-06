package info.proteo.cupcakelims.project.ui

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
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CreateProjectViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val projectRepository: ProjectRepository
) : ViewModel() {

    var name by mutableStateOf("")
        private set
    var description by mutableStateOf("")
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun onNameChange(value: String) {
        name = value
    }

    fun onDescriptionChange(value: String) {
        description = value
    }

    fun save(onSaved: () -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = projectRepository.createProject(
                instanceId, name.trim(), description.trim().ifBlank { null }
            )
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }
}
