package info.proteo.cupcakelims.protocolsio.ui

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
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOBrowseItemDto
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOWorkspaceDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class ProtocolsIOBrowseLevel {
    data object Workspaces : ProtocolsIOBrowseLevel()
    data class Workspace(val uri: String, val title: String) : ProtocolsIOBrowseLevel()
    data class Folder(val guid: String, val title: String) : ProtocolsIOBrowseLevel()
}

@HiltViewModel
class ProtocolsIOBrowseViewModel @Inject constructor(
    private val repository: ProtocolsIORepository,
    private val protocolRepository: ProtocolRepository,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    private suspend fun currentInstanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    private val backStack = mutableListOf<ProtocolsIOBrowseLevel>()

    var level by mutableStateOf<ProtocolsIOBrowseLevel>(ProtocolsIOBrowseLevel.Workspaces)
        private set
    var canGoBackWithinBrowse by mutableStateOf(false)
        private set

    var workspaces by mutableStateOf<List<ProtocolsIOWorkspaceDto>>(emptyList())
        private set
    var items by mutableStateOf<List<ProtocolsIOBrowseItemDto>>(emptyList())
        private set
    var page by mutableStateOf(1)
        private set
    var hasNext by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var isImporting by mutableStateOf(false)
        private set
    var importedClientId by mutableStateOf<String?>(null)
        private set

    var searchText by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<ProtocolsIOBrowseItemDto>>(emptyList())
        private set
    private var searchJob: Job? = null

    init {
        load()
    }

    fun onSearchTextChange(value: String) {
        searchText = value
        searchJob?.cancel()
        if (value.isBlank()) {
            searchResults = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            isLoading = true
            val instanceId = currentInstanceId()
            repository.search(instanceId, value.trim()).fold(
                onSuccess = { searchResults = it.items },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }

    fun openWorkspace(uri: String, title: String) {
        backStack.add(level)
        level = ProtocolsIOBrowseLevel.Workspace(uri, title)
        canGoBackWithinBrowse = true
        page = 1
        load()
    }

    fun openFolder(guid: String, title: String) {
        backStack.add(level)
        level = ProtocolsIOBrowseLevel.Folder(guid, title)
        canGoBackWithinBrowse = true
        page = 1
        load()
    }

    fun goBackWithinBrowse(): Boolean {
        val previous = backStack.removeLastOrNull() ?: return false
        level = previous
        canGoBackWithinBrowse = backStack.isNotEmpty()
        page = 1
        load()
        return true
    }

    fun nextPage() {
        if (!hasNext) return
        page += 1
        load()
    }

    fun previousPage() {
        if (page <= 1) return
        page -= 1
        load()
    }

    fun load() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = currentInstanceId()
            when (val currentLevel = level) {
                is ProtocolsIOBrowseLevel.Workspaces -> repository.workspaces(instanceId, page).fold(
                    onSuccess = { workspaces = it.items; hasNext = it.hasNext },
                    onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
                is ProtocolsIOBrowseLevel.Workspace -> repository.workspaceItems(instanceId, currentLevel.uri, page).fold(
                    onSuccess = { items = it.items; hasNext = it.hasNext },
                    onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
                is ProtocolsIOBrowseLevel.Folder -> repository.folderItems(instanceId, currentLevel.guid, page).fold(
                    onSuccess = { items = it.items; hasNext = it.hasNext },
                    onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
            }
            isLoading = false
        }
    }

    fun importProtocol(item: ProtocolsIOBrowseItemDto) {
        val reference = item.uri ?: return
        viewModelScope.launch {
            isImporting = true
            errorMessage = null
            val instanceId = currentInstanceId()
            protocolRepository.importFromProtocolsIoAccount(instanceId, reference).fold(
                onSuccess = { clientId -> importedClientId = clientId },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isImporting = false
        }
    }
}
