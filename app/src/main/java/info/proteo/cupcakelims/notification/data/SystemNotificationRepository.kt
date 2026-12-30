package info.proteo.cupcakelims.notification.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

class SystemNotificationsUnavailable : Exception("This server doesn't have notifications turned on.")

fun systemOnly(notifications: List<SystemNotificationDto>): List<SystemNotificationDto> =
    notifications.filter { it.sender == null }.sortedByDescending { it.createdInstant }

@Singleton
class SystemNotificationRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private val _unreadCount = MutableStateFlow<Int?>(null)
    val unreadCount: StateFlow<Int?> = _unreadCount.asStateFlow()

    private suspend fun api(instanceId: String?): Pair<SystemNotificationApi, String>? {
        val baseUrl = instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }
        val auth = secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }
        if (baseUrl == null || auth == null) return null
        return apiClientProvider.systemNotificationApi(baseUrl) to auth
    }

    suspend fun fetch(instanceId: String?, unreadOnly: Boolean = false): Result<List<SystemNotificationDto>> {
        val (api, auth) = api(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val result = safeApiCall { if (unreadOnly) api.unread(auth) else api.list(auth) }
        result.exceptionOrNull()?.let { error ->
            if (error is ApiError.Http && error.status == 404) {
                _unreadCount.value = null
                return Result.failure(SystemNotificationsUnavailable())
            }
            return Result.failure(error)
        }
        val notifications = systemOnly(result.getOrThrow().results)
        if (!unreadOnly) _unreadCount.value = notifications.count { !it.isRead }
        return Result.success(notifications)
    }

    suspend fun refreshUnreadCount(instanceId: String?) {
        fetch(instanceId, unreadOnly = true).onSuccess { _unreadCount.value = it.size }
    }

    suspend fun markRead(instanceId: String?, id: String): Result<Unit> {
        val (api, auth) = api(instanceId) ?: return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { api.markRead(auth, id) }.map { }
    }

    suspend fun markAllRead(instanceId: String?, notifications: List<SystemNotificationDto>): Result<Unit> {
        for (notification in notifications) {
            if (notification.isRead || notification.sender != null) continue
            markRead(instanceId, notification.id).onFailure { return Result.failure(it) }
        }
        return Result.success(Unit)
    }

    fun noteUnreadCount(count: Int) {
        _unreadCount.value = count
    }

    fun clear() {
        _unreadCount.value = null
    }
}
