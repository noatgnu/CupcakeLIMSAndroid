package info.proteo.cupcakelims.session.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CreateSessionViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository,
    projectRepository: ProjectRepository,
    protocolRepository: ProtocolRepository
) : ViewModel() {
    val availableProjects = instanceRepository.activeContext
        .flatMapLatest { projectRepository.observeAvailableProjects(it.instanceIdOrNull()) }
        .map { projects -> projects.filter { it.serverId != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())


    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val availableProtocols: StateFlow<List<ProtocolEntity>> = activeContext
        .flatMapLatest { ctx -> protocolRepository.observeAvailableProtocols(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var selectedProjectIds by mutableStateOf<List<Long>>(emptyList())
        private set

    fun selectProjects(ids: List<Long>) {
        selectedProjectIds = ids
    }

    var name by mutableStateOf("")
        private set
    var enabled by mutableStateOf(false)
        private set
    var selectedProtocolClientIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun onNameChange(value: String) {
        name = value
    }

    fun onEnabledChange(value: Boolean) {
        enabled = value
    }

    fun toggleProtocol(clientId: String) {
        selectedProtocolClientIds = if (clientId in selectedProtocolClientIds) {
            selectedProtocolClientIds - clientId
        } else {
            selectedProtocolClientIds + clientId
        }
    }

    fun save(onSaved: () -> Unit) {
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createSession(
                instanceId = instanceId,
                name = name.trim().ifBlank { null },
                enabled = enabled,
                protocolClientIds = selectedProtocolClientIds.toList(),
                projectIds = selectedProjectIds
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
