package info.proteo.cupcakelims.access.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.access.data.AccessRepository
import info.proteo.cupcakelims.access.data.AccessRole
import info.proteo.cupcakelims.access.data.AccessState
import info.proteo.cupcakelims.access.data.AccessTarget
import info.proteo.cupcakelims.access.data.Grantee
import info.proteo.cupcakelims.access.data.UpdateAccessRequest
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.access.data.applyRemoval
import info.proteo.cupcakelims.access.data.applyRoleAssignment
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val USER_SEARCH_DEBOUNCE_MS = 300L

@HiltViewModel(assistedFactory = AccessManagementViewModel.Factory::class)
class AccessManagementViewModel @AssistedInject constructor(
    @Assisted private val target: AccessTarget,
    private val instanceRepository: InstanceRepository,
    private val accessRepository: AccessRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(target: AccessTarget): AccessManagementViewModel
    }

    var state by mutableStateOf(AccessState())
        private set
    var isLoading by mutableStateOf(true)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var searchText by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<UserDto>>(emptyList())
        private set
    var isSearching by mutableStateOf(false)
        private set

    private var searchJob: Job? = null

    init {
        load()
    }

    private suspend fun currentInstanceId(): String? =
        instanceRepository.activeContext.first().instanceIdOrNull()

    fun dismissError() {
        errorMessage = null
    }

    fun load() {
        viewModelScope.launch {
            isLoading = true
            val result = accessRepository.loadAccess(currentInstanceId(), target)
            isLoading = false
            result.fold(
                onSuccess = { state = it },
                onFailure = { errorMessage = (it as? ApiError)?.userFacingMessage ?: it.message }
            )
        }
    }

    fun onSearchTextChange(value: String) {
        searchText = value
        searchJob?.cancel()
        if (value.isBlank()) {
            searchResults = emptyList()
            isSearching = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(USER_SEARCH_DEBOUNCE_MS)
            isSearching = true
            searchResults = accessRepository.searchUsers(currentInstanceId(), value)
            isSearching = false
        }
    }

    fun addUser(user: UserDto, role: AccessRole) {
        val request = applyRoleAssignment(state, user.id, role)
        save(request) {
            searchText = ""
            searchResults = emptyList()
        }
    }

    fun removeGrantee(grantee: Grantee, role: AccessRole) {
        save(applyRemoval(state, grantee.id, role))
    }

    private fun save(
        request: UpdateAccessRequest,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            isSaving = true
            val result = accessRepository.updateAccess(currentInstanceId(), target, request)
            isSaving = false
            result.fold(
                onSuccess = {
                    state = it
                    onSuccess()
                },
                onFailure = { errorMessage = (it as? ApiError)?.userFacingMessage ?: it.message }
            )
        }
    }
}
