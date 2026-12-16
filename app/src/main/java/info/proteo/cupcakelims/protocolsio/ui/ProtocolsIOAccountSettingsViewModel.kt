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
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOAccountStatusDto
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class ProtocolsIOAccountSettingsViewModel @Inject constructor(
    private val repository: ProtocolsIORepository,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    private suspend fun currentInstanceId(): String? =
        instanceRepository.activeContext.first().instanceIdOrNull()

    var status by mutableStateOf<ProtocolsIOAccountStatusDto?>(null)
        private set
    var isLoading by mutableStateOf(true)
        private set
    var accessToken by mutableStateOf("")
        private set
    var isConnecting by mutableStateOf(false)
        private set
    var isDisconnecting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        reload()
    }

    fun onAccessTokenChange(value: String) {
        accessToken = value
    }

    fun reload() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                status = repository.accountStatus(currentInstanceId()).getOrThrow()
            } catch (error: ApiError) {
                status = null
                errorMessage = error.userFacingMessage
            } catch (error: IOException) {
                status = null
                errorMessage = error.message ?: "Could not load account status"
            } finally {
                isLoading = false
            }
        }
    }

    fun connect() {
        if (accessToken.isBlank()) return
        viewModelScope.launch {
            isConnecting = true
            errorMessage = null
            val instanceId = currentInstanceId()
            repository.connectAccount(instanceId, accessToken.trim()).fold(
                onSuccess = {
                    status = it
                    accessToken = ""
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isConnecting = false
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            isDisconnecting = true
            val instanceId = currentInstanceId()
            repository.disconnectAccount(instanceId).fold(
                onSuccess = { reload() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isDisconnecting = false
        }
    }
}
