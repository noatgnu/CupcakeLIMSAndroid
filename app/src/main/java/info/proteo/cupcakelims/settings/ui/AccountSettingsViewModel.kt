package info.proteo.cupcakelims.settings.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountSettingsViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    private val authRepository: AuthRepository,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val metadata: StateFlow<InstanceMetadataEntity?> = activeContext
        .flatMapLatest { ctx -> databaseProvider.databaseFor(ctx.instanceIdOrNull()).instanceMetadataDao().observe() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var isEditingProfile by mutableStateOf(false)
        private set
    var firstName by mutableStateOf("")
        private set
    var lastName by mutableStateOf("")
        private set
    var email by mutableStateOf("")
        private set
    var currentPasswordForEmail by mutableStateOf("")
        private set
    var isSavingProfile by mutableStateOf(false)
        private set
    var profileErrorMessage by mutableStateOf<String?>(null)
        private set
    var profileSuccessMessage by mutableStateOf<String?>(null)
        private set

    val emailChanged: Boolean
        get() = email.trim() != metadata.value?.email.orEmpty()

    val canSaveProfile: Boolean
        get() = !emailChanged || currentPasswordForEmail.isNotBlank()

    fun openEditProfile() {
        val current = metadata.value
        firstName = current?.firstName.orEmpty()
        lastName = current?.lastName.orEmpty()
        email = current?.email.orEmpty()
        currentPasswordForEmail = ""
        profileErrorMessage = null
        profileSuccessMessage = null
        isEditingProfile = true
    }

    fun cancelEditProfile() {
        isEditingProfile = false
    }

    fun onFirstNameChange(value: String) {
        firstName = value
    }

    fun onLastNameChange(value: String) {
        lastName = value
    }

    fun onEmailChange(value: String) {
        email = value
    }

    fun onCurrentPasswordForEmailChange(value: String) {
        currentPasswordForEmail = value
    }

    fun saveProfile() {
        if (!canSaveProfile) return
        viewModelScope.launch {
            isSavingProfile = true
            profileErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = authRepository.updateProfile(
                instanceId,
                firstName.trim(),
                lastName.trim(),
                email.trim(),
                if (emailChanged) currentPasswordForEmail else null
            )
            isSavingProfile = false
            result.fold(
                onSuccess = {
                    isEditingProfile = false
                    profileSuccessMessage = "Profile updated successfully."
                },
                onFailure = { error -> profileErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var currentPassword by mutableStateOf("")
        private set
    var newPassword by mutableStateOf("")
        private set
    var confirmPassword by mutableStateOf("")
        private set
    var isSavingPassword by mutableStateOf(false)
        private set
    var passwordErrorMessage by mutableStateOf<String?>(null)
        private set
    var passwordSuccessMessage by mutableStateOf<String?>(null)
        private set

    val canSavePassword: Boolean
        get() = currentPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank()

    fun onCurrentPasswordChange(value: String) {
        currentPassword = value
    }

    fun onNewPasswordChange(value: String) {
        newPassword = value
    }

    fun onConfirmPasswordChange(value: String) {
        confirmPassword = value
    }

    fun savePassword() {
        if (!canSavePassword) return
        passwordErrorMessage = null
        passwordSuccessMessage = null
        if (newPassword != confirmPassword) {
            passwordErrorMessage = "New passwords don't match."
            return
        }
        if (newPassword.length < 8) {
            passwordErrorMessage = "New password must be at least 8 characters."
            return
        }
        viewModelScope.launch {
            isSavingPassword = true
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = authRepository.changePassword(instanceId, currentPassword, newPassword, confirmPassword)
            isSavingPassword = false
            result.fold(
                onSuccess = {
                    currentPassword = ""
                    newPassword = ""
                    confirmPassword = ""
                    passwordSuccessMessage = "Password changed successfully."
                },
                onFailure = { error -> passwordErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
