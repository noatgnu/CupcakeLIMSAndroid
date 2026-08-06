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
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.navigation.ProtocolDetailRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolWithSections
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProtocolDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository
) : ViewModel() {

    val clientId: String = savedStateHandle.toRoute<ProtocolDetailRoute>().clientId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val protocolWithSections: StateFlow<ProtocolWithSections?> = activeContext
        .flatMapLatest { ctx -> protocolRepository.observeProtocolWithSections(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var showAddSectionDialog by mutableStateOf(false)
        private set
    var newSectionDescription by mutableStateOf("")
        private set
    var editingSectionClientId by mutableStateOf<String?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun openAddSectionDialog() {
        editingSectionClientId = null
        newSectionDescription = ""
        showAddSectionDialog = true
    }

    fun openEditSectionDialog(section: ProtocolSectionEntity) {
        editingSectionClientId = section.clientId
        newSectionDescription = section.sectionDescription.orEmpty()
        showAddSectionDialog = true
    }

    fun dismissAddSectionDialog() {
        showAddSectionDialog = false
    }

    fun onNewSectionDescriptionChange(value: String) {
        newSectionDescription = value
    }

    fun saveSection() {
        if (newSectionDescription.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val editingClientId = editingSectionClientId
            val result = if (editingClientId != null) {
                protocolRepository.updateSection(instanceId, editingClientId, newSectionDescription.trim())
            } else {
                protocolRepository.createSection(instanceId, clientId, newSectionDescription.trim())
            }
            isSaving = false
            result.fold(
                onSuccess = { showAddSectionDialog = false },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteSection(sectionClientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            protocolRepository.deleteSection(instanceId, sectionClientId).onFailure { error ->
                errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        }
    }

    var showDeleteProtocolDialog by mutableStateOf(false)
        private set
    var isDeletingProtocol by mutableStateOf(false)
        private set

    fun openDeleteProtocolDialog() {
        showDeleteProtocolDialog = true
    }

    fun dismissDeleteProtocolDialog() {
        showDeleteProtocolDialog = false
    }

    fun deleteProtocol(onDeleted: () -> Unit) {
        viewModelScope.launch {
            isDeletingProtocol = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = protocolRepository.deleteProtocol(instanceId, clientId)
            isDeletingProtocol = false
            showDeleteProtocolDialog = false
            result.fold(
                onSuccess = { onDeleted() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
