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
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.navigation.SessionDetailRoute
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository,
    protocolRepository: ProtocolRepository
) : ViewModel() {

    val clientId: String = savedStateHandle.toRoute<SessionDetailRoute>().clientId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val session: StateFlow<SessionEntity?> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeSession(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val protocolsWithSections: StateFlow<List<ProtocolWithSectionsAndSteps>> = session
        .map { it?.protocolClientIds.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { protocolClientIds ->
            val instanceId = activeContext.value.instanceIdOrNull()
            if (protocolClientIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(protocolClientIds.map { protocolRepository.observeProtocolWithSectionsAndSteps(instanceId, it) }) { array ->
                    array.filterNotNull().toList()
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stepAnnotations: StateFlow<Map<String, List<StepAnnotationEntity>>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeStepAnnotations(ctx.instanceIdOrNull(), clientId) }
        .map { list -> list.groupBy { it.stepClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    var hideScratched by mutableStateOf(false)
        private set

    var noteDialogStepClientId by mutableStateOf<String?>(null)
        private set
    var noteText by mutableStateOf("")
        private set
    var isSavingNote by mutableStateOf(false)
        private set
    var noteErrorMessage by mutableStateOf<String?>(null)
        private set

    var annotationPendingDelete by mutableStateOf<StepAnnotationEntity?>(null)
        private set

    private var stepAnnotationsRefreshed = false

    var showDeleteDialog by mutableStateOf(false)
        private set
    var isDeleting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            session.collect { current ->
                if (current?.serverId != null && !stepAnnotationsRefreshed) {
                    stepAnnotationsRefreshed = true
                    val instanceId = activeContext.value.instanceIdOrNull()
                    sessionRepository.refetchStepAnnotations(instanceId, clientId, current.serverId)
                }
            }
        }
    }

    fun toggleHideScratched() {
        hideScratched = !hideScratched
    }

    fun openAddNoteDialog(stepClientId: String) {
        noteDialogStepClientId = stepClientId
        noteText = ""
        noteErrorMessage = null
    }

    fun dismissAddNoteDialog() {
        noteDialogStepClientId = null
    }

    fun onNoteTextChange(value: String) {
        noteText = value
    }

    fun saveNote() {
        val stepClientId = noteDialogStepClientId ?: return
        if (noteText.isBlank()) return
        viewModelScope.launch {
            isSavingNote = true
            noteErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.createStepAnnotation(instanceId, clientId, stepClientId, noteText.trim())
            isSavingNote = false
            result.fold(
                onSuccess = { noteDialogStepClientId = null },
                onFailure = { error -> noteErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun toggleScratched(annotation: StepAnnotationEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            sessionRepository.setStepAnnotationScratched(instanceId, annotation.clientId, !annotation.scratched).fold(
                onSuccess = {},
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestDeleteAnnotation(annotation: StepAnnotationEntity) {
        annotationPendingDelete = annotation
    }

    fun dismissDeleteAnnotation() {
        annotationPendingDelete = null
    }

    fun confirmDeleteAnnotation() {
        val annotation = annotationPendingDelete ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.deleteStepAnnotation(instanceId, annotation.clientId)
            annotationPendingDelete = null
            result.onFailure { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        }
    }

    fun openDeleteDialog() {
        showDeleteDialog = true
    }

    fun dismissDeleteDialog() {
        showDeleteDialog = false
    }

    fun deleteSession(onDeleted: () -> Unit) {
        viewModelScope.launch {
            isDeleting = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = sessionRepository.deleteSession(instanceId, clientId)
            isDeleting = false
            showDeleteDialog = false
            result.fold(
                onSuccess = { onDeleted() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
