package info.proteo.cupcakelims.notification.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.navigation.AppDeepLinkDispatcher
import info.proteo.cupcakelims.notification.data.SystemNotificationDto
import info.proteo.cupcakelims.notification.data.SystemNotificationRepository
import info.proteo.cupcakelims.notification.data.SystemNotificationTarget
import info.proteo.cupcakelims.notification.data.SystemNotificationsUnavailable
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SystemNotificationsUiState(
    val notifications: List<SystemNotificationDto> = emptyList(),
    val unreadOnly: Boolean = false,
    val isLoading: Boolean = false,
    val isMarkingAll: Boolean = false,
    val isUnavailable: Boolean = false,
    val errorMessage: String? = null
) {
    val visible: List<SystemNotificationDto>
        get() = if (unreadOnly) notifications.filter { !it.isRead } else notifications

    val unreadCount: Int
        get() = notifications.count { !it.isRead }
}

@HiltViewModel
class SystemNotificationsViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: SystemNotificationRepository,
    private val deepLinkDispatcher: AppDeepLinkDispatcher
) : ViewModel() {
    private val _state = MutableStateFlow(SystemNotificationsUiState())
    val state: StateFlow<SystemNotificationsUiState> = _state.asStateFlow()

    init {
        load()
    }

    private suspend fun instanceId(): String? = instanceRepository.activeContext.first().instanceIdOrNull()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            repository.fetch(instanceId())
                .onSuccess { list -> _state.update { it.copy(notifications = list, isLoading = false, isUnavailable = false) } }
                .onFailure { error ->
                    _state.update {
                        if (error is SystemNotificationsUnavailable) {
                            it.copy(isLoading = false, isUnavailable = true)
                        } else {
                            it.copy(isLoading = false, errorMessage = error.message ?: "Couldn't load notifications")
                        }
                    }
                }
        }
    }

    fun setUnreadOnly(value: Boolean) {
        _state.update { it.copy(unreadOnly = value) }
    }

    fun markRead(notification: SystemNotificationDto) {
        if (notification.isRead) return
        viewModelScope.launch { markReadNow(notification) }
    }

    private suspend fun markReadNow(notification: SystemNotificationDto) {
        repository.markRead(instanceId(), notification.id)
            .onSuccess {
                _state.update { current ->
                    current.copy(notifications = current.notifications.map { if (it.id == notification.id) it.copy(isRead = true) else it })
                }
                repository.noteUnreadCount(_state.value.unreadCount)
            }
            .onFailure { error -> _state.update { it.copy(errorMessage = error.message ?: "Couldn't mark as read") } }
    }

    fun markAllRead() {
        viewModelScope.launch {
            _state.update { it.copy(isMarkingAll = true, errorMessage = null) }
            repository.markAllRead(instanceId(), _state.value.notifications)
                .onSuccess {
                    _state.update { current ->
                        current.copy(notifications = current.notifications.map { it.copy(isRead = true) }, isMarkingAll = false)
                    }
                    repository.noteUnreadCount(0)
                }
                .onFailure { error ->
                    _state.update { it.copy(isMarkingAll = false, errorMessage = error.message ?: "Couldn't mark all as read") }
                    load()
                }
        }
    }

    fun open(notification: SystemNotificationDto) {
        viewModelScope.launch {
            if (!notification.isRead) markReadNow(notification)
            when (val target = notification.target) {
                is SystemNotificationTarget.Instrument -> deepLinkDispatcher.open(CupcakeScanPayload.Instrument(target.serverId))
                is SystemNotificationTarget.StoredReagent -> deepLinkDispatcher.open(CupcakeScanPayload.StoredReagent(target.serverId))
                null -> Unit
            }
        }
    }
}
