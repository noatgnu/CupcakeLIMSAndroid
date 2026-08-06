package info.proteo.cupcakelims.auth.ui

import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.auth.data.OrcidRedirectDispatcher
import info.proteo.cupcakelims.auth.data.OrcidRedirectResult
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.navigation.LoginRoute
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val authRepository: AuthRepository,
    orcidRedirectDispatcher: OrcidRedirectDispatcher
) : ViewModel() {

    private val instanceId: String = savedStateHandle.toRoute<LoginRoute>().instanceId

    val instance: StateFlow<KnownInstance?> = instanceRepository.knownInstances
        .map { list -> list.firstOrNull { it.id == instanceId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var username by mutableStateOf("")
        private set
    var password by mutableStateOf("")
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private val _signedIn = MutableSharedFlow<Unit>()
    val signedIn: SharedFlow<Unit> = _signedIn.asSharedFlow()

    init {
        viewModelScope.launch {
            orcidRedirectDispatcher.events.collect { result ->
                when (result) {
                    is OrcidRedirectResult.Success -> completeOrcidSignIn(result.authCode)
                    is OrcidRedirectResult.Failure -> errorMessage = result.message
                }
            }
        }
    }

    fun onUsernameChange(value: String) {
        username = value
    }

    fun onPasswordChange(value: String) {
        password = value
    }

    fun orcidLoginUrl(): String? = instance.value?.let { authRepository.orcidLoginUrl(it.baseUrl) }

    fun signIn() {
        val baseUrl = instance.value?.baseUrl ?: return
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val result = authRepository.signIn(
                instanceId = instanceId,
                baseUrl = baseUrl,
                username = username,
                password = password,
                deviceLabel = deviceLabel()
            )
            isLoading = false
            result.fold(
                onSuccess = { _signedIn.emit(Unit) },
                onFailure = { errorMessage = it.asUserFacingMessage() }
            )
        }
    }

    private fun completeOrcidSignIn(authCode: String) {
        val baseUrl = instance.value?.baseUrl ?: return
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val result = authRepository.completeOrcidSignIn(
                instanceId = instanceId,
                baseUrl = baseUrl,
                authCode = authCode,
                deviceLabel = deviceLabel()
            )
            isLoading = false
            result.fold(
                onSuccess = { _signedIn.emit(Unit) },
                onFailure = { errorMessage = it.asUserFacingMessage() }
            )
        }
    }

    private fun Throwable.asUserFacingMessage(): String =
        (this as? ApiError)?.userFacingMessage ?: message ?: "Sign in failed"

    private fun deviceLabel(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }
}
