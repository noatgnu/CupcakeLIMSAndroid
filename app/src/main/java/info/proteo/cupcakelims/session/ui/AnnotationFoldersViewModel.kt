package info.proteo.cupcakelims.session.ui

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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.session.data.AnnotationFolderDto
import info.proteo.cupcakelims.session.data.AnnotationFolderRepository
import info.proteo.cupcakelims.session.data.FolderAnnotationDto
import info.proteo.cupcakelims.session.data.SessionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel(assistedFactory = AnnotationFoldersViewModel.Factory::class)
class AnnotationFoldersViewModel @AssistedInject constructor(
    @Assisted private val sessionClientId: String,
    @Assisted private val folderId: Long?,
    private val instanceRepository: InstanceRepository,
    private val sessionRepository: SessionRepository,
    private val annotationFolderRepository: AnnotationFolderRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(sessionClientId: String, folderId: Long?): AnnotationFoldersViewModel
    }

    private suspend fun currentInstanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    var currentFolder by mutableStateOf<AnnotationFolderDto?>(null)
        private set
    var folders by mutableStateOf<List<AnnotationFolderDto>>(emptyList())
        private set
    var notes by mutableStateOf<List<FolderAnnotationDto>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val isRoot: Boolean get() = folderId == null

    var showNewFolderDialog by mutableStateOf(false)
        private set
    var newFolderName by mutableStateOf("")
        private set

    var showNewNoteDialog by mutableStateOf(false)
        private set
    var newNoteText by mutableStateOf("")
        private set

    var renamingFolder by mutableStateOf<AnnotationFolderDto?>(null)
        private set
    var renameFolderName by mutableStateOf("")
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = currentInstanceId()
            if (folderId == null) {
                val sessionServerId = sessionRepository.getSession(instanceId, sessionClientId)?.serverId
                if (sessionServerId == null) {
                    isLoading = false
                    errorMessage = "Session must be synced online before browsing folders."
                    return@launch
                }
                currentFolder = null
                val result = annotationFolderRepository.listRootFolders(instanceId, sessionServerId)
                isLoading = false
                result.fold(
                    onSuccess = { list -> folders = list; notes = emptyList() },
                    onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
            } else {
                val folderResult = annotationFolderRepository.getFolder(instanceId, folderId)
                val childrenResult = annotationFolderRepository.getFolderChildren(instanceId, folderId)
                isLoading = false
                folderResult.onSuccess { currentFolder = it }
                childrenResult.fold(
                    onSuccess = { response -> folders = response.folders; notes = response.annotations },
                    onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
            }
        }
    }

    fun openNewFolderDialog() {
        newFolderName = ""
        showNewFolderDialog = true
    }

    fun dismissNewFolderDialog() {
        showNewFolderDialog = false
    }

    fun onNewFolderNameChange(value: String) {
        newFolderName = value
    }

    fun createFolder() {
        val name = newFolderName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            val result = if (folderId == null) {
                val sessionServerId = sessionRepository.getSession(instanceId, sessionClientId)?.serverId
                if (sessionServerId == null) {
                    errorMessage = "Session must be synced online before creating folders."
                    return@launch
                }
                annotationFolderRepository.createRootFolder(instanceId, sessionServerId, name)
            } else {
                annotationFolderRepository.createSubfolder(instanceId, folderId, name)
            }
            showNewFolderDialog = false
            result.fold(
                onSuccess = { load() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openNewNoteDialog() {
        newNoteText = ""
        showNewNoteDialog = true
    }

    fun dismissNewNoteDialog() {
        showNewNoteDialog = false
    }

    fun onNewNoteTextChange(value: String) {
        newNoteText = value
    }

    fun createNote() {
        val text = newNoteText.trim()
        val targetFolderId = folderId ?: return
        if (text.isEmpty()) return
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            val result = annotationFolderRepository.createNote(instanceId, targetFolderId, text)
            showNewNoteDialog = false
            result.fold(
                onSuccess = { load() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openRenameDialog(folder: AnnotationFolderDto) {
        renamingFolder = folder
        renameFolderName = folder.folderName
    }

    fun dismissRenameDialog() {
        renamingFolder = null
    }

    fun onRenameFolderNameChange(value: String) {
        renameFolderName = value
    }

    fun renameFolder() {
        val folder = renamingFolder ?: return
        val name = renameFolderName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            val result = annotationFolderRepository.renameFolder(instanceId, folder.id, name)
            renamingFolder = null
            result.fold(
                onSuccess = { load() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    data class MoveDestination(val folderId: Long?, val name: String)

    var movingFolder by mutableStateOf<AnnotationFolderDto?>(null)
        private set
    var movePath by mutableStateOf<List<MoveDestination>>(emptyList())
        private set
    var moveCandidates by mutableStateOf<List<AnnotationFolderDto>>(emptyList())
        private set
    var isMoveLoading by mutableStateOf(false)
        private set
    var isMoving by mutableStateOf(false)
        private set
    var moveErrorMessage by mutableStateOf<String?>(null)
        private set

    val moveDestinationId: Long? get() = movePath.lastOrNull()?.folderId
    val moveDestinationName: String get() = movePath.lastOrNull()?.name ?: "Session"
    val canMoveUp: Boolean get() = movePath.size > 1

    fun openMoveDialog(folder: AnnotationFolderDto) {
        movingFolder = folder
        movePath = listOf(MoveDestination(null, "Session"))
        moveErrorMessage = null
        loadMoveCandidates()
    }

    fun dismissMoveDialog() {
        movingFolder = null
        moveCandidates = emptyList()
        movePath = emptyList()
    }

    fun enterMoveDestination(folder: AnnotationFolderDto) {
        movePath = movePath + MoveDestination(folder.id, folder.folderName)
        loadMoveCandidates()
    }

    fun moveUpOneLevel() {
        if (!canMoveUp) return
        movePath = movePath.dropLast(1)
        loadMoveCandidates()
    }

    private fun loadMoveCandidates() {
        viewModelScope.launch {
            isMoveLoading = true
            moveErrorMessage = null
            val instanceId = currentInstanceId()
            val destinationId = moveDestinationId
            val result = if (destinationId == null) {
                val sessionServerId = sessionRepository.getSession(instanceId, sessionClientId)?.serverId
                if (sessionServerId == null) {
                    isMoveLoading = false
                    moveErrorMessage = "Session must be synced online before moving folders."
                    return@launch
                }
                annotationFolderRepository.listRootFolders(instanceId, sessionServerId)
            } else {
                annotationFolderRepository.getFolderChildren(instanceId, destinationId).map { it.folders }
            }
            isMoveLoading = false
            result.fold(
                onSuccess = { list -> moveCandidates = list },
                onFailure = { error -> moveErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun confirmMove() {
        val folder = movingFolder ?: return
        val destinationId = moveDestinationId
        if (destinationId == folder.parentFolder) {
            dismissMoveDialog()
            return
        }
        viewModelScope.launch {
            isMoving = true
            moveErrorMessage = null
            val instanceId = currentInstanceId()
            val sessionServerId = sessionRepository.getSession(instanceId, sessionClientId)?.serverId
            if (sessionServerId == null) {
                isMoving = false
                moveErrorMessage = "Session must be synced online before moving folders."
                return@launch
            }
            val result = annotationFolderRepository.moveFolder(instanceId, sessionServerId, folder.id, destinationId)
            isMoving = false
            result.fold(
                onSuccess = {
                    dismissMoveDialog()
                    load()
                },
                onFailure = { error -> moveErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteFolder(folder: AnnotationFolderDto) {
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            val result = annotationFolderRepository.deleteFolder(instanceId, folder.id)
            result.fold(
                onSuccess = { load() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
