package info.proteo.cupcakelims.project.ui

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
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ProjectDetailViewModel.Factory::class)
class ProjectDetailViewModel @AssistedInject constructor(
    @Assisted val clientId: String,
    private val instanceRepository: InstanceRepository,
    private val projectRepository: ProjectRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(clientId: String): ProjectDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val project: StateFlow<ProjectEntity?> = activeContext
        .flatMapLatest { ctx -> projectRepository.observeProject(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var showDeleteDialog by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var isEditing by mutableStateOf(false)
        private set
    var editName by mutableStateOf("")
        private set
    var editDescription by mutableStateOf("")
        private set

    fun openEdit() {
        val current = project.value
        editName = current?.projectName.orEmpty()
        editDescription = current?.projectDescription.orEmpty()
        isEditing = true
    }

    fun dismissEdit() {
        isEditing = false
    }

    fun onEditNameChange(value: String) {
        editName = value
    }

    fun onEditDescriptionChange(value: String) {
        editDescription = value
    }

    fun saveEdit() {
        val name = editName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            val result = projectRepository.updateProject(
                instanceId, clientId, name, editDescription.trim().ifBlank { null }
            )
            isEditing = false
            result.onFailure { error ->
                errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        }
    }

    fun openDeleteDialog() {
        showDeleteDialog = true
    }

    fun dismissDeleteDialog() {
        showDeleteDialog = false
    }

    fun deleteProject(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            val result = projectRepository.deleteProject(instanceId, clientId)
            showDeleteDialog = false
            result.fold(
                onSuccess = { onDeleted() },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    fun dismissError() {
        errorMessage = null
    }
}
