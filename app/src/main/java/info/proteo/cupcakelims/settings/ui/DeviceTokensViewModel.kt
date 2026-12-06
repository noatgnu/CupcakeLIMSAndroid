package info.proteo.cupcakelims.settings.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.DeviceTokenDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

val DEVICE_TOKEN_PERMISSION_OPTIONS = listOf("read", "write")
private const val PAGE_SIZE = 25

@HiltViewModel
class DeviceTokensViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val authRepository: AuthRepository,
    private val secureTokenStore: SecureTokenStore
) : ViewModel() {

    private suspend fun currentInstanceId(): String? = withContext(Dispatchers.Main.immediate) {
        instanceRepository.activeContext.first().instanceIdOrNull()
    }

    private suspend fun currentDeviceToken(): String? = secureTokenStore.deviceToken(currentInstanceId())

    var tokens by mutableStateOf<List<DeviceTokenDto>>(emptyList())
        private set
    var totalCount by mutableStateOf(0)
        private set
    var offset by mutableStateOf(0)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var revealedTokenIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    var showDeleteConfirm by mutableStateOf(false)
        private set
    private var pendingDeleteToken: DeviceTokenDto? = null
    var isDeletingToken by mutableStateOf(false)
        private set

    var didSignOut by mutableStateOf(false)
        private set

    var showCreateDialog by mutableStateOf(false)
        private set
    var newTokenLabel by mutableStateOf("")
        private set
    var newTokenDescription by mutableStateOf("")
        private set
    var newTokenPermission by mutableStateOf(DEVICE_TOKEN_PERMISSION_OPTIONS.last())
        private set
    var isCreatingToken by mutableStateOf(false)
        private set
    var createErrorMessage by mutableStateOf<String?>(null)
        private set
    var createdToken by mutableStateOf<DeviceTokenDto?>(null)
        private set

    init {
        loadPage(0)
    }

    fun loadPage(newOffset: Int) {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = currentInstanceId()
            authRepository.fetchDeviceTokens(instanceId, newOffset, PAGE_SIZE).fold(
                onSuccess = { page ->
                    tokens = page.results
                    totalCount = page.count
                    offset = newOffset
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isLoading = false
        }
    }

    fun nextPage() {
        if (offset + PAGE_SIZE < totalCount) loadPage(offset + PAGE_SIZE)
    }

    fun previousPage() {
        if (offset > 0) loadPage((offset - PAGE_SIZE).coerceAtLeast(0))
    }

    fun toggleReveal(tokenId: Long) {
        revealedTokenIds = if (tokenId in revealedTokenIds) revealedTokenIds - tokenId else revealedTokenIds + tokenId
    }

    fun rotate(tokenId: Long) {
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            authRepository.rotateDeviceToken(instanceId, tokenId).fold(
                onSuccess = { loadPage(offset) },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun toggle(tokenId: Long) {
        viewModelScope.launch {
            val instanceId = currentInstanceId()
            authRepository.toggleDeviceToken(instanceId, tokenId).fold(
                onSuccess = { loadPage(offset) },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun requestDelete(token: DeviceTokenDto) {
        viewModelScope.launch {
            if (token.token == currentDeviceToken()) {
                pendingDeleteToken = token
                showDeleteConfirm = true
            } else {
                deleteToken(token)
            }
        }
    }

    fun dismissDeleteConfirm() {
        showDeleteConfirm = false
        pendingDeleteToken = null
    }

    fun confirmDelete() {
        val token = pendingDeleteToken ?: return
        showDeleteConfirm = false
        deleteToken(token)
    }

    private fun deleteToken(token: DeviceTokenDto) {
        viewModelScope.launch {
            isDeletingToken = true
            val instanceId = currentInstanceId()
            authRepository.deleteDeviceToken(instanceId, token.id, token.token).fold(
                onSuccess = { signedOutCurrentDevice ->
                    isDeletingToken = false
                    if (signedOutCurrentDevice) {
                        didSignOut = true
                    } else {
                        loadPage(offset)
                    }
                },
                onFailure = { error ->
                    isDeletingToken = false
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    fun openCreateDialog() {
        newTokenLabel = ""
        newTokenDescription = ""
        newTokenPermission = DEVICE_TOKEN_PERMISSION_OPTIONS.last()
        createErrorMessage = null
        createdToken = null
        showCreateDialog = true
    }

    fun dismissCreateDialog() {
        showCreateDialog = false
        if (createdToken != null) loadPage(offset)
    }

    fun onNewTokenLabelChange(value: String) {
        newTokenLabel = value
    }

    fun onNewTokenDescriptionChange(value: String) {
        newTokenDescription = value
    }

    fun onNewTokenPermissionChange(value: String) {
        newTokenPermission = value
    }

    fun createToken() {
        if (newTokenLabel.isBlank()) return
        viewModelScope.launch {
            isCreatingToken = true
            createErrorMessage = null
            val instanceId = currentInstanceId()
            authRepository.createDeviceTokenForAccount(
                instanceId, newTokenLabel.trim(), newTokenDescription.trim().ifBlank { null }, newTokenPermission
            ).fold(
                onSuccess = { dto -> createdToken = dto },
                onFailure = { error -> createErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isCreatingToken = false
        }
    }
}
